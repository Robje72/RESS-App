package com.victronapp.victron

import com.hivemq.client.mqtt.MqttClient
import com.hivemq.client.mqtt.MqttClientSslConfig
import com.hivemq.client.mqtt.datatypes.MqttQos
import com.hivemq.client.mqtt.lifecycle.MqttDisconnectSource
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.future.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.util.UUID
import java.security.KeyStore
import java.security.Provider
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.ManagerFactoryParameters
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.TrustManagerFactorySpi
import javax.net.ssl.X509TrustManager

/** Accepteert het zelf-ondertekende certificaat van de Cerbo op het lokale netwerk. */
private class TrustAllFactory : TrustManagerFactory(TrustAllSpi(), object : Provider("TrustAll", 1.0, "") {}, "TrustAll")

private class TrustAllSpi : TrustManagerFactorySpi() {
    private val manager = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
    override fun engineInit(ks: KeyStore?) {}
    override fun engineInit(spec: ManagerFactoryParameters?) {}
    override fun engineGetTrustManagers(): Array<TrustManager> = arrayOf(manager)
}

data class MqttTarget(
    val label: String,
    val host: String,
    val port: Int,
    val tls: Boolean,
    /** Zelf-ondertekend certificaat van de Cerbo accepteren (alleen lokaal). */
    val acceptSelfSigned: Boolean,
    /** Victron's eigen CA vertrouwen (VRM-broker). */
    val victronCa: Boolean = false,
    val username: String?,
    val password: String?,
)

/**
 * Eén MQTT-verbinding met een Venus OS-broker: lokaal op de Cerbo of via de VRM-broker.
 * Topics: N/<portal>/<pad> (lezen), W/<portal>/<pad> (schrijven), R/<portal>/keepalive.
 */
class VictronMqtt(private val scope: CoroutineScope) {
    private var client: Mqtt3AsyncClient? = null
    private var keepAliveJob: Job? = null

    private val _values = MutableStateFlow<Map<String, Any?>>(emptyMap())
    val values: StateFlow<Map<String, Any?>> = _values

    var portalId: String? = null
        private set

    /** Verbonden met de Cerbo zelf (lokaal), niet via de VRM-broker. */
    var isLocal = false
        private set

    /** Eigen topics van de app ([OWN_TOPICS]), alleen lokaal: topic -> laatste payload. */
    private val _extra = MutableStateFlow<Map<String, String>>(emptyMap())
    val extra: StateFlow<Map<String, String>> = _extra

    /** Tijdstip van het laatste bericht met gegevens van de installatie. */
    @Volatile var lastData = 0L
        private set

    /** Een verbinding die al even stond is weggevallen (niet door de app zelf verbroken). */
    var onLost: (() -> Unit)? = null

    /**
     * [keepValues]: stil herstellen. De waarden van de vorige verbinding blijven staan tot de Cerbo ze opnieuw heeft gestuurd;
     * wat dan niet meer komt, vervalt.
     */
    suspend fun connect(target: MqttTarget, knownPortalId: String?, timeoutMs: Long = 6000, keepValues: Boolean = false) {
        disconnect()
        val oldPortal = portalId
        val upSince = AtomicLong(0)
        var builder = MqttClient.builder()
            .useMqttVersion3()
            .identifier("victronapp-" + UUID.randomUUID().toString().take(8))
            .serverHost(target.host)
            .serverPort(target.port)
            .addDisconnectedListener { ctx ->
                // Meteen herstellen in plaats van wachten op de volgende controle. Niet als de verbinding steeds direct weer
                // wegvalt: dan loopt het via de gewone controle.
                val up = upSince.get()
                if (ctx.source != MqttDisconnectSource.USER && up > 0 && System.currentTimeMillis() - up > 10_000) onLost?.invoke()
            }
        if (target.tls) {
            var ssl = MqttClientSslConfig.builder()
                .handshakeTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            if (target.victronCa) {
                ssl = ssl.trustManagerFactory(VictronCa.trustManagerFactory())
            } else if (target.acceptSelfSigned) {
                ssl = ssl.trustManagerFactory(TrustAllFactory())
                    .hostnameVerifier { _, _ -> true }
            }
            builder = builder.sslConfig(ssl.build())
        }
        val c = builder.buildAsync()
        client = c

        var connect = c.connectWith().keepAlive(30).cleanSession(true)
        if (!target.username.isNullOrEmpty()) {
            connect = connect.simpleAuth()
                .username(target.username)
                .password((target.password ?: "").toByteArray())
                .applySimpleAuth()
        }
        withTimeout(timeoutMs) { connect.send().await() }
        upSince.set(System.currentTimeMillis())

        // Eerst de gebruikers: eigen topics (o.a. de gebruikerslijst, retained) bij elke verbinding opnieuw van de Cerbo ophalen,
        // vóór de Portal ID, de Victron-gegevens en de keepalive. De VRM-broker kent alleen N/R/W; eigen topics alleen op de Cerbo zelf.
        isLocal = !target.victronCa
        _extra.value = emptyMap()
        if (isLocal) {
            runCatching {
                OWN_TOPICS.forEach { filter ->
                    c.subscribeWith().topicFilter(filter).qos(MqttQos.AT_LEAST_ONCE).callback { p ->
                        val text = String(p.payloadAsBytes, Charsets.UTF_8)
                        _extra.update { it + (p.topic.toString() to text) }
                    }.send().await()
                }
                // Even wachten op de gebruikerslijst (komt meteen als retained bericht); daarna pas de rest.
                withTimeoutOrNull(2_000) { _extra.first { it.containsKey(USERS_TOPIC) } }
            }
        }

        val portal = knownPortalId?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            ?: discoverPortalId(c, timeoutMs)
        portalId = portal

        val keep = keepValues && portal == oldPortal
        if (!keep) { _values.value = emptyMap(); lastData = 0L }
        val received = ConcurrentHashMap.newKeySet<String>()
        val prefix = "N/$portal/"
        c.subscribeWith()
            .topicFilter("N/$portal/#")
            .qos(MqttQos.AT_MOST_ONCE)
            .callback { publish ->
                val topic = publish.topic.toString()
                if (!topic.startsWith(prefix)) return@callback
                val path = topic.removePrefix(prefix)
                lastData = System.currentTimeMillis()
                if (keep) received.add(path)
                val bytes = publish.payloadAsBytes
                val value: Any? = if (bytes.isEmpty()) null else parseValue(String(bytes, Charsets.UTF_8))
                _values.update { if (value == null) it - path else it + (path to value) }
            }
            .send().await()

        keepAliveJob = scope.launch {
            if (keep) launch {
                delay(20_000)
                if (received.isNotEmpty()) _values.update { old -> old.filterKeys { it in received } }
            }
            var first = true
            while (isActive) {
                val payload = if (first) "" else """{"keepalive-options":["suppress-republish"]}"""
                runCatching {
                    c.publishWith().topic("R/$portal/keepalive").payload(payload.toByteArray()).send().await()
                }
                first = false
                delay(30_000)
            }
        }
    }

    private suspend fun discoverPortalId(c: Mqtt3AsyncClient, timeoutMs: Long): String {
        val found = CompletableDeferred<String>()
        c.subscribeWith().topicFilter("N/+/system/0/Serial").callback { p ->
            val parts = p.topic.toString().split("/")
            if (parts.size > 1) found.complete(parts[1])
        }.send().await()
        try {
            return withTimeout(timeoutMs) { found.await() }
        } catch (e: Exception) {
            throw IllegalStateException("Portal ID niet gevonden. Vul het VRM Portal ID in bij Verbinding.")
        } finally {
            runCatching { c.unsubscribeWith().topicFilter("N/+/system/0/Serial").send() }
        }
    }

    private fun parseValue(text: String): Any? = try {
        val v = JSONObject(text).opt("value")
        if (v == JSONObject.NULL) null else v
    } catch (e: Exception) {
        null
    }

    suspend fun write(path: String, value: Any) {
        val c = client ?: error("Niet verbonden")
        val portal = portalId ?: error("Niet verbonden")
        val payload = JSONObject().put("value", value).toString()
        c.publishWith().topic("W/$portal/$path").payload(payload.toByteArray()).send().await()
    }

    /** Bericht op een eigen topic (alleen lokaal). */
    suspend fun publish(topic: String, payload: String, retain: Boolean = false) {
        val c = client ?: error("Niet verbonden")
        c.publishWith().topic(topic).qos(MqttQos.AT_LEAST_ONCE).retain(retain).payload(payload.toByteArray()).send().await()
    }

    fun isConnected() = client?.state?.isConnected == true

    /** Leeft de verbinding nog? Android kan hem op de achtergrond hebben gepauzeerd zonder dat de app dat merkt. */
    suspend fun alive(timeoutMs: Long = 3_000): Boolean {
        val c = client ?: return false
        val portal = portalId ?: return false
        if (!isConnected()) return false
        val before = lastData
        return withTimeoutOrNull(timeoutMs) {
            runCatching {
                c.publishWith().topic("R/$portal/keepalive").payload("""{"keepalive-options":["suppress-republish"]}""".toByteArray()).send().await()
            }
            while (lastData == before) delay(100)
            true
        } ?: false
    }

    suspend fun disconnect() {
        keepAliveJob?.cancel()
        keepAliveJob = null
        val c = client
        client = null
        isLocal = false
        if (c != null && c.state.isConnected) runCatching { withTimeoutOrNull(2_000) { c.disconnect().await() } }
    }

    companion object {
        /** Alleen wat RESS voor de app klaarzet, dus niet de ruwe berichten van externe apparaten (robosoft/apparaat/…). */
        val OWN_TOPICS = listOf("robosoft/ress/#", "robosoft/evtimer/#")
        const val USERS_TOPIC = "robosoft/ress/accounts/lijst"

        /** De VRM-broker voor een installatie: som van de tekencodes van het portal-ID modulo 128. */
        fun vrmHost(portalId: String): String {
            val index = portalId.trim().lowercase().sumOf { it.code } % 128
            return "mqtt$index.victronenergy.com"
        }
    }
}

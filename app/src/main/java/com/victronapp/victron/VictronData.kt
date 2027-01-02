package com.victronapp.victron

import android.content.Context
import org.json.JSONObject

/** Afgeleide waarden uit de MQTT-boom van Venus OS. */
class VictronState(private val v: Map<String, Any?>) {
    fun num(path: String): Double? = (v[path] as? Number)?.toDouble()
    fun int(path: String): Int? = (v[path] as? Number)?.toInt()

    private fun phases(prefix: String): Double? {
        val parts = listOf("L1", "L2", "L3").mapNotNull { num("$prefix/$it/Power") }
        return if (parts.isEmpty()) null else parts.sum()
    }

    private fun instance(service: String): Int? =
        v.keys.asSequence()
            .filter { it.startsWith("$service/") }
            .mapNotNull { it.split("/").getOrNull(1)?.toIntOrNull() }
            .minOrNull()

    val isEmpty get() = v.isEmpty()

    // Accu
    val soc get() = num("system/0/Dc/Battery/Soc")
    val batteryPower get() = num("system/0/Dc/Battery/Power")
    val batteryVoltage get() = num("system/0/Dc/Battery/Voltage")
    val batteryCurrent get() = num("system/0/Dc/Battery/Current")
    val batteryTemp get() = num("system/0/Dc/Battery/Temperature")
    val timeToGo get() = num("system/0/Dc/Battery/TimeToGo")

    // Energiestromen
    val pvPower: Double?
        get() {
            val parts = listOfNotNull(
                num("system/0/Dc/Pv/Power"),
                phases("system/0/Ac/PvOnOutput"),
                phases("system/0/Ac/PvOnGrid"),
                phases("system/0/Ac/PvOnGenset"),
            )
            return if (parts.isEmpty()) null else parts.sum()
        }
    val gridPower get() = phases("system/0/Ac/Grid")
    val consumption get() = phases("system/0/Ac/Consumption")

    // Per fase
    private val grid get() = instance("grid")

    data class Phase(val volt: Double?, val amp: Double?, val watt: Double?, val hz: Double?)

    /** Net per fase: eerst de netmeter, anders de AC-ingang van de Multi/Quattro. */
    fun gridPhase(l: String): Phase {
        val g = grid
        if (g != null) {
            return Phase(
                num("grid/$g/Ac/$l/Voltage"), num("grid/$g/Ac/$l/Current"),
                num("grid/$g/Ac/$l/Power") ?: num("system/0/Ac/Grid/$l/Power"),
                num("grid/$g/Ac/$l/Frequency") ?: num("grid/$g/Ac/Frequency") ?: vebus?.let { num("vebus/$it/Ac/ActiveIn/$l/F") },
            )
        }
        val vb = vebus
        return Phase(
            vb?.let { num("vebus/$it/Ac/ActiveIn/$l/V") }, vb?.let { num("vebus/$it/Ac/ActiveIn/$l/I") },
            num("system/0/Ac/Grid/$l/Power") ?: vb?.let { num("vebus/$it/Ac/ActiveIn/$l/P") },
            vb?.let { num("vebus/$it/Ac/ActiveIn/$l/F") },
        )
    }

    fun consumptionPhase(l: String) = num("system/0/Ac/Consumption/$l/Power")

    fun pvPhase(l: String): Double? {
        val parts = listOfNotNull(
            num("system/0/Ac/PvOnOutput/$l/Power"), num("system/0/Ac/PvOnGrid/$l/Power"), num("system/0/Ac/PvOnGenset/$l/Power"),
        )
        return if (parts.isEmpty()) null else parts.sum()
    }

    fun hasPhase(l: String) = num("system/0/Ac/Consumption/$l/Power") != null || num("system/0/Ac/Grid/$l/Power") != null

    val batteryStateText: String
        get() {
            val p = batteryPower ?: return "-"
            return when { p >= 5 -> "Laden"; p <= -5 -> "Ontladen"; else -> "Inactief" }
        }

    // Inverter/charger (VE.Bus)
    val vebus get() = instance("vebus")
    val inverterMode get() = vebus?.let { int("vebus/$it/Mode") }
    val inverterState get() = vebus?.let { int("vebus/$it/State") }
    val inverterAcOut get() = vebus?.let { num("vebus/$it/Ac/Out/P") }
    // ESS-tegel: DC-kant van de omvormers
    val essPower get() = vebus?.let { num("vebus/$it/Dc/0/Power") }
    val essVoltage get() = vebus?.let { num("vebus/$it/Dc/0/Voltage") }
    val essCurrent get() = vebus?.let { num("vebus/$it/Dc/0/Current") }
    val essStateText: String
        get() = when (val st = inverterState) {
            null -> "-"
            0 -> "Uit"; 1 -> "Laag vermogen"; 2 -> "Fout"; 3 -> "Bulk"; 4 -> "Absorptie"; 5 -> "Float"
            6 -> "Opslag"; 7 -> "Egaliseren"; 8 -> "Doorschakelen"; 9 -> "Omvormen"; 10 -> "Vermogensassistent"
            11 -> "Voeding"; 244 -> "Opstarten"; 245 -> "Opstarten"; 246 -> "Herhaald absorberen"; 247 -> "Auto-egaliseren"
            248 -> "BatterySafe"; 250 -> "Geblokkeerd"; 251 -> "Test"
            252 -> { // ESS stuurt extern: richting uit het vermogen halen
                val p = essPower
                when { p == null -> "Extern geregeld"; p >= 50 -> "Laden"; p <= -50 -> "Ontladen"; else -> "Inactief" }
            }
            else -> "Status $st"
        }

    // Laadpaal
    val ev get() = instance("evcharger")
    val evStatus get() = ev?.let { int("evcharger/$it/Status") }
    val evMode get() = ev?.let { int("evcharger/$it/Mode") }
    val evStartStop get() = ev?.let { int("evcharger/$it/StartStop") }
    val evPower get() = ev?.let { num("evcharger/$it/Ac/Power") }
    val evSetCurrent get() = ev?.let { num("evcharger/$it/SetCurrent") }
    val evMaxCurrent get() = ev?.let { num("evcharger/$it/MaxCurrent") }
    /** Energie van de huidige sessie (Venus OS 3.80+: Session/Energy). */
    val evEnergy get() = ev?.let { num("evcharger/$it/Session/Energy") }
    /** Duur van de huidige sessie, met de oude laadtijd als reserve. */
    val evChargingTime get() = ev?.let { num("evcharger/$it/Session/Time") ?: num("evcharger/$it/ChargingTime") }
    /** Totaal geladen sinds installatie (Totaal Energie op de Cerbo). */
    val evTotalEnergy get() = ev?.let { num("evcharger/$it/Ac/Energy/Forward") }

    companion object {
        fun evStatusText(s: Int?) = when (s) {
            null -> "Onbekend"
            0 -> "Niet verbonden"
            1 -> "Aangesloten"
            2 -> "Laden"
            3 -> "Geladen"
            4 -> "Wacht op zon"
            5 -> "Wacht op RFID"
            6 -> "Wacht op start"
            7 -> "Lage SoC"
            8 -> "Aardfout"
            9 -> "Contacten vastgelast"
            10 -> "CP-kortsluiting"
            11 -> "Lekstroom"
            12 -> "Onderspanning"
            13 -> "Overspanning"
            14 -> "Oververhit"
            20 -> "Laadlimiet"
            21 -> "Start laden"
            22 -> "Schakelt naar 3 fasen"
            23 -> "Schakelt naar 1 fase"
            24 -> "Stopt laden"
            else -> "Status $s"
        }

        /** Korte status voor de dashboardtegel. */
        fun evTileStatus(s: Int?) = when (s) {
            null -> "-"
            0 -> "Niet verbonden"
            1 -> "Aangesloten"
            2 -> "Laden"
            in 8..14 -> evStatusText(s)
            else -> "Wachten"
        }

        fun evModeText(m: Int?) = when (m) {
            0 -> "Handmatig"; 1 -> "Auto"; 2 -> "Gepland"; else -> "-"
        }

        fun inverterModeText(m: Int?) = when (m) {
            1 -> "Alleen laden"; 2 -> "Alleen omvormen"; 3 -> "Aan"; 4 -> "Uit"; else -> "-"
        }
    }
}

/** Schrijfacties op de installatie. */
object VictronCommands {
    fun evStartStop(ev: Int, start: Boolean) = "evcharger/$ev/StartStop" to (if (start) 1 else 0)
    fun evMode(ev: Int, mode: Int) = "evcharger/$ev/Mode" to mode
    fun evCurrent(ev: Int, amps: Int) = "evcharger/$ev/SetCurrent" to amps
    fun inverterMode(vebus: Int, mode: Int) = "vebus/$vebus/Mode" to mode

    /** Kan de laadpaal hierdoor gaan laden: Start, of een andere modus dan Handmatig. */
    fun startsCharging(path: String, value: Any): Boolean = path.startsWith("evcharger/") && value != 0 && (path.endsWith("/StartStop") || path.endsWith("/Mode"))
}

/** Laatst bekende waarden, voor de widget en een snelle start. Bevat geen inloggegevens. */
class SnapshotStore(context: Context) {
    private val prefs = context.getSharedPreferences("snapshot", Context.MODE_PRIVATE)
    private var lastSave = 0L

    fun save(values: Map<String, Any?>, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastSave < 10_000) return
        lastSave = now
        val keep = values.filterKeys { k ->
            k.startsWith("system/0/") || k.startsWith("evcharger/") ||
                (k.startsWith("vebus/") && (k.endsWith("/Mode") || k.endsWith("/State") || k.contains("/Dc/0/")))
        }
        val o = JSONObject()
        keep.forEach { (k, v) -> if (v is Number || v is String || v is Boolean) o.put(k, v) }
        prefs.edit().putString("values", o.toString()).putLong("time", now).apply()
    }

    fun clear() = prefs.edit().clear().apply()

    fun load(): Map<String, Any?> {
        val text = prefs.getString("values", null) ?: return emptyMap()
        val o = runCatching { JSONObject(text) }.getOrNull() ?: return emptyMap()
        return o.keys().asSequence().associateWith { o.opt(it) }
    }

    fun time(): Long = prefs.getLong("time", 0)
}

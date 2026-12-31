package com.victronapp.victron

import org.json.JSONObject

/** Eén onderdeel van de bedragen, zoals Van het net of Zon. [avg] is een gewogen gemiddelde in euro per kWh; null = niet bekend. */
data class MoneyPart(val kwh: Double, val eur: Double?, val avg: Double?, /** betaald, ontvangen, kosten, waarde … */ val kind: String, /** Alleen bij zon. */ val toBattery: Double? = null)

/** Bedragen over één periode. [ok] false = nu niet te geven, met de reden in [text]. */
data class MoneyPeriod(
    val ok: Boolean, val text: String, val expected: Boolean, /** Regel om erbij te tonen, bijvoorbeeld over dagen zonder prijs. */ val note: String,
    /** Ontvangen min betaald; null = onbekend. */ val balance: Double?, val parts: Map<String, MoneyPart>,
)

/** Bedragen in Statistieken, berekend door RESS (vanaf build 73) met dezelfde regels als History. */
data class Money(val ts: Long, val ok: Boolean, val text: String, val periods: Map<String, MoneyPeriod>) {
    /** Ouder dan een kwartier: dan passen de bedragen niet meer bij de grafieken. */
    fun stale(now: Long) = now - ts > 15 * 60_000L

    companion object {
        const val TOPIC = "robosoft/ress/statistieken/kosten"
        const val IN = "netIn"; const val OUT = "netUit"; const val USE = "verbruik"; const val EV = "laadpaal"
        const val CHARGE = "accuIn"; const val DISCHARGE = "accuUit"; const val SUN = "zon"

        private fun JSONObject.num(k: String) = (opt(k) as? Number)?.toDouble()
        private fun JSONObject.str(k: String) = if (isNull(k)) "" else optString(k)

        /** null = onleesbaar bericht. */
        fun parse(text: String?): Money? = runCatching {
            val o = JSONObject(text ?: return null)
            val p = o.optJSONObject("perioden") ?: JSONObject()
            Money(o.getLong("ts"), o.optBoolean("ok", false), o.str("tekst"), p.keys().asSequence().mapNotNull { k -> p.optJSONObject(k)?.let { k to period(it) } }.toMap())
        }.getOrNull()

        private fun period(o: JSONObject): MoneyPeriod {
            val d = o.optJSONObject("delen")
            val parts = d?.keys()?.asSequence()?.mapNotNull { k ->
                d.optJSONObject(k)?.let { k to MoneyPart(it.num("kwh") ?: 0.0, it.num("eur"), it.num("gem"), it.str("soort"), it.num("naarAccuKwh")) }
            }?.toMap().orEmpty()
            return MoneyPeriod(o.optBoolean("ok", parts.isNotEmpty()) && parts.isNotEmpty(), o.str("tekst"), o.optBoolean("verwacht", false), o.str("let"), o.num("saldo"), parts)
        }

        /** Voorbeeld voor de Demo, bij de energie die de demo laat zien. */
        fun demo(expected: Boolean, kwh: Map<String, Double>): MoneyPeriod {
            val rate = mapOf(IN to 0.199, OUT to 0.240, USE to 0.074, EV to 0.202, CHARGE to 0.097, DISCHARGE to 0.313, SUN to 0.197)
            val kind = mapOf(IN to if (expected) "te betalen" else "betaald", OUT to if (expected) "te ontvangen" else "ontvangen", DISCHARGE to "waarde", SUN to "waarde")
            fun cents(v: Double) = Math.round(v * 100) / 100.0
            val parts = kwh.mapValues { (k, v) ->
                val battery = if (k == SUN) v * 0.3 else null
                MoneyPart(v, cents((v - (battery ?: 0.0)) * rate.getValue(k)), rate.getValue(k), kind[k] ?: "kosten", battery)
            }
            return MoneyPeriod(true, "", expected, "", cents((parts[OUT]?.eur ?: 0.0) - (parts[IN]?.eur ?: 0.0)), parts)
        }
    }
}

package com.victronapp.victron

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

private fun JSONObject.txt(k: String) = if (isNull(k)) "" else optString(k)
private fun JSONArray?.texts(): List<String> = this?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty().filter { it.isNotBlank() }

/** Wekelijks vol laden (vanaf RESS build 74); null = een oudere RESS. [day]: 0 = zondag tot en met 6 = zaterdag. */
data class WeeklyFull(val on: Boolean, val day: Int?, val maxDays: Int, val lines: List<String>) {
    companion object {
        val DAYS = 7..14
        fun of(settings: Map<String, Any?>): WeeklyFull? = (settings["volLaden"] as? JSONObject)?.let { o ->
            WeeklyFull(o.optBoolean("aan"), (o.opt("dag") as? Number)?.toInt(), o.optInt("maxDagen", 14), o.optJSONArray("regels").texts())
        }
    }
}

/** Formules die op een datum ingaan (vanaf RESS build 75); null = een oudere RESS. [from] null = niets ingevuld. */
data class NextFormulas(
    val from: LocalDate?, val buy: String, val sell: String, val sellSun: String,
    /** Ze gelden nu. */
    val active: Boolean, val lines: List<String>,
    /** Inkoop, verkoop en verkoop met zon bij een marktprijs van € 0,10. */
    val check: List<Double>,
) {
    companion object {
        fun of(settings: Map<String, Any?>): NextFormulas? = (settings["formulesVanaf"] as? JSONObject)?.let { o ->
            val c = o.optJSONArray("bij10ct")
            NextFormulas(
                runCatching { LocalDate.parse(o.txt("vanaf")) }.getOrNull(), o.txt("inkoop"), o.txt("verkoop"), o.txt("verkoopZon"), o.optBoolean("actief"), o.optJSONArray("regels").texts(),
                (0 until (c?.length() ?: 0)).mapNotNull { (c!!.opt(it) as? Number)?.toDouble() }.takeIf { it.size == 3 }.orEmpty(),
            )
        }
    }
}

/** Bedragen in Statistieken opnieuw berekenen (vanaf RESS build 75); null = een oudere RESS, of RESS heeft het nog niet gemeld. */
data class PriceRepair(
    /** rust | zoekt | klaar */
    val state: String, val from: LocalDate?, val until: LocalDate?, val today: LocalDate?,
    val done: Int, val total: Int, val nothing: Boolean, val lines: List<String>, val error: String?, val success: String?,
) {
    companion object {
        fun of(settings: Map<String, Any?>): PriceRepair? = (settings["herstel"] as? JSONObject)?.let { o ->
            fun day(k: String) = runCatching { LocalDate.parse(o.txt(k)) }.getOrNull()
            val b = o.optJSONObject("bezig"); val u = o.optJSONObject("uitkomst")
            PriceRepair(o.txt("stand"), day("van"), day("tot"), day("vandaag"), b?.optInt("klaar") ?: 0, b?.optInt("totaal") ?: 0, u?.optBoolean("niets") ?: false,
                u?.optJSONArray("regels").texts(), o.txt("fout").ifBlank { null }, o.txt("gelukt").ifBlank { null })
        }
    }
}

/** De drie formules bij een datum. */
data class Formulas(val buy: String, val sell: String, val sellSun: String, val tax: Double) {
    companion object {
        const val TAX_2026 = 0.11085
        const val TAX_2027 = 0.1065
        private fun n(x: Double) = x.toBigDecimal().stripTrailingZeros().toPlainString()

        /**
         * Tot en met 31 december 2026 krijg je btw en energiebelasting terug over wat je teruglevert (salderen). Vanaf 1 januari 2027 krijgt een particulier
         * bij Zonneplan de kale marktprijs, en hoort de terugleveropslag bij de zonnebonus. Gelijk aan het voorstel van RESS (vanaf build 78).
         * Staat er nog het tarief van 2026 ingevuld, dan geldt vanaf 2027 het nieuwe tarief.
         */
        fun build(day: LocalDate, vat: Double, tax: Double, buyExtra: Double, sellExtra: Double, sunFactor: Double): Formulas {
            val new = day.year >= 2027
            val eb = if (new && tax == TAX_2026) TAX_2027 else tax
            val v = n(1 + vat / 100); val factor = "%.2f".format(java.util.Locale.US, sunFactor)
            fun plus(x: Double) = if (x < 0) n(x) else "+" + n(x)
            val buy = "p*$v${plus(buyExtra)}${plus(eb)}"
            return if (new) Formulas(buy, "p", "(p${plus(sellExtra)})*$factor", eb)
            else Formulas(buy, "p*$v${plus(sellExtra)}${plus(eb)}", "(p*$v${plus(sellExtra)})*$factor${plus(eb)}", eb)
        }
    }
}

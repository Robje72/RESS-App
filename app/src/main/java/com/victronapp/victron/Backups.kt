package com.victronapp.victron

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/*
 * Backups op de Cerbo, een USB-stick of een SD-kaart, de stand van de SD-kaart en het logboek dat daarop staat (vanaf RESS build 73).
 * De opdrachten lopen via RessTransfer; elke opdracht vraagt de pincode van een beheerder. Zie docs/ress-mqtt.md.
 */

data class Backup(val name: String, val madeAt: Long?, val build: String, val by: String?)

/** [id] is "cerbo" of een id van de stick of kaart; [kind] cerbo, usb of sd. [reason]: waarom schrijven niet kan. */
data class BackupPlace(val id: String, val kind: String, val name: String, val freeMb: Double?, val writable: Boolean, val reason: String?, val backups: List<Backup>) {
    val label get() = when (kind) { "cerbo" -> "Cerbo"; "usb" -> "USB-stick"; "sd" -> "SD-kaart"; else -> name }

    companion object {
        const val CERBO = "cerbo"
        const val MAX = 5

        fun list(a: JSONArray?): List<BackupPlace> = a.items().map { p ->
            BackupPlace(
                p.str("plek"), p.str("soort"), p.str("naam"), p.num("vrijMb"), p.optBoolean("schrijfbaar", true), p.str("reden").ifBlank { null },
                p.optJSONArray("backups").items().map { b -> Backup(b.str("naam"), time(b.opt("gemaakt")), b.str("build"), b.str("door").ifBlank { null }) },
            )
        }

        private fun time(v: Any?): Long? = (v as? Number)?.toLong() ?: (v as? String)?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
    }
}

/** Logboek op de kaart: eerste en laatste dag (JJJJ-MM-DD) en de grootte. */
data class SdLog(val on: Boolean, val from: String?, val to: String?, val mb: Double?)

/** De SD-kaart in de Cerbo. [problem]: weg, lezen, schrijven, vol75 of vol. [state]: gebruik, afmelden, afgemeld of ongeschikt. */
data class SdCard(
    val state: String, val reason: String?, val problem: String?, val text: String, val seen: Boolean, val present: Boolean, val mayRemove: Boolean,
    val totalMb: Double?, val freeMb: Double?, val pct: Int?, val ownMb: Double?, val copyMb: Double?, val copyTs: Long?, val log: SdLog?, val number: String,
    /** Oudste maand op de kaart (JJJJ-MM) en de verwachting wanneer de kaart bijna vol is, als tekst (vanaf RESS build 78); null = niet gestuurd. */
    val oldest: String? = null, val almostFull: String? = null,
) {
    val full get() = problem == "vol" || problem == "vol75"

    val label get() = when (problem) {
        "weg" -> "niet gevonden"; "lezen" -> "niet te lezen"; "schrijven" -> "niet te beschrijven"; "vol" -> "vol"; "vol75" -> "${pct ?: 75}% vol"
        else -> when {
            reason != null -> "niet te gebruiken voor RESS"
            state == "afmelden" -> "bezig met afmelden"
            state == "afgemeld" -> "afgemeld"
            present -> "in gebruik"
            else -> "niet gevonden"
        }
    }

    companion object {
        private val monthName = java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", java.util.Locale("nl", "NL"))
        private fun month(s: String): String? = runCatching { java.time.YearMonth.parse(s).format(monthName) }.getOrNull()

        private fun fullText(o: JSONObject): String? = when (o.str("soort")) {
            "datum" -> month(o.str("maand"))?.let { "naar verwachting in $it" }
            "lang" -> "duurt nog meer dan 20 jaar"
            "termijn" -> "voorlopig niet"
            "nu" -> "nu al"
            "onbekend" -> "nog niet te zeggen"
            else -> null
        }

        fun of(o: JSONObject?): SdCard? = o?.let {
            SdCard(
                it.str("stand"), it.str("reden").ifBlank { null }, it.str("probleem").ifBlank { null }, it.str("tekst"), it.optBoolean("gezien"), it.optBoolean("aanwezig"), it.optBoolean("magEruit"),
                it.num("totaalMb"), it.num("vrijMb"), it.num("pct")?.toInt(), it.num("eigenMb"), it.num("kopieMb"), it.num("kopieTs")?.toLong()?.takeIf { t -> t > 0 },
                it.optJSONObject("logboek")?.let { l -> SdLog(l.optBoolean("aan"), l.str("van").ifBlank { null }, l.str("tot").ifBlank { null }, l.num("mb")) }, it.str("nummer"),
                month(it.str("oudste")), it.optJSONObject("bijnaVol")?.let { b -> fullText(b) },
            )
        }
    }
}

data class LogDay(val day: LocalDate, val kb: Double)

/** Regel in het logboek. [kind] is een van de groepen van [LogLine.FILTERS]; [odd]: anders gedaan dan gepland, of een waarschuwing of fout. */
data class LogLine(val at: Long, val kind: String, val head: String, val text: String, val odd: Boolean) {
    companion object {
        /** Keuze op het scherm, met de soorten van RESS die erbij horen. Zonder keuze: alles behalve de kwartieren die gewoon volgens plan gingen. */
        val FILTERS = listOf(
            "Alles" to emptySet(), "Planning" to setOf("planning"), "Opdracht" to setOf("opdracht", "kwartier"), "Prijzen" to setOf("prijzen"),
            "Bediening" to setOf("start", "bediening"), "Melding" to setOf("melding", "fout"),
        )

        fun shows(filter: Int, l: LogLine): Boolean {
            val kinds = FILTERS[filter].second
            return if (kinds.isEmpty()) l.kind != "minuut" && (l.kind != "kwartier" || l.odd) else l.kind in kinds
        }

        /** Per regel een stuk JSON. Een regel die niet te lezen is, telt niet mee. */
        fun parse(text: String): List<LogLine> = text.lineSequence().mapNotNull { runCatching { JSONObject(it) }.getOrNull() }.filter { it.str("s") != "minuut" }.map {
            LogLine(it.num("t")?.toLong() ?: 0, it.str("s"), it.str("kop"), it.str("tekst"), it.str("s") == "fout" || it.optBoolean("afw") || it.str("niveau") == "waarschuwing")
        }.sortedByDescending { it.at }.toList()
    }
}

/** Voorbeeld voor de demo: de knoppen werken, er wordt niets opgeslagen of verstuurd. */
internal class BackupDemo(private val now: () -> Long) {
    private val day = 86_400_000L
    private fun b(ago: Double, build: Int, by: String?): Backup {
        val t = now() - (ago * day).toLong()
        val z = Instant.ofEpochMilli(t).atZone(ZoneId.of("Europe/Amsterdam"))
        return Backup("RESS-Backup_Pre-release-1.0.0_build%d_%s_%02d%02d.json".format(build, z.toLocalDate(), z.hour, z.minute), t, "Build $build", by)
    }
    private var cerbo = listOf(b(0.6, 78, "Demo"), b(9.2, 77, "Demo"), b(31.4, 75, "Demo"))
    private var usb = listOf(b(31.4, 75, "Demo"))
    private var card = JSONObject(CARD)

    fun places() = listOf(
        BackupPlace(BackupPlace.CERBO, "cerbo", "Cerbo", 812.0, true, null, cerbo), BackupPlace("sda1", "usb", "USB-stick", 14_200.0, true, null, usb),
        BackupPlace("mmcblk0p1", "sd", "SD-kaart", 27_400.0, true, null, emptyList()),
    )
    fun make(place: String): String? { if (place == BackupPlace.CERBO) { if (cerbo.size >= BackupPlace.MAX) return FULL; cerbo = listOf(b(0.0, 78, "Demo")) + cerbo } else usb = listOf(b(0.0, 78, "Demo")) + usb; return null }
    fun copy(from: String, name: String): String? {
        val b = places().first { it.id == from }.backups.first { it.name == name }
        if (from == BackupPlace.CERBO) { if (usb.none { it.name == name }) usb = usb + b } else if (cerbo.none { it.name == name }) { if (cerbo.size >= BackupPlace.MAX) return FULL; cerbo = cerbo + b }
        return null
    }
    fun wipe(place: String, name: String) { if (place == BackupPlace.CERBO) cerbo = cerbo.filter { it.name != name } else usb = usb.filter { it.name != name } }

    fun card(action: String) {
        when (action) {
            "kaartAfmelden" -> card.put("stand", "afgemeld").put("magEruit", true).put("tekst", "Je mag de kaart eruit halen.")
            "kaartGebruiken" -> card = JSONObject(CARD)
        }
    }
    fun cardJson(): JSONObject {
        val today = DemoDay.today(now())
        val copy = DemoDay.start(today) + 3 * 3_600_000 + 15 * 60_000
        return JSONObject(card.toString()).put("kopieTs", if (copy > now()) copy - day else copy).put("logboek", JSONObject().put("aan", true).put("van", "${today.minusDays(87)}").put("tot", "$today").put("mb", 38))
            .put("oudste", "${java.time.YearMonth.from(today.minusDays(200))}").put("bijnaVol", JSONObject().put("soort", "datum").put("maand", "${java.time.YearMonth.from(today).plusMonths(51)}"))
    }

    fun days(): List<LogDay> { val t = DemoDay.today(now()); return (0L..87L).map { LogDay(t.minusDays(it), 430.0) } }
    fun lines(d: LocalDate): List<LogLine> {
        val s = DemoDay.start(d)
        fun l(h: Int, m: Int, kind: String, head: String, text: String = "", odd: Boolean = false) = LogLine(s + (h * 60 + m) * 60_000L, kind, head, text, odd)
        return listOf(
            l(20, 45, "opdracht", "Teruglevering: 0 W", "Was 7.500 W. Het ontlaadblok is klaar."), l(19, 15, "opdracht", "Teruglevering: 7.500 W", "Was 0 W. Ontladen op een duur kwartier."),
            l(13, 4, "prijzen", "Prijzen van morgen binnen", "96 van 96 kwartieren."), l(13, 5, "planning", "Nieuwe planning", "Aanleiding: nieuwe prijzen. Ontladen 19:15 tot 20:45, laden 02:00 tot 05:00, tot 100%."),
            l(11, 45, "kwartier", "Kwartier 11:30–11:45", "Wachten: de prijs is te laag om te ontladen."), l(11, 32, "bediening", "Laadpaal: auto aangesloten"),
            l(11, 15, "kwartier", "Gepland laden, gedaan wachten", "De accu had het laaddoel al bereikt.", true), l(10, 58, "bediening", "Opdracht van de app: herbereken", "App."),
            l(5, 0, "opdracht", "GX Max laadvermogen: 0 W", "Was 6.000 W. Het laadblok is klaar."), l(3, 15, "melding", "Kopie naar de SD-kaart klaar"), l(2, 0, "opdracht", "GX Max laadvermogen: 6.000 W", "Was 0 W. Laden op een goedkoop kwartier."),
            l(0, 0, "planning", "Planning van vandaag", "Laden 02:00 tot 05:00, tot 100%. Ontladen 19:15 tot 20:45."),
        ).filter { it.at <= now() }.sortedByDescending { it.at }
    }

    private companion object {
        const val FULL = "Er staan al 5 backups op de Cerbo. Wis er eerst een."
        const val CARD = """{"stand":"gebruik","reden":null,"probleem":null,"tekst":null,"gezien":false,"aanwezig":true,"schrijfbaar":true,"magEruit":false,"totaalMb":29800,"vrijMb":27400,"pct":8,"eigenMb":51,"kopieMb":12,"nummer":"demo"}"""
    }
}

internal fun JSONArray?.items(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
internal fun JSONObject.str(key: String) = if (isNull(key)) "" else optString(key)
internal fun JSONObject.num(key: String) = (opt(key) as? Number)?.toDouble()

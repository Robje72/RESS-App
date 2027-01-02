package com.victronapp.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.victronapp.VictronApp

/** Een onderdeel van de handleiding: een plek op een pagina, een stappenplan of een melding. Alinea's en stappen staan los in [parts]. */
data class ManualItem(val id: String, val title: String, val parts: List<String>)

/** Een pagina van de app met een korte inleiding. [group] is Algemeen, ESS of RESS. */
data class ManualPage(val id: String, val group: String, val title: String, val intro: String, val items: List<ManualItem>)

/**
 * De handleiding in één taal, uit assets/handleiding/<taal>.txt. Eén regel per tekst: sleutel | titel | tekst.
 * d.x = deel, p.x = pagina, p.x.y = onderdeel van die pagina, s.x = stappenplan, m.x = melding, r.x = wat een rol mag, ui.x = tekst van het paneel zelf.
 * Links: [tekst](x) naar een pagina, (x.y) naar een onderdeel, (s.x) en (m.x) naar een stappenplan of melding, (app:x) naar de pagina in de app.
 * De volgorde in het bestand is de volgorde op het scherm. Alinea's en stappen zijn gescheiden door " // ".
 */
class Manual(val language: String, val pages: List<ManualPage>, val steps: List<ManualItem>, val messages: List<ManualItem>, private val ui: Map<String, String>) {
    fun ui(key: String): String = ui[key] ?: key
    /** Zin over wat een rol mag, zie [rules]. */
    fun rule(key: String): String = ui["r.$key"] ?: key
    fun page(id: String?): ManualPage? = pages.find { it.id == id }

    /** Alle onderdelen waar elk woord van [query] in voorkomt, met de naam van de pagina of het hoofdstuk erbij. */
    fun search(query: String): List<Pair<String, ManualItem>> {
        val words = plain(query).split(" ").filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        val all = pages.flatMap { p -> listOf(p.title to ManualItem("p.${p.id}", p.title, listOf(p.intro))) + p.items.map { p.title to it } } +
            steps.map { ui("stappen") to it } + messages.map { ui("meldingen") to it }
        return all.filter { (where, i) -> val t = plain("$where ${i.title} ${i.parts.joinToString(" ")}"); words.all { it in t } }
            .sortedByDescending { (_, i) -> words.count { it in plain(i.title) } }
    }

    companion object {
        val LANGUAGES = listOf("nl" to "Nederlands", "en" to "English", "de" to "Deutsch", "fr" to "Français", "es" to "Español")

        fun parse(language: String, text: String): Manual {
            val pages = ArrayList<ManualPage>(); val steps = ArrayList<ManualItem>(); val messages = ArrayList<ManualItem>(); val ui = HashMap<String, String>()
            var group = ""
            text.lineSequence().filter { it.isNotBlank() }.forEach { line ->
                val f = line.split(" | ", limit = 3).map { it.trim() }
                val key = f[0]; val title = f.getOrElse(1) { "" }; val body = f.getOrElse(2) { "" }
                val item = ManualItem(key, title, body.split(" // ").filter { it.isNotBlank() })
                when {
                    key.startsWith("r.") -> ui[key] = title
                    key.startsWith("ui.") -> ui[key.removePrefix("ui.")] = title
                    key.startsWith("d.") -> group = title
                    key.startsWith("s.") -> steps += item
                    key.startsWith("m.") -> messages += item
                    key.count { it == '.' } == 1 -> pages += ManualPage(key.removePrefix("p."), group, title, body, emptyList())
                    else -> pages.lastOrNull()?.let { pages[pages.size - 1] = it.copy(items = it.items + item) }
                }
            }
            return Manual(language, pages, steps, messages, ui)
        }

        fun load(context: Context, language: String): Manual =
            parse(language, context.assets.open("handleiding/$language.txt").bufferedReader().use { it.readText() })

        /** De schermafbeeldingen van een pagina, uit assets/handleiding/beeld: <pagina>.png en eventueel <pagina>2.png tot en met <pagina>4.png. */
        fun pictures(context: Context, page: String): List<ImageBitmap> = listOf("", "2", "3", "4").map { "$page$it.png" }.mapNotNull { name ->
            runCatching { context.assets.open("handleiding/beeld/$name").use { BitmapFactory.decodeStream(it) }.asImageBitmap() }.getOrNull()
        }

        private const val PREFS = "handleiding"

        /** De gekozen taal; anders die van de telefoon, en Engels als die er niet bij is. */
        fun language(app: VictronApp): String = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("taal", null)
            ?: java.util.Locale.getDefault().language.takeIf { l -> LANGUAGES.any { it.first == l } } ?: "en"

        fun setLanguage(app: VictronApp, language: String) = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("taal", language).apply()

        /** Kleine letters, zonder accenten, opmaak en links, zodat zoeken op "prevision" ook "prévision" vindt. */
        private fun plain(s: String): String = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("]\\([a-z:.]+\\)|[\\p{M}*\\[]"), "")
    }
}

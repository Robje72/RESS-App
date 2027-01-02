package com.victronapp.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.victronapp.VictronApp
import com.victronapp.ui.theme.VC
import kotlinx.coroutines.launch

/** Waarde van [VictronApp.manual] voor de hele handleiding; anders de sleutel van een pagina, null = dicht. */
const val MANUAL_ALL = ""

private val Body = Color(0xFFD5DBE2)

/** Het vraagteken rechts van het tandwiel (en rechtsboven op het inlogscherm): uitleg over de pagina die open staat. */
@Composable
fun ManualButton(onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
        Box(Modifier.size(24.dp).border(1.5.dp, VC.Blue, CircleShape), contentAlignment = Alignment.Center) {
            Text("?", style = ts(15.sp, 17.sp, FontWeight.Bold, VC.Blue))
        }
    }
}

/**
 * Een plek in de hele handleiding: tabblad of zoekopdracht, wat er open staat en hoe ver er is geschoven.
 * [target] is het onderdeel waar een link naartoe ging; daar schuift het scherm één keer heen.
 */
class ManualPlace(val tab: Int = 0, val query: String = "", open: String? = null, val target: String? = null) {
    var open by mutableStateOf(open)
    val scroll = ScrollState(0)
    var arrived = target == null
}

/** Waar je bent in de hele handleiding. Een link onthoudt de vorige plek, zodat je met Terug weer op dezelfde hoogte uitkomt. */
class ManualNav {
    var place by mutableStateOf(ManualPlace())
        private set
    private val previous = mutableStateListOf<ManualPlace>()
    val canGoBack get() = previous.isNotEmpty()

    /** Zelf ergens heen (tabblad, zoeken): dan is er geen weg terug meer nodig. */
    fun show(p: ManualPlace) { previous.clear(); place = p }

    /** Een link volgen: x = pagina, x.y = onderdeel van een pagina, s.x = stappenplan, m.x = melding. */
    fun follow(link: String) { previous += place; place = placeOf(link) }

    /** Terug naar waar de link stond; false als er niets meer is om naar terug te gaan. */
    fun back(): Boolean {
        place = previous.removeLastOrNull() ?: return false
        return true
    }

    companion object {
        fun placeOf(link: String): ManualPlace = when {
            link.startsWith("s.") -> ManualPlace(1, open = link, target = link)
            link.startsWith("m.") -> ManualPlace(2, open = link, target = link)
            else -> link.removePrefix("p.").let { ManualPlace(0, open = it.substringBefore('.'), target = "p.$it") }
        }
    }
}

/** Links in de tekst: naar een plek in de handleiding, en naar de pagina's van de app die in [pages] staan. Null = gewone tekst. */
private class Links(val pages: Set<String>, val onFollow: (String) -> Unit, val onApp: (String) -> Unit)

private val LocalLinks = compositionLocalOf<Links?> { null }

/**
 * Het paneel over de app heen: de uitleg per pagina (onderin, de pagina blijft erachter zichtbaar) of de hele handleiding (volledig scherm).
 * [pages]: de pagina's waar de hele handleiding naartoe mag springen; leeg op het inlogscherm.
 */
@Composable
fun ManualOverlay(app: VictronApp, rights: List<RoleRights>, pages: Set<String> = emptySet(), loggedIn: Boolean = true) {
    val open = app.manual ?: return
    var language by remember { mutableStateOf(Manual.language(app)) }
    val manual = remember(language) { Manual.load(app, language) }
    val nav = remember { ManualNav() }
    androidx.activity.compose.BackHandler { if (open != MANUAL_ALL || !nav.back()) app.manual = null }
    val panel = @Composable {
        ManualPanel(
            manual, open, nav, rights, pages, { Manual.pictures(app, it) },
            onLanguage = { language = it; Manual.setLanguage(app, it) }, onAll = { app.manual = MANUAL_ALL },
            onApp = { app.manual = null; app.goTo = it }, onClose = { app.manual = null },
        )
    }
    // Vasthouden vergrendelt ook als de handleiding open staat; op het inlogscherm valt er niets te vergrendelen
    if (loggedIn) HoldToLock({ app.sessions.lock() }) { panel() } else panel()
}

@Composable
fun ManualPanel(
    m: Manual, open: String, nav: ManualNav, rights: List<RoleRights>, pages: Set<String>, pictures: (String) -> List<ImageBitmap>,
    onLanguage: (String) -> Unit, onAll: () -> Unit, onApp: (String) -> Unit, onClose: () -> Unit,
) {
    val start = m.pages.indexOfFirst { it.id == open }
    if (start < 0) Column(Modifier.fillMaxSize().background(VC.Bg).tapCatcher {}.statusBarsPadding().navigationBarsPadding().imePadding()) {
        val focus = LocalFocusManager.current
        CompositionLocalProvider(LocalLinks provides Links(pages, { focus.clearFocus(); nav.follow(it) }, onApp)) { FullManual(m, nav, rights, pictures, onLanguage, onClose) }
    } else Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).tapCatcher(onClose), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(0.8f).clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(VC.Card).tapCatcher {}.navigationBarsPadding(),
        ) { PageSheet(m, start, rights, onLanguage, { nav.show(ManualNav.placeOf(it)); onAll() }, onClose) }
    }
}

/** De uitleg achter het vraagteken, alleen tekst. Vegen toont de uitleg van de andere pagina's; de app erachter blijft staan. */
@Composable
private fun ColumnScope.PageSheet(m: Manual, start: Int, rights: List<RoleRights>, onLanguage: (String) -> Unit, onAll: (String) -> Unit, onClose: () -> Unit) {
    val pager = rememberPagerState(start) { m.pages.size }
    val scope = rememberCoroutineScope()
    Head(m.pages[pager.currentPage].title, onClose)
    LanguagePills(m, onLanguage)
    HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.Top) { i ->
        val page = m.pages[i]
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(manualMarkup(page.intro), style = ts(15.sp, 21.sp, color = Body), modifier = Modifier.padding(bottom = 8.dp))
            if (page.id == "rollen") RoleTable(m, rights)
            RoleRules(m, page.id, rights)
            Items(page.items)
        }
    }
    HorizontalDivider(color = VC.Border)
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        val at = pager.currentPage
        @Composable
        fun Side(i: Int, text: String, align: TextAlign) = Text(
            text, style = ts(13.sp, 17.sp, color = VC.Muted), textAlign = align, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).clickable(enabled = i in m.pages.indices) { scope.launch { pager.animateScrollToPage(i) } }.padding(10.dp),
        )
        Side(at - 1, m.pages.getOrNull(at - 1)?.let { "‹ ${it.title}" } ?: "", TextAlign.Start)
        Text("${at + 1}/${m.pages.size}", style = ts(12.sp, 16.sp, color = VC.Muted))
        Side(at + 1, m.pages.getOrNull(at + 1)?.let { "${it.title} ›" } ?: "", TextAlign.End)
    }
    HorizontalDivider(color = VC.Border)
    Box(Modifier.fillMaxWidth().clickable { onAll(m.pages[pager.currentPage].id) }.padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
        Text(m.ui("alles"), style = ts(15.sp, 19.sp, FontWeight.SemiBold, VC.Blue))
    }
}

/** De hele handleiding: zoeken, en per pagina, stappenplan en melding. */
@Composable
private fun ColumnScope.FullManual(m: Manual, nav: ManualNav, rights: List<RoleRights>, pictures: (String) -> List<ImageBitmap>, onLanguage: (String) -> Unit, onClose: () -> Unit) {
    val place = nav.place
    Head(m.ui("handleiding"), onClose, if (nav.canGoBack) ({ nav.back() }) else null)
    LanguagePills(m, onLanguage)
    OutlinedTextField(
        place.query, { nav.show(ManualPlace(place.tab, it)) }, placeholder = { Text(m.ui("zoek"), maxLines = 1) }, singleLine = true,
        trailingIcon = if (place.query.isEmpty()) null else ({ IconButton({ nav.show(ManualPlace(place.tab)) }) { Icon(Icons.Default.Close, null, tint = VC.Muted) } }),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
    )
    if (place.query.isBlank()) Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
        listOf("paginas", "stappen", "meldingen").forEachIndexed { i, k ->
            Column(Modifier.weight(1f).clickable { nav.show(ManualPlace(i)) }, horizontalAlignment = Alignment.CenterHorizontally) {
                FitText(m.ui(k), ts(14.sp, 20.sp, if (place.tab == i) FontWeight.Bold else FontWeight.Normal, if (place.tab == i) VC.Text else VC.Muted), Modifier.padding(vertical = 8.dp))
                Box(Modifier.fillMaxWidth().height(2.dp).background(if (place.tab == i) VC.Blue else VC.Border))
            }
        }
    }
    // Hoogte van het onderdeel waar een link naartoe gaat, gemeten vanaf de bovenkant van het schuifvenster
    var top by remember { mutableStateOf(0f) }
    var targetY by remember(place) { mutableStateOf<Float?>(null) }
    LaunchedEffect(place) {
        if (place.arrived) return@LaunchedEffect
        repeat(2) { withFrameNanos { } }
        targetY?.let { place.scroll.scrollTo((place.scroll.value + it - top).toInt()) }
        place.arrived = true
    }
    val anchor: (String) -> Modifier = { id ->
        if (id != place.target) Modifier
        else Modifier.onGloballyPositioned { targetY = it.positionInRoot().y }.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(VC.Chip).padding(horizontal = 8.dp)
    }
    // Eigen schuifstand per plek
    key(place) {
        Column(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { top = it.positionInRoot().y }.verticalScroll(place.scroll).padding(horizontal = 16.dp, vertical = 8.dp)) {
            when {
                place.query.isNotBlank() -> Found(m, place.query)
                place.tab == 1 -> Items(m.steps, place.open, anchor) { place.open = it }
                place.tab == 2 -> {
                    Text(manualMarkup(m.ui("meldinguitleg")), style = ts(14.sp, 20.sp, color = Body), modifier = Modifier.padding(bottom = 6.dp))
                    Items(m.messages, place.open, anchor) { place.open = it }
                }
                else -> Pages(m, place, anchor, rights, pictures)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Zoekresultaten; een tik op de titel gaat naar de plek zelf. */
@Composable
private fun Found(m: Manual, query: String) {
    val links = LocalLinks.current
    val found = remember(m, query) { m.search(query) }
    if (found.isEmpty()) Text(m.ui("niets").replace("{q}", query.trim()), style = ts(14.sp, 20.sp, color = VC.Muted), modifier = Modifier.padding(top = 8.dp))
    found.forEach { (where, item) ->
        Column(Modifier.fillMaxWidth().clickable(enabled = links != null) { links?.onFollow?.invoke(item.id) }.padding(top = 12.dp)) {
            Text(where, style = ts(12.sp, 15.sp, color = VC.Muted))
            Text(item.title, style = ts(15.sp, 20.sp, FontWeight.SemiBold, VC.Blue))
        }
        Parts(item)
    }
}

@Composable
private fun Pages(m: Manual, place: ManualPlace, anchor: (String) -> Modifier, rights: List<RoleRights>, pictures: (String) -> List<ImageBitmap>) {
    val links = LocalLinks.current
    Text(manualMarkup(m.ui("inleiding")), style = ts(14.sp, 20.sp, color = Body), modifier = Modifier.padding(bottom = 4.dp))
    m.pages.groupBy { it.group }.forEach { (group, pages) ->
        Text(group, style = ts(13.sp, 17.sp, FontWeight.Bold, VC.Muted), modifier = Modifier.padding(top = 14.dp, bottom = 2.dp))
        pages.forEach { p ->
            Box(anchor("p.${p.id}")) { Fold(p.title, place.open == p.id, big = true) { place.open = if (place.open == p.id) null else p.id } }
            if (place.open == p.id) Column(Modifier.padding(start = 10.dp, bottom = 10.dp)) {
                Text(manualMarkup(p.intro), style = ts(14.sp, 20.sp, color = Body), modifier = Modifier.padding(bottom = 4.dp))
                if (links != null && p.id in links.pages) Row(
                    Modifier.padding(vertical = 4.dp).height(36.dp).border(1.dp, VC.Blue, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp)).clickable { links.onApp(p.id) }.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(m.ui("open"), style = ts(14.sp, 18.sp, FontWeight.SemiBold, VC.Blue))
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, null, tint = VC.Blue, modifier = Modifier.size(16.dp))
                }
                Pictures(remember(p.id) { pictures(p.id) }, p.title)
                if (p.id == "rollen") RoleTable(m, rights)
                RoleRules(m, p.id, rights)
                p.items.forEach { i ->
                    Column(Modifier.padding(top = 10.dp)) {
                        Box(anchor(i.id)) { Text(i.title, style = ts(14.sp, 19.sp, FontWeight.SemiBold)) }
                        Parts(i)
                    }
                }
            }
            HorizontalDivider(color = VC.Border)
        }
    }
}

/** Per rol wat die op deze pagina mag. De eigen rol is blauw. */
@Composable
private fun RoleRules(m: Manual, page: String, rights: List<RoleRights>) {
    val rules = rights.map { it to it.rules(page) }
    if (rules.all { it.second.isEmpty() }) return
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).background(VC.Bg, RoundedCornerShape(12.dp)).border(1.dp, VC.Border, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(m.ui("rollen"), style = ts(12.sp, 16.sp, FontWeight.Bold, VC.Muted))
        rules.forEach { (r, keys) ->
            Text(buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = if (r.me) VC.Blue else VC.Text)) { append(m.role(r)) }
                append("  "); append(keys.joinToString(" ") { m.rule(it) })
            }, style = ts(13.sp, 18.sp, color = Body))
        }
    }
}

private fun Manual.role(r: RoleRights) = ui("rol." + r.role.name.lowercase()) + if (r.me) " (${ui("jij")})" else ""

/** Alle pagina's met wat elke rol er mag; een tik op een regel opent de uitleg van die pagina. */
@Composable
private fun RoleTable(m: Manual, rights: List<RoleRights>) {
    val links = LocalLinks.current
    @Composable
    fun Line(first: @Composable () -> Unit, cells: List<Pair<String, Color>>, bold: Boolean, onClick: (() -> Unit)?) = Row(
        Modifier.fillMaxWidth().clickable(enabled = onClick != null) { onClick?.invoke() }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1.6f)) { first() }
        cells.forEach { (t, c) -> Box(Modifier.weight(1f).padding(horizontal = 3.dp), contentAlignment = Alignment.Center) { FitText(t, ts(12.sp, 16.sp, if (bold) FontWeight.Bold else FontWeight.Normal, c)) } }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).background(VC.Bg, RoundedCornerShape(12.dp)).border(1.dp, VC.Border, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 4.dp)) {
        Line({}, rights.map { m.ui("rol." + it.role.name.lowercase()) to if (it.me) VC.Blue else VC.Text }, true, null)
        ROLE_PAGES.mapNotNull { m.page(it) }.forEachIndexed { i, p ->
            HorizontalDivider(color = VC.Border)
            if (i == 0 || m.page(ROLE_PAGES[i - 1])?.group != p.group) Text(p.group, style = ts(12.sp, 16.sp, FontWeight.Bold, VC.Muted), modifier = Modifier.padding(top = 8.dp))
            Line({ Text(p.title.substringBefore(" ("), style = ts(13.sp, 17.sp, color = if (links == null) VC.Text else VC.Blue)) }, rights.map { r ->
                // Bij Instellingen ziet een gebruiker of gast alleen het blok Profiel
                val a = r.access(p.id)
                if (p.id == "set" && !r.admin) m.ui("kan.profiel") to VC.Sun
                else m.ui(a.key) to when (a) { Access.CONTROL -> VC.Green; Access.VIEW -> VC.Text; Access.NONE -> VC.Muted }
            }, false, links?.let { { it.onFollow(p.id) } })
        }
    }
}

/** Zo ziet de pagina eruit. Klein naast de tekst; een tik toont de afbeelding op volle breedte en nog een tik weer klein. */
@Composable
private fun Pictures(images: List<ImageBitmap>, title: String) {
    var large by remember { mutableStateOf<Int?>(null) }
    if (images.isEmpty()) return
    val shown = large?.let { listOf(it) } ?: images.indices.toList()
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        shown.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { i ->
                    Image(
                        images[i], title, contentScale = ContentScale.FillWidth,
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).border(1.dp, VC.Border, RoundedCornerShape(12.dp)).clickable { large = if (large == i) null else i },
                    )
                }
                // Alleen in de rij: half zo breed als het scherm, zodat hij in beeld past
                if (row.size == 1 && large == null) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** Uitklapbare onderdelen; er staat er steeds één open. */
@Composable
private fun Items(items: List<ManualItem>) {
    var open by remember { mutableStateOf<String?>(null) }
    Items(items, open, { Modifier }) { open = it }
}

@Composable
private fun Items(items: List<ManualItem>, open: String?, anchor: (String) -> Modifier, onOpen: (String?) -> Unit) = items.forEach { i ->
    HorizontalDivider(color = VC.Border)
    Box(anchor(i.id)) { Fold(i.title, open == i.id) { onOpen(if (open == i.id) null else i.id) } }
    if (open == i.id) Box(Modifier.padding(bottom = 12.dp)) { Parts(i) }
}

@Composable
private fun Fold(title: String, open: Boolean, big: Boolean = false, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Text(title, style = ts(if (big) 16.sp else 15.sp, 20.sp, if (big || open) FontWeight.SemiBold else FontWeight.Normal), modifier = Modifier.weight(1f))
    Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null, tint = VC.Muted, modifier = Modifier.size(22.dp))
}

/** Alinea's; bij een stappenplan genummerd. */
@Composable
private fun Parts(item: ManualItem) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    val steps = item.id.startsWith("s.")
    item.parts.forEachIndexed { i, p ->
        Row {
            if (steps) Text("${i + 1}.", style = ts(14.sp, 20.sp, FontWeight.Bold, VC.Blue), modifier = Modifier.width(24.dp))
            Text(manualMarkup(p), style = ts(14.sp, 20.sp, color = Body))
        }
    }
}

@Composable
private fun Head(title: String, onClose: () -> Unit, onBack: (() -> Unit)? = null) = Row(Modifier.fillMaxWidth().padding(start = if (onBack == null) 16.dp else 4.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Terug", tint = VC.Text) }
    Text(title, style = ts(20.sp, 25.sp, FontWeight.Bold), modifier = Modifier.weight(1f))
    IconButton(onClose) { Icon(Icons.Default.Close, "Sluiten", tint = VC.Text) }
}

@Composable
private fun LanguagePills(m: Manual, onLanguage: (String) -> Unit) = Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
    Manual.LANGUAGES.forEach { (id, name) ->
        val on = id == m.language
        Box(
            Modifier.weight(if (id == "nl") 1.25f else 1f).height(30.dp).clip(RoundedCornerShape(15.dp)).background(if (on) VC.Chip else Color.Transparent)
                .border(1.dp, if (on) VC.Blue else VC.Border, RoundedCornerShape(15.dp)).clickable { onLanguage(id) }.padding(horizontal = 5.dp),
            contentAlignment = Alignment.Center,
        ) { FitText(name, ts(12.sp, 15.sp, if (on) FontWeight.Bold else FontWeight.Normal, if (on) VC.Text else VC.Muted)) }
    }
}

/** Vangt tikken af, zodat ze niet op de pagina erachter terechtkomen. */
@Composable
private fun Modifier.tapCatcher(onTap: () -> Unit): Modifier = clickable(remember { MutableInteractionSource() }, indication = null, onClick = onTap)

private val Markup = Regex("\\[(.+?)]\\(([a-z:.]+)\\)|\\*\\*(.+?)\\*\\*")
private val LinkStyle = TextLinkStyles(SpanStyle(color = VC.Blue, textDecoration = TextDecoration.Underline))

/**
 * **vet** en [tekst](plek) naar opgemaakte tekst. Een link naar app:pagina gaat naar de app zelf en heeft een pijltje; mag je die
 * pagina niet openen, dan is het gewone tekst. Achter het vraagteken zijn er geen links.
 */
@Composable
private fun manualMarkup(t: String): AnnotatedString {
    val links = LocalLinks.current
    return remember(t, links) {
        buildAnnotatedString {
            var at = 0
            Markup.findAll(t).forEach { f ->
                append(t.substring(at, f.range.first)); at = f.range.last + 1
                val (label, link, bold) = f.destructured
                val page = link.removePrefix("app:")
                val inApp = page != link
                when {
                    bold.isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = VC.Text)) { append(bold) }
                    links == null || inApp && page !in links.pages ->
                        if (label.startsWith("**")) withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = VC.Text)) { append(label.trim('*')) } else append(label)
                    else -> withLink(LinkAnnotation.Clickable(link, LinkStyle) { if (inApp) links.onApp(page) else links.onFollow(link) }) {
                        withStyle(SpanStyle(fontWeight = if (label.startsWith("**")) FontWeight.Bold else FontWeight.SemiBold)) { append(label.trim('*')) }
                        if (inApp) append(" ↗\uFE0E")
                    }
                }
            }
            append(t.substring(at))
        }
    }
}

package com.victronapp.ui

import com.victronapp.data.Role
import com.victronapp.data.Session

/** Een rol in de handleiding; wat hij mag, staat vast bij [Role]. [me]: met deze rol ben je ingelogd. */
data class RoleRights(val role: Role, val me: Boolean) {
    val admin get() = role == Role.ADMIN
}

/** De drie rollen; [session] = wie er is ingelogd (een tijdelijke beheerder telt als beheerder). */
fun roleRights(session: Session?): List<RoleRights> = Role.entries.map {
    RoleRights(it, session != null && it == if (session.isAdmin) Role.ADMIN else session.account.role)
}

/** Hoe ver een rol op een pagina komt: niet openen, kijken of ook bedienen. */
enum class Access(val key: String) { NONE("kan.niet"), VIEW("kan.zien"), CONTROL("kan.bedienen") }

/** De pagina's in het overzicht per rol, in de volgorde van de app. */
val ROLE_PAGES = listOf("dash", "stats", "dess", "jk", "gez", "ev", "set", "rstatus", "rbed", "rplan", "rana", "rset")

/** Moet gelijk lopen met wat de schermen zelf afdwingen (MainScreen, RessScreen, SettingsScreen en HealthScreen). */
fun RoleRights.access(page: String): Access = when (page) {
    "ev", "rbed", "rplan" -> if (role.canControl) Access.CONTROL else Access.VIEW
    "gez" -> if (admin) Access.CONTROL else Access.VIEW
    "rset" -> if (admin) Access.CONTROL else Access.NONE
    "set" -> Access.CONTROL
    else -> Access.VIEW
}

/** De beperkingen op een pagina als sleutels van de teksten r.… in de handleiding; leeg als de pagina voor elke rol gelijk is. */
fun RoleRights.rules(page: String): List<String> = when (page) {
    "inloggen" -> listOf(if (admin) "code" else "pin")
    "widgets" -> listOf(if (role.canControl) "widget" else "widgetniet")
    "gez" -> listOf(if (admin) "leer" else "leerniet")
    "ev", "rbed" -> listOf(if (role.canControl) "bedienen" else "bedienniet")
    "rplan" -> listOf(if (role.canControl) "herbereken" else "kijken")
    "set" -> listOf(if (admin) "alles" else "profiel")
    "rset" -> listOf(if (admin) "alles" else "dicht")
    else -> emptyList()
}

/** De pagina's waar de handleiding naartoe mag springen: alleen wat deze rol kan openen. [health]: RESS stuurt de accugezondheid. */
fun RoleRights.appPages(health: Boolean): Set<String> = ROLE_PAGES.filter { access(it) != Access.NONE && (it != "gez" || health) }.toSet()

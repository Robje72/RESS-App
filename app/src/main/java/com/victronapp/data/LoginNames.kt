package com.victronapp.data

import com.victronapp.victron.CerboAccount

/**
 * Een naam van de Cerbo voor het inlogscherm. [show] = de eigen keuze bij Profiel op deze telefoon; null = nog niet gekozen,
 * dan staat een Beheerder er niet en de rest wel. Een verborgen naam verschijnt na 5 seconden vasthouden.
 */
data class LoginName(val id: String, val role: Role, val show: Boolean?)

/** De namen van de Cerbo met de keuze van ieder die op deze telefoon heeft ingelogd. */
fun AppConfig.loginNames(list: List<CerboAccount>): List<LoginName> =
    list.map { c -> LoginName(c.id, c.role, accounts.find { it.id == ConfigRepository.CERBO + c.id }?.showName) }

/**
 * De namen die zonder vasthouden zichtbaar zijn; er is er altijd minstens één, ook als de laatste zichtbare van de Cerbo verdwijnt of
 * uit gaat: dan iedereen die zichzelf niet heeft verborgen (zoals bij alleen beheerders), en anders één naam, liefst geen beheerder.
 */
fun visibleNames(all: List<LoginName>): Set<String> {
    val open = openNames(all)
    return open.ifEmpty { listOfNotNull(all.minByOrNull { it.role == Role.ADMIN }) }.map { it.id }.toSet()
}

/** Mag [id] zijn naam verbergen? Alleen als er nu nog iemand anders zichtbaar is; de laatste zichtbare naam blijft staan. */
fun mayHideName(id: String, all: List<LoginName>): Boolean = (visibleNames(all) - id).isNotEmpty()

private fun openNames(all: List<LoginName>) =
    all.filter { it.show ?: (it.role != Role.ADMIN) }.ifEmpty { all.filter { it.show == null } }

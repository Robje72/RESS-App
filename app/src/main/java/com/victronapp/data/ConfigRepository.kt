package com.victronapp.data

import com.victronapp.security.Hasher
import com.victronapp.security.SecureStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

/** Alle instellingen en accounts, versleuteld opgeslagen. */
class ConfigRepository(private val store: SecureStore) {
    private val _config = MutableStateFlow(load())
    val config: StateFlow<AppConfig> = _config

    /**
     * Accounts van de Cerbo spiegelen op de telefoon (id "cerbo:<id>"): naam, rol en actief volgen de Cerbo,
     * de pincodecontrole (laatst goed gebruikte pincode, als hash) en vingerafdruk blijven van de telefoon.
     * Accounts die op de Cerbo verdwenen zijn, verdwijnen ook hier. Is een pincode ergens anders gewijzigd, dan vervallen de bewaarde pincode en
     * de vingerafdruk: die accounts komen terug. [ts] = tijd van de lijst op de Cerbo.
     */
    fun syncCerbo(list: List<com.victronapp.victron.CerboAccount>, ts: Long): Set<String> {
        if (real != null) return emptySet()
        val gonePins = mutableSetOf<String>()
        val ids = list.associateBy { CERBO + it.id }
        val c = config.value
        // Alleen nog gebruikers van de Cerbo: accounts die alleen op de telefoon stonden, vervallen.
        val next = c.accounts.mapNotNull { a ->
            if (!a.id.startsWith(CERBO)) return@mapNotNull null
            val x = ids[a.id] ?: return@mapNotNull null
            val b = a.copy(name = x.name, role = x.role, active = x.active)
            when {
                a.pinGone || x.id in ownPins -> b
                b.pinAt == null -> b.copy(pinAt = maxOf(ts, x.pinTs ?: 0).takeIf { it > 0 })
                x.pinTs != null && x.pinTs > b.pinAt -> { gonePins += a.id; b.copy(pinHash = "", biometric = false) }
                else -> b
            }
        }
        if (next != c.accounts) update { cfg ->
            val gone = cfg.accounts.map { it.id }.toSet() - next.map { it.id }.toSet()
            cfg.copy(
                accounts = next,
                deviceAccountId = cfg.deviceAccountId.takeIf { it !in gone },
                trustedAccounts = cfg.trustedAccounts - gone,
                widget = if (cfg.widget.accountId in gone) cfg.widget.copy(accountId = null) else cfg.widget,
            )
        }
        return gonePins
    }

    /** Accounts op de Cerbo waarvan deze app nu zelf de pincode wijzigt: dat telt niet als ergens anders gewijzigd. */
    @Volatile var ownPins: Set<String> = emptySet()

    /** Na een geslaagde inlog op de Cerbo: account op de telefoon bijwerken of aanmaken, met de pincode als hash voor onderweg. */
    fun upsertCerbo(x: com.victronapp.victron.CerboAccount, pin: String, at: Long? = null): Account {
        val id = CERBO + x.id
        val salt = Hasher.newSalt()
        val old = config.value.accounts.find { it.id == id }
        val acc = (old ?: Account(id, x.name, x.role, salt, "")).copy(
            name = x.name, role = x.role, active = true, pinSalt = salt, pinHash = Hasher.hash(pin, salt), defaultPin = false, pinAt = at,
        )
        update { c ->
            c.copy(
                accounts = if (old == null) c.accounts + acc else c.accounts.map { if (it.id == id) acc else it },
                widget = if (c.widget.accountId == null && x.role == Role.USER) c.widget.copy(accountId = id) else c.widget,
            )
        }
        return acc
    }

    /** Is er een actieve beheerder? Zo niet, dan moet de eerste registratie een Beheerder zijn. */
    fun hasActiveAdmin() = config.value.accounts.any { it.role == Role.ADMIN && it.active }

    /** Naamregels bij registreren: 1 tot 10 tekens en uniek (hoofdletters tellen niet). */
    fun nameProblem(name: String): String? {
        val n = name.trim()
        return when {
            n.isEmpty() -> "Vul een naam in"
            n.length > 10 -> "Maximaal 10 tekens"
            config.value.accounts.any { it.name.equals(n, ignoreCase = true) } -> "Deze naam is al geregistreerd"
            else -> null
        }
    }

    /** Nieuwe registratie: Beheerder meteen actief, Gebruiker en Gast pas na activeren door een beheerder. */
    fun register(name: String, role: Role, pin: String): Account {
        val acc = newAccount(name, role, pin, null).copy(active = role == Role.ADMIN)
        update { c ->
            c.copy(
                accounts = c.accounts + acc,
                widget = if (c.widget.accountId == null && role == Role.USER) c.widget.copy(accountId = acc.id) else c.widget,
            )
        }
        return acc
    }

    private fun load(): AppConfig =
        store.get(KEY)?.let { runCatching { AppConfig.fromJson(it) }.getOrNull() } ?: AppConfig()

    /** Echte configuratie terwijl Demo actief is; wijzigingen in Demo worden niet opgeslagen. */
    @Volatile private var real: AppConfig? = null
    val isDemo get() = real != null

    /** De echte configuratie, ook tijdens de demo: voor de widgets en de laadtimer, die op de achtergrond gewoon doorwerken. */
    val own: AppConfig get() = real ?: _config.value

    @Synchronized
    fun enterDemo(make: (AppConfig) -> AppConfig) {
        if (real != null) return
        real = _config.value
        _config.value = make(_config.value)
    }

    @Synchronized
    fun exitDemo() {
        real?.let { _config.value = it }
        real = null
    }

    @Synchronized
    fun update(change: (AppConfig) -> AppConfig) {
        val next = change(_config.value)
        if (real == null) store.put(KEY, next.toJson())
        _config.value = next
    }

    fun newAccount(name: String, role: Role, pin: String, password: String?): Account {
        val pinSalt = Hasher.newSalt()
        val pwSalt = password?.takeIf { it.isNotEmpty() && role != Role.GUEST }?.let { Hasher.newSalt() }
        return Account(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            role = role,
            pinSalt = pinSalt,
            pinHash = Hasher.hash(pin, pinSalt),
            pwSalt = pwSalt,
            pwHash = pwSalt?.let { Hasher.hash(password!!, it) },
        )
    }

    fun addAccount(account: Account) = update { it.copy(accounts = it.accounts + account) }

    fun replaceAccount(account: Account) = update { c ->
        c.copy(accounts = c.accounts.map { if (it.id == account.id) account else it })
    }

    fun deleteAccount(id: String) = update { c ->
        c.copy(
            accounts = c.accounts.filterNot { it.id == id },
            deviceAccountId = c.deviceAccountId.takeIf { it != id },
            trustedAccounts = c.trustedAccounts - id,
            widget = if (c.widget.accountId == id) c.widget.copy(accountId = null) else c.widget,
        )
    }

    /**
     * Pincoderegels: precies 6 cijfers, niet 123456 of 654321 en niet de pincode van een ander account.
     * Geeft de foutmelding terug, of null als de pincode mag.
     */
    fun pinProblem(accountId: String?, pin: String): String? = when {
        pin.length != 6 || !pin.all { it.isDigit() } -> "Kies precies 6 cijfers"
        pin == DefaultPins.USER || pin == DefaultPins.ADMIN -> "$pin is niet toegestaan"
        config.value.accounts.any { it.id != accountId && Hasher.verify(pin, it.pinSalt, it.pinHash) } ->
            "Deze pincode is al in gebruik bij een ander account"
        else -> null
    }

    /** [at] = de tijd op de Cerbo bij het antwoord op de wijziging. */
    fun setPin(account: Account, pin: String, at: Long? = null): Account {
        require(!account.pinFixed) { "De gastpincode is niet te wijzigen" }
        val salt = Hasher.newSalt()
        return account.copy(pinSalt = salt, pinHash = Hasher.hash(pin, salt), defaultPin = false, pinAt = at).also { replaceAccount(it) }
    }

    fun setPassword(account: Account, password: String): Account {
        val salt = Hasher.newSalt()
        return account.copy(pwSalt = salt, pwHash = Hasher.hash(password, salt)).also { replaceAccount(it) }
    }

    fun resetAll() {
        if (real != null) return // in Demo wordt niets gewist
        store.clear()
        _config.value = AppConfig()
    }

    companion object {
        private const val KEY = "app_config"
        /** Voorvoegsel van accounts die van de Cerbo komen. */
        const val CERBO = "cerbo:"
    }
}

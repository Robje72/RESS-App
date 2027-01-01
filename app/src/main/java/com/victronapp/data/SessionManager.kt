package com.victronapp.data

import android.os.SystemClock
import com.victronapp.security.Hasher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class Session(val account: Account, val elevated: Boolean = false, val demo: Boolean = false) {
    val isAdmin get() = account.role == Role.ADMIN || elevated
    val canControl get() = isAdmin || account.role.canControl
}

sealed interface LoginResult {
    data object Ok : LoginResult
    data object WrongPin : LoginResult
    data object WrongPassword : LoginResult
    data object Inactive : LoginResult
    data class LockedOut(val seconds: Long) : LoginResult
}

/** Houdt bij wie ingelogd is, telt foute pogingen en regelt tijdelijke adminrechten. */
class SessionManager(private val repo: ConfigRepository) {
    private val _session = MutableStateFlow<Session?>(null)
    val session: StateFlow<Session?> = _session

    private var failures = 0
    private var lockedUntil = 0L
    private var backgroundSince = 0L

    fun lockoutRemaining(): Long =
        ((lockedUntil - SystemClock.elapsedRealtime()) / 1000).coerceAtLeast(0)

    private fun registerFailure() {
        failures++
        if (failures >= 5) {
            val seconds = 30L shl (failures - 5).coerceAtMost(6)
            lockedUntil = SystemClock.elapsedRealtime() + seconds * 1000
        }
    }

    fun login(account: Account, pin: String, password: String?): LoginResult {
        lockoutRemaining().takeIf { it > 0 }?.let { return LoginResult.LockedOut(it) }
        val config = repo.config.value
        if (!account.active) return LoginResult.Inactive
        if (account.needsPassword && account.id !in config.trustedAccounts) {
            if (password == null || !Hasher.verify(password, account.pwSalt!!, account.pwHash!!)) {
                registerFailure(); return LoginResult.WrongPassword
            }
        }
        if (!Hasher.verify(pin, account.pinSalt, account.pinHash)) {
            registerFailure(); return LoginResult.WrongPin
        }
        if (account.needsPassword) repo.update { it.copy(trustedAccounts = it.trustedAccounts + account.id) }
        start(account)
        return LoginResult.Ok
    }

    /**
     * Eerste keer inloggen: zoek het account van deze rol met deze pincode.
     * Bij [start] wordt meteen ingelogd; anders alleen gecontroleerd (Admin moet nog de Authenticator-code geven).
     */
    fun loginByPin(role: Role, pin: String, start: Boolean): Pair<LoginResult, Account?> {
        lockoutRemaining().takeIf { it > 0 }?.let { return LoginResult.LockedOut(it) to null }
        val acc = repo.config.value.accounts.filter { it.role == role }.firstOrNull { Hasher.verify(pin, it.pinSalt, it.pinHash) }
        if (acc == null) { registerFailure(); return LoginResult.WrongPin to null }
        if (start) start(acc) else failures = 0
        return LoginResult.Ok to acc
    }

    /** Ingelogd zonder pincode na een geldige herstelcode; daarna moet een nieuwe pincode gekozen worden. */
    var pinRecovered = false

    fun loginRecovered(account: Account) {
        repo.replaceAccount(account.copy(defaultPin = true))
        pinRecovered = true
        start(repo.config.value.accounts.first { it.id == account.id })
    }

    fun registerWrongCode() = registerFailure()

    /** Aanroepen na een geslaagde vingerafdruk. */
    fun loginBiometric(account: Account) { if (account.active) start(account) }

    private fun start(account: Account) {
        failures = 0
        lockedAccount = null
        lastActivity = SystemClock.elapsedRealtime()
        _session.value = Session(account)
        if (repo.config.value.deviceAccountId != account.id) repo.update { it.copy(deviceAccountId = account.id) }
        // Hoort de widget nog bij niemand (nieuwe telefoon, of een backup teruggezet), dan bij wie het eerst inlogt en mag bedienen
        if (account.role.canControl && repo.config.value.widget.accountId == null) repo.update { it.copy(widget = it.widget.copy(accountId = account.id)) }
    }

    /** Inloggen na een al gecontroleerde pincode plus Authenticator-code (beheerder met standaardpincode). */
    fun startVerified(account: Account) = start(account)

    /** Gebruiker voert een admin-pincode in voor tijdelijke adminrechten. */
    fun elevate(pin: String): Boolean {
        val current = _session.value ?: return false
        if (lockoutRemaining() > 0) return false
        val admin = repo.config.value.accounts.filter { it.role == Role.ADMIN && it.active }
            .firstOrNull { Hasher.verify(pin, it.pinSalt, it.pinHash) }
        if (admin == null) { registerFailure(); return false }
        failures = 0
        elevatedBy = admin.name to pin
        _session.value = current.copy(elevated = true)
        return true
    }

    /** Beheerder (naam en pincode) die de tijdelijke adminrechten gaf, alleen in het geheugen: voor beheeropdrachten op de Cerbo. */
    @Volatile var elevatedBy: Pair<String, String>? = null
        private set

    /** Naam en pincode van de beheerder die nu ingelogd is, of die een gebruiker tijdelijk rechten gaf. null = de pincode is niet bekend (vingerafdruk). */
    fun adminPin(): Pair<String, String>? = elevatedBy ?: cerboPin?.let { p -> session.value?.account?.name?.let { it to p } }

    /** De beheerder die de tijdelijke rechten gaf, wijzigde de eigen naam of pincode. */
    fun updateElevated(name: String, pin: String) { if (elevatedBy != null) elevatedBy = name to pin }

    /** Eigen naam gewijzigd op de Cerbo: meteen in de sessie, de accountlijst volgt vanzelf. */
    fun renameSession(name: String) { _session.value = _session.value?.let { it.copy(account = it.account.copy(name = name)) } }

    /** Admin afmelden: alleen de tijdelijke adminrechten stoppen; de gebruiker blijft aangemeld. */
    fun dropAdmin() {
        elevatedBy = null
        _session.value = _session.value?.copy(elevated = false)
    }

    fun verifyPinOf(account: Account, pin: String): Boolean {
        if (lockoutRemaining() > 0) return false
        return Hasher.verify(pin, account.pinSalt, account.pinHash).also { if (!it) registerFailure() }
    }

    fun refreshAccount() {
        val s = _session.value ?: return
        val fresh = repo.config.value.accounts.find { it.id == s.account.id }
        _session.value = fresh?.let { s.copy(account = if (s.demo) it.copy(name = "Demo") else it) }
    }

    /** Naam of rol gewijzigd op de Cerbo: meteen in de lopende sessie. Een account dat niet meer bestaat, laat de sessie ongemoeid. */
    fun syncAccount() {
        val s = _session.value?.takeIf { !it.demo } ?: return
        if (repo.config.value.accounts.any { it.id == s.account.id }) refreshAccount()
    }

    /** Van deze accounts is de pincode ergens anders gewijzigd: wie zo is ingelogd, logt opnieuw in, en rechten van zo'n beheerder vervallen. */
    fun pinsGone(ids: Set<String>) {
        val accounts = repo.config.value.accounts.filter { it.id in ids }
        if (accounts.any { a -> a.name.equals(elevatedBy?.first, ignoreCase = true) }) dropAdmin()
        val s = _session.value?.takeIf { !it.demo } ?: return
        if (s.account.id in ids) lock()
    }

    /** Pincode van de laatste inlog op de Cerbo (alleen in het geheugen): voor beheeropdrachten en pincode wijzigen. */
    @Volatile var cerboPin: String? = null

    /**
     * Account van de laatste vergrendeling (knop, vasthouden of automatisch), alleen in het geheugen: dan toont het
     * inlogscherm meteen dat account met de knop Pincode. Na Afmelden of een herstart van de app is het leeg (namenlijst).
     */
    @Volatile var lockedAccount: Account? = null
        private set

    /** Een beheerder geeft de Authenticator-code pas weer na 1 uur zonder activiteit in de app. */
    fun codeExpired(): Boolean = SystemClock.elapsedRealtime() - lastActivity >= 60 * 60_000L

    fun lock() {
        _session.value?.takeIf { !it.demo }?.let { lockedAccount = it.account }
        cerboPin = null
        elevatedBy = null
        val demo = _session.value?.demo == true
        if (demo) repo.exitDemo()
        _session.value = null
        if (demo) onDemoEnd()
    }

    /** De demo is afgesloten: de app gaat terug naar de echte gegevens. */
    var onDemoEnd: () -> Unit = {}

    /** Demo: verzonnen gegevens en instellingen, geen pincode en geen verbinding. Starten via VictronApp.startDemo. */
    fun startDemo(makeConfig: (AppConfig) -> AppConfig) {
        repo.enterDemo(makeConfig)
        val admin = repo.config.value.accounts.firstOrNull { it.role == Role.ADMIN } ?: return
        failures = 0
        _session.value = Session(admin.copy(name = "Demo"), demo = true)
    }

    /** Afmelden: vergeet het laatst gebruikte account op dit toestel en toon weer het inlogscherm met alle namen. */
    fun logout() {
        if (_session.value?.demo == true) return lock() // de demo laat de echte accounts met rust
        repo.update { it.copy(deviceAccountId = null) }
        lock()
        lockedAccount = null
    }

    /** Laatste aanraking in de app (MainActivity.dispatchTouchEvent). */
    @Volatile private var lastActivity = 0L

    fun activity() { if (_session.value != null) lastActivity = SystemClock.elapsedRealtime() }

    fun onBackground() {
        backgroundSince = SystemClock.elapsedRealtime()
    }

    fun onForeground() {
        if (backgroundSince == 0L) return
        if (_session.value?.demo == true) { backgroundSince = 0L; return }
        // Na ontgrendelen niet opnieuw om de pincode vragen zolang de laatste activiteit minder dan 5 min
        // (of de ingestelde, langere tijd) geleden is. Zelf vergrendelen (knop of vasthouden) blijft direct werken.
        val minutes = maxOf(5, repo.config.value.options.autoLockMinutes)
        val idle = SystemClock.elapsedRealtime() - maxOf(backgroundSince, lastActivity)
        if (idle >= minutes * 60_000L) lock()
        backgroundSince = 0L
    }
}

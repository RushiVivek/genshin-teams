package app.genshinteams

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.genshinteams.engine.gear.GearPlan
import app.genshinteams.engine.gear.planGear
import app.genshinteams.engine.good.ImportResult
import app.genshinteams.engine.good.exportGood
import app.genshinteams.engine.good.importGood
import app.genshinteams.engine.hoyolab.GameAccount
import app.genshinteams.engine.hoyolab.HoyolabClient
import app.genshinteams.engine.hoyolab.HoyolabException
import app.genshinteams.engine.hoyolab.Problem
import app.genshinteams.engine.hoyolab.ascensionFor
import app.genshinteams.engine.hoyolab.mergeSync
import app.genshinteams.engine.model.Account
import app.genshinteams.engine.model.OwnedCharacter
import app.genshinteams.engine.model.OwnedWeapon
import app.genshinteams.engine.pack.Pack
import app.genshinteams.engine.pack.hasTeamData
import app.genshinteams.engine.plan.AbyssPlan
import app.genshinteams.engine.plan.Upgrade
import app.genshinteams.engine.plan.planAbyss
import app.genshinteams.engine.plan.suggestUpgrades
import app.genshinteams.engine.score.Filters
import app.genshinteams.engine.score.Team
import app.genshinteams.engine.score.TeamSearch
import app.genshinteams.engine.score.findTeams
import app.genshinteams.engine.update.Found
import app.genshinteams.engine.update.isNewer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID

data class HoyolabState(
    /** The game account that is synced. Null when logged out. */
    val account: GameAccount? = null,
    /** Several game accounts were found, and the player has to pick one. */
    val choices: List<GameAccount> = emptyList(),
    val lastSync: Long? = null,
    val syncing: Boolean = false,
    /** HoYoLAB won't answer until the player passes its security check. */
    val needsCheck: Boolean = false,
    /** Logged in, but the game accounts couldn't be read yet. */
    val unfinished: Boolean = false,
)

data class DataState(
    val checking: Boolean = false,
    /** A released version of the app that is newer than this one. */
    val newApp: String? = null,
    /** New game data only works in a newer app. */
    val tooOld: Boolean = false,
)

/** Looks for game data newer than what is in use. Blocks, and throws IOException when it can't. */
fun interface DataCheck { fun check(current: Pack): Found }

data class AppState(
    val loading: Boolean = true,
    val account: Account = Account(),
    val filters: Filters = Filters(),
    /** Null until the first search is done. The same goes for the next two. */
    val search: TeamSearch? = null,
    val abyss: AbyssPlan? = null,
    val upgrades: List<Upgrade>? = null,
    /** Results on screen are being replaced. */
    val working: Boolean = false,
    /** A file that was read, waiting for "Replace your current account?" */
    val pendingImport: Account? = null,
    /** A sync of a different game account, waiting for "Replace your current account?" */
    val pendingSync: Account? = null,
    val message: String? = null,
    val hoyolab: HoyolabState = HoyolabState(),
    val data: DataState = DataState(),
)

class AppViewModel(
    private val store: AccountStore, firstPack: Pack, private val worker: CoroutineDispatcher,
    private val hoyolab: HoyolabClient, private val sessions: SessionStore, private val network: CoroutineDispatcher,
    private val updates: DataCheck,
    /** Makes the login page forget who logged in. */
    private val forgetLogin: () -> Unit = {},
) : ViewModel() {
    /** Replaced while the app runs when newer game data arrives. Screens that read it are redrawn. */
    var pack: Pack by mutableStateOf(firstPack)
        private set

    private val mutable = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = mutable.asStateFlow()

    /** Outlives the screen, and saves one at a time so the newest wins. */
    private val saving = CoroutineScope(SupervisorJob() + worker.limitedParallelism(1))
    private var suggesting: Job? = null
    private var pendingUnknown = 0
    private var session: Session? = null
    /** Logged in, but the game account isn't chosen yet. */
    private var chosenCookie: String? = null
    private var syncing: Job? = null

    private val loading: Job

    init {
        loading = viewModelScope.launch {
            val (account, filters) = withContext(worker) { store.load() to store.loadFilters() }
            session = withContext(worker) { sessions.load() }
            showSession()
            val message = store.damagedCopy?.let { "Your saved account was damaged, so it couldn't be opened. Import it again to continue." }
            mutable.update { it.copy(loading = false, account = account, filters = filters, message = message) }
            suggest()
        }
        // On its own, so a slow connection doesn't hold up syncing or importing.
        viewModelScope.launch {
            loading.join()
            lookForData(byHand = false)
        }
    }

    fun checkForData() {
        if (!state.value.data.checking) viewModelScope.launch { lookForData(byHand = true) }
    }

    /** Problems are only mentioned when the player asked, because the data in use still works. */
    private suspend fun lookForData(byHand: Boolean) {
        if (state.value.data.checking) return
        mutable.update { it.copy(data = it.data.copy(checking = true)) }
        try {
            val now = pack
            val found = withContext(network) { updates.check(now) }
            mutable.update { it.copy(data = DataState(newApp = found.appVersion?.takeIf { v -> isNewer(v, BuildConfig.VERSION_NAME) }, tooOld = found.appTooOld)) }
            when {
                found.appTooOld -> say("New game data needs a newer version of this app. Update the app from Settings.")
                found.pack != null -> use(found.pack!!, byHand)
                byHand -> say("You have the newest game data.")
            }
        } catch (e: IOException) {
            if (byHand) say("Couldn't get new game data. Check your connection, or try again later.")
        }
        mutable.update { it.copy(data = it.data.copy(checking = false)) }
    }

    private fun use(newer: Pack, byHand: Boolean) {
        val added = (newer.characters.keys - pack.characters.keys).map { newer.characters.getValue(it).name }
        // Suggestions with someone the new data lacks can't be shown. Others stay until the new ones are ready.
        if (pack.characters.keys.any { pack.hasTeamData(it) && !newer.hasTeamData(it) }) mutable.update { it.copy(search = null, abyss = null, upgrades = null) }
        pack = newer
        suggest()
        // On opening, a message such as "your saved account was damaged" matters more.
        if (byHand || state.value.message == null) say(when (added.size) {
            0 -> "Game data updated."
            in 1..3 -> "New game data: ${added.joinToString(" and ")} added."
            else -> "New game data: ${added.size} characters added."
        })
    }

    fun importFile(json: String) {
        viewModelScope.launch {
            when (val result = withContext(worker) { importGood(json, pack) }.also { loading.join() }) {
                is ImportResult.Failed -> say(result.message)
                is ImportResult.Ok -> {
                    pendingUnknown = result.unknownKeys.size
                    mutable.update { it.copy(pendingImport = result.account) }
                    val now = state.value.account
                    if (now.characters.isEmpty() && now.weapons.isEmpty() && now.artifacts.isEmpty()) confirmImport()
                }
            }
        }
    }

    fun confirmImport() {
        val account = state.value.pendingImport ?: return
        mutable.update { it.copy(pendingImport = null) }
        replace(account)
        val count = "Imported ${account.characters.size} characters, ${account.weapons.size} weapons and ${account.artifacts.size} artifacts."
        say(count + tooNew(pendingUnknown))
    }

    private fun replace(account: Account) {
        val owned = account.characters.map { it.key }.toSet()
        val filters = state.value.filters
        if (!owned.containsAll(filters.locked)) keepFilters(filters.copy(locked = filters.locked intersect owned))
        keep(account)
    }

    private fun tooNew(items: Int) = when (items) {
        0 -> ""
        1 -> " 1 item is too new for this app's data and won't be used in teams yet."
        else -> " $items items are too new for this app's data and won't be used in teams yet."
    }

    /** [cookie] comes from [app.genshinteams.engine.hoyolab.loginCookie]. */
    fun loggedIn(cookie: String) = talk {
        chosenCookie = cookie
        findAccounts(cookie)
    }

    private suspend fun findAccounts(cookie: String) {
        val accounts = withContext(network) { hoyolab.gameAccounts(cookie) }
        when (accounts.size) {
            0 -> {
                endSession()
                say("This HoYoLAB account has no Genshin account on the America, Europe, Asia or TW, HK, MO servers.")
            }
            1 -> startSession(cookie, accounts.single())
            else -> showHoyolab { HoyolabState(choices = accounts) }
        }
    }

    fun chooseGameAccount(account: GameAccount) {
        val cookie = chosenCookie ?: return
        talk { startSession(cookie, account) }
    }

    fun sync() = talk {
        val from = session
        if (from != null) fetch(from) else chosenCookie?.let { findAccounts(it) }
    }

    fun confirmSync() {
        val account = state.value.pendingSync ?: return
        mutable.update { it.copy(pendingSync = null) }
        replace(account)
        session?.let(::synced)
        say("Synced ${account.characters.size} characters.")
    }

    fun cancelSync() = mutable.update { it.copy(pendingSync = null) }

    /** The account stays. Only the login is erased. */
    fun logOut() {
        syncing?.cancel()
        endSession()
    }

    fun checkDismissed() = showHoyolab { it.copy(needsCheck = false) }

    private suspend fun startSession(cookie: String, account: GameAccount) {
        chosenCookie = null
        remember(Session(cookie, account))
        showHoyolab { it.copy(syncing = true) }
        fetch(session!!)
    }

    private suspend fun fetch(from: Session) {
        val synced = withContext(network) { hoyolab.characters(from.cookie, from.account.uid, from.account.server, pack) }
        val known = state.value.account
        if (known.syncedUid != null && known.syncedUid != from.account.uid && known.characters.isNotEmpty()) {
            mutable.update { it.copy(pendingSync = mergeSync(Account(), synced, from.account.uid)) }
            return
        }
        keep(mergeSync(known, synced, from.account.uid))
        synced(from)
        val count = if (synced.characters.size == 1) "Synced 1 character." else "Synced ${synced.characters.size} characters."
        say(count + tooNew(synced.unknownKeys.size))
    }

    private fun synced(from: Session) = remember(Session(from.cookie, from.account, System.currentTimeMillis()))

    /** One conversation with HoYoLAB at a time. A newer one replaces it. */
    private fun talk(conversation: suspend () -> Unit) {
        syncing?.cancel()
        showHoyolab { it.copy(syncing = true, needsCheck = false, unfinished = false) }
        mutable.update { it.copy(pendingSync = null) }
        syncing = viewModelScope.launch {
            loading.join()
            try {
                conversation()
            } catch (e: HoyolabException) {
                // A request can't be interrupted, so one that was replaced may still fail here.
                currentCoroutineContext().ensureActive()
                when (e.problem) {
                    Problem.LoggedOut -> endSession()
                    Problem.SecurityCheck -> showHoyolab { it.copy(needsCheck = true) }
                    else -> {}
                }
                if (!state.value.hoyolab.needsCheck) say(e.message!!)
            }
            showHoyolab { it.copy(syncing = false, unfinished = session == null && chosenCookie != null && it.choices.isEmpty()) }
        }
    }

    private fun remember(next: Session) {
        session = next
        showSession()
        saving.launch {
            try { sessions.save(next) } catch (e: IOException) { say("Your HoYoLAB login couldn't be saved, so you'll have to log in again next time.") }
        }
    }

    private fun endSession() {
        session = null
        chosenCookie = null
        mutable.update { it.copy(hoyolab = HoyolabState(), pendingSync = null) }
        forgetLogin()
        saving.launch {
            try { sessions.clear() } catch (e: IOException) { say("Your HoYoLAB login couldn't be erased. Clear this app's storage in Android's settings.") }
        }
    }

    private fun showSession() = showHoyolab { it.copy(account = session?.account, choices = emptyList(), lastSync = session?.lastSync) }
    private fun showHoyolab(change: (HoyolabState) -> HoyolabState) = mutable.update { it.copy(hoyolab = change(it.hoyolab)) }

    /** For opening HoYoLAB's security check already logged in. */
    fun loginForCheck(): String? = session?.cookie ?: chosenCookie

    fun cancelImport() = mutable.update { it.copy(pendingImport = null) }

    fun exportFile(): String = exportGood(state.value.account)

    fun setFilters(f: Filters) {
        keepFilters(f)
        suggest()
    }

    fun upsertCharacter(c: OwnedCharacter) = edit { account ->
        val known = account.characters.any { it.key == c.key }
        account.copy(characters = if (known) account.characters.map { if (it.key == c.key) c else it } else account.characters + c)
    }

    fun removeCharacter(key: String) {
        val filters = state.value.filters
        if (key in filters.locked) keepFilters(filters.copy(locked = filters.locked - key))
        edit { account ->
            account.copy(
                characters = account.characters.filter { it.key != key },
                weapons = account.weapons.map { if (it.location == key) it.copy(location = null) else it },
                artifacts = account.artifacts.map { if (it.location == key) it.copy(location = null) else it },
            )
        }
    }

    fun addWeapon(key: String, level: Int, refinement: Int) =
        edit { it.copy(weapons = it.weapons + OwnedWeapon(UUID.randomUUID().toString(), key, level, ascensionFor(level), refinement, byHand = true)) }

    fun removeWeapon(id: String) = edit { it.copy(weapons = it.weapons.filter { w -> w.id != id }) }

    fun say(message: String) = mutable.update { it.copy(message = message) }
    fun messageShown() = mutable.update { it.copy(message = null) }

    suspend fun gearFor(team: Team, account: Account): GearPlan {
        val pack = pack
        return withContext(worker) { planGear(team, account, pack) }
    }

    private fun edit(change: (Account) -> Account) {
        if (!state.value.loading) keep(change(state.value.account))
    }

    private fun keep(account: Account) {
        mutable.update { it.copy(account = account) }
        save { store.save(account) }
        suggest()
    }

    private fun keepFilters(filters: Filters) {
        mutable.update { it.copy(filters = filters) }
        save { store.saveFilters(filters) }
    }

    private fun save(write: () -> Unit) {
        saving.launch {
            try {
                write()
            } catch (e: IOException) {
                say("Your changes couldn't be saved. Check that your phone has free space.")
            } catch (e: IllegalStateException) {
                say("Your changes couldn't be saved. Restart the app and try again.")
            }
        }
    }

    /** Teams come first; Abyss and upgrades take longer and follow. A newer edit cancels an older search. */
    private fun suggest() {
        suggesting?.cancel()
        val pack = pack
        val account = state.value.account
        val filters = state.value.filters
        mutable.update { it.copy(working = true) }
        suggesting = viewModelScope.launch {
            val search = withContext(worker) { findTeams(account, pack, filters) }
            mutable.update { it.copy(search = search) }
            val abyss = withContext(worker) { planAbyss(account, pack, filters) }
            mutable.update { it.copy(abyss = abyss) }
            val upgrades = withContext(worker) { suggestUpgrades(account, pack) }
            mutable.update { it.copy(upgrades = upgrades, working = false) }
        }
    }
}

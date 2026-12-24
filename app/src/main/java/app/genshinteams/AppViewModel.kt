package app.genshinteams

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.genshinteams.engine.gear.GearPlan
import app.genshinteams.engine.gear.planGear
import app.genshinteams.engine.good.ImportResult
import app.genshinteams.engine.good.exportGood
import app.genshinteams.engine.good.importGood
import app.genshinteams.engine.model.Account
import app.genshinteams.engine.model.OwnedCharacter
import app.genshinteams.engine.model.OwnedWeapon
import app.genshinteams.engine.pack.Pack
import app.genshinteams.engine.plan.AbyssPlan
import app.genshinteams.engine.plan.Upgrade
import app.genshinteams.engine.plan.planAbyss
import app.genshinteams.engine.plan.suggestUpgrades
import app.genshinteams.engine.score.Filters
import app.genshinteams.engine.score.Team
import app.genshinteams.engine.score.TeamSearch
import app.genshinteams.engine.score.findTeams
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID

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
    val message: String? = null,
)

class AppViewModel(
    private val store: AccountStore, val pack: Pack, private val worker: CoroutineDispatcher,
) : ViewModel() {
    private val mutable = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = mutable.asStateFlow()

    /** Outlives the screen, and saves one at a time so the newest wins. */
    private val saving = CoroutineScope(SupervisorJob() + worker.limitedParallelism(1))
    private var suggesting: Job? = null
    private var pendingUnknown = 0

    private val loading: Job

    init {
        loading = viewModelScope.launch {
            val (account, filters) = withContext(worker) { store.load() to store.loadFilters() }
            val message = store.damagedCopy?.let { "Your saved account was damaged, so it couldn't be opened. Import it again to continue." }
            mutable.update { it.copy(loading = false, account = account, filters = filters, message = message) }
            suggest()
        }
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
        val owned = account.characters.map { it.key }.toSet()
        val filters = state.value.filters
        if (!owned.containsAll(filters.locked)) keepFilters(filters.copy(locked = filters.locked intersect owned))
        keep(account)
        val count = "Imported ${account.characters.size} characters, ${account.weapons.size} weapons and ${account.artifacts.size} artifacts."
        val items = if (pendingUnknown == 1) "1 item is" else "$pendingUnknown items are"
        say(if (pendingUnknown == 0) count else "$count $items too new for this app's data and won't be used in teams yet.")
    }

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
        edit { it.copy(weapons = it.weapons + OwnedWeapon(UUID.randomUUID().toString(), key, level, ascensionFor(level), refinement)) }

    fun removeWeapon(id: String) = edit { it.copy(weapons = it.weapons.filter { w -> w.id != id }) }

    fun say(message: String) = mutable.update { it.copy(message = message) }
    fun messageShown() = mutable.update { it.copy(message = null) }

    suspend fun gearFor(team: Team, account: Account): GearPlan = withContext(worker) { planGear(team, account, pack) }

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

/** The lowest ascension that allows [level]. */
fun ascensionFor(level: Int): Int = listOf(20, 40, 50, 60, 70, 80).count { level > it }

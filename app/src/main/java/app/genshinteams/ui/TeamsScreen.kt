package app.genshinteams.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.genshinteams.AppState
import app.genshinteams.AppViewModel
import app.genshinteams.engine.pack.Pack
import app.genshinteams.engine.pack.hasTeamData
import app.genshinteams.engine.score.Filters
import app.genshinteams.engine.score.Team
import app.genshinteams.engine.score.TeamMember
import kotlin.math.roundToInt

/** Teamwork and the two constellations that matter most. */
const val SHORT_REASONS = 3

fun teamId(team: Team): String = team.members.joinToString(",") { it.key }

/** From the current patches, so a new player sees what a suggestion looks like. */
private val EXAMPLE = listOf("Varka", "Durin", "Nicole", "Prune")

/** Shown on every tab until there is an account to work with. */
@Composable
fun StartHere(app: AppViewModel, state: AppState, actions: Actions) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp, 8.dp, 20.dp, 24.dp),
) {
    PartyStrip(EXAMPLE.mapNotNull { key -> app.pack.characters[key]?.let { TeamMember(key, if (it.rarity == 4) 6 else 0, 0, 0.0) } }, app.pack)
    Quiet("An example: Varka with Hexerei teammates", Modifier.padding(top = 8.dp, bottom = 24.dp))
    Text("See the best teams you can build", style = MaterialTheme.typography.headlineSmall)
    Spacer(Modifier.height(8.dp))
    Quiet("Log in to HoYoLAB to load your characters, constellations and the gear they wear. Your account stays on this phone.")
    Spacer(Modifier.height(24.dp))
    SyncButton(app, state.hoyolab, actions, Modifier.fillMaxWidth().heightIn(min = 52.dp))
    syncStatus(state.hoyolab)?.let { Quiet(it, Modifier.padding(top = 4.dp)) }
    Spacer(Modifier.height(8.dp))
    OutlinedButton(actions.importFile, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Import a scan file") }
    Spacer(Modifier.height(8.dp))
    TextButton({ actions.open("pick-character") }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Add characters by hand") }
    Spacer(Modifier.height(16.dp))
    Quiet("Scan files also have your spare weapons and artifacts. They are the GOOD format that Genshin scanners export.")
}

@Composable
fun TeamsScreen(app: AppViewModel, state: AppState, actions: Actions) {
    if (state.account.characters.isEmpty()) return StartHere(app, state, actions)
    val search = state.search ?: return
    LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(28.dp)) {
        item { FilterBar(app, state, actions) }
        search.message?.let { message ->
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(message, style = MaterialTheme.typography.titleMedium)
                    OutlinedButton({ actions.open("pick-character") }) { Text("Add a character") }
                }
            }
        }
        items(search.teams, key = ::teamId) { team ->
            TeamItem(team, app.pack, Modifier.clickable { actions.open("team:${teamId(team)}") }.testTag("team"))
        }
        if (search.noTeamData.isNotEmpty()) item {
            Quiet("No team data yet for " + search.noTeamData.joinToString { app.pack.characterName(it) } + ".")
        }
    }
}

@Composable
private fun FilterBar(app: AppViewModel, state: AppState, actions: Actions) {
    val filters = state.filters
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        AssistChip({ actions.open("filters") }, { Text("Choose characters") })
        filters.locked.forEach { key ->
            InputChip(true, { app.setFilters(filters.copy(locked = filters.locked - key)) }, { Text("With ${app.pack.characterName(key)}") }, trailingIcon = { Text("✕") })
        }
        filters.excluded.forEach { key ->
            InputChip(false, { app.setFilters(filters.copy(excluded = filters.excluded - key)) }, { Text("Without ${app.pack.characterName(key)}") }, trailingIcon = { Text("✕") })
        }
    }
}

@Composable
fun TeamItem(team: Team, pack: Pack, modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth()) {
    PartyStrip(team.members, pack)
    Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(14.dp)) {
        Text("${team.score.roundToInt()}", style = MaterialTheme.typography.displaySmall)
        Column(Modifier.weight(1f)) {
            team.reasons.take(SHORT_REASONS).forEachIndexed { i, reason ->
                Text(
                    reason,
                    style = if (i == 0) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                    color = if (i == 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            team.warnings.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
fun FiltersScreen(app: AppViewModel, state: AppState) {
    val filters = state.filters
    val people = state.account.characters.filter { app.pack.hasTeamData(it.key) }.sortedBy { app.pack.characterName(it.key) }
    LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp)) {
        item { Quiet("Use up to four characters in every team, or skip some. Abyss follows the same choices.", Modifier.padding(bottom = 12.dp)) }
        items(people, key = { it.key }) { c ->
            FlowRow(
                Modifier.fillMaxWidth().padding(vertical = 3.dp).testTag("filter:${c.key}"), Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Portrait(c.key, app.pack, Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)))
                Text(app.pack.characterName(c.key), Modifier.weight(1f).widthIn(min = 80.dp), style = MaterialTheme.typography.titleSmall)
                val locked = c.key in filters.locked
                val excluded = c.key in filters.excluded
                FilterChip(locked, { app.setFilters(if (locked) filters.copy(locked = filters.locked - c.key) else Filters(filters.locked + c.key, filters.excluded - c.key)) }, { Text("Use") }, enabled = locked || filters.locked.size < 4)
                FilterChip(excluded, { app.setFilters(if (excluded) filters.copy(excluded = filters.excluded - c.key) else Filters(filters.locked - c.key, filters.excluded + c.key)) }, { Text("Skip") })
            }
        }
    }
}

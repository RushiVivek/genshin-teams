package app.genshinteams.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import app.genshinteams.engine.model.Slot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.genshinteams.AppState
import app.genshinteams.AppViewModel
import app.genshinteams.engine.pack.Pack
import app.genshinteams.engine.plan.Upgrade
import app.genshinteams.engine.score.Team
import kotlin.math.roundToInt

@Composable
fun AbyssScreen(app: AppViewModel, state: AppState, actions: Actions) {
    val pack = app.pack
    if (state.account.characters.isEmpty()) return StartHere(app, state, actions)
    val plan = state.abyss
    LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(28.dp)) {
        if (plan == null) item {
            Quiet(if (state.working) "Finding two teams…" else "Abyss needs two teams with nobody shared, and your characters don't make two that fit. Add more characters, or loosen your choices on the Teams tab.")
        } else {
            item { Quiet("Two teams that share no characters, weapons or artifacts. Tap one for its gear.") }
            item { Half("First team", plan.first, pack) { actions.open("abyss:1") } }
            item { Half("Second team", plan.second, pack) { actions.open("abyss:2") } }
        }
    }
}

@Composable
private fun Half(title: String, team: Team, pack: Pack, open: () -> Unit) = Column(Modifier.clickable(onClick = open)) {
    Text(title, Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleMedium)
    TeamItem(team, pack)
}

@Composable
fun UpgradesScreen(app: AppViewModel, state: AppState, actions: Actions) {
    val pack = app.pack
    if (state.account.characters.isEmpty()) return StartHere(app, state, actions)
    val upgrades = state.upgrades ?: return Quiet("Working out what to do next…", Modifier.padding(16.dp))
    val builds = upgrades.filterIsInstance<Upgrade.Build>().filter { it.gain.roundToInt() >= 1 }
    val farms = upgrades.filterIsInstance<Upgrade.Farm>()
    val away = upgrades.filterIsInstance<Upgrade.OneAway>()
    LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (builds.isEmpty() && farms.isEmpty() && away.isEmpty()) item { Quiet("Nothing stands out right now. Add more characters to get suggestions.") }
        if (builds.isNotEmpty()) item { ScreenTitle("Build next") }
        items(builds.groupBy { teamId(it.team) }.values.toList()) { same ->
            Column(Modifier.padding(bottom = 10.dp).testTag("upgrade:${teamId(same.first().team)}")) {
                PartyStrip(same.first().team.members, pack, Modifier.padding(bottom = 8.dp))
                same.forEach { LabelledLine("Up ${it.gain.roundToInt()}", "Finish building ${pack.characterName(it.key)}") }
            }
        }
        if (farms.isNotEmpty()) item { ScreenTitle("Farm next", Modifier.padding(top = 12.dp)) }
        items(farms) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                val slot = pack.sets[it.set]?.slots?.minOrNull() ?: Slot.flower
                ArtifactPicture(it.set, slot, Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)))
                Column(Modifier.weight(1f)) {
                    Text(pack.setName(it.set), style = MaterialTheme.typography.titleMedium)
                    Quiet("For " + it.forCharacters.joinToString { key -> pack.characterName(key) })
                }
            }
        }
        if (away.isNotEmpty()) item { ScreenTitle("One character away", Modifier.padding(top = 12.dp)) }
        items(away) {
            Column(Modifier.padding(bottom = 10.dp)) {
                Text(pack.characterName(it.missingKey), style = MaterialTheme.typography.titleMedium)
                Quiet("Getting this character opens a team that would score ${it.team.score.roundToInt()}.", Modifier.padding(bottom = 6.dp))
                PartyStrip(it.team.members, pack, missing = it.missingKey)
            }
        }
    }
}

package app.genshinteams.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.genshinteams.AppState
import app.genshinteams.AppViewModel
import app.genshinteams.engine.gear.GearPlan
import app.genshinteams.engine.gear.MemberGear
import app.genshinteams.engine.model.Slot
import app.genshinteams.engine.pack.Pack
import app.genshinteams.engine.score.Team
import kotlin.math.roundToInt

/** [planned] is given for Abyss, where the gear depends on the other half. */
@Composable
fun TeamScreen(app: AppViewModel, state: AppState, team: Team?, planned: GearPlan?) {
    if (team == null) {
        if (!state.working) Quiet("This team is no longer in your results. Go back to see the new ones.", Modifier.padding(16.dp))
        return
    }
    val gear by produceState(planned, team, planned, state.account) { value = planned ?: app.gearFor(team, state.account) }
    var all by rememberSaveable { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        item { PartyStrip(team.members, app.pack) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("${team.score.roundToInt()}", style = MaterialTheme.typography.displaySmall)
                Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                    team.reasons.take(if (all) Int.MAX_VALUE else SHORT_REASONS).forEachIndexed { i, reason ->
                        Text(reason, style = if (i == 0) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium)
                    }
                    team.warnings.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
                    if (!all && team.reasons.size > SHORT_REASONS) TextButton({ all = true }, contentPadding = PaddingValues()) { Text("Show all reasons") }
                    if (all)
                    Quiet("The score out of 100 weighs teamwork, constellations and how built everyone is. It isn't a damage number.")
                }
            }
        }
        gear?.let { plan ->
            items(plan.notes) { Quiet("$it.") }
            items(plan.members, key = { it.key }) { MemberGearCard(it, app.pack, state) }
        }
    }
}

@Composable
private fun MemberGearCard(gear: MemberGear, pack: Pack, state: AppState) {
    val info = pack.characters.getValue(gear.key)
    val build = pack.builds[gear.key]?.find { it.name == gear.buildName }
    fun from(id: String) = gear.takenFrom[id]?.let { "Take from ${pack.characterName(it)}" }
    Column(Modifier.fillMaxWidth().testTag("gear").clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().background(elementColor(info.element)).padding(12.dp, 8.dp)) {
            Text(info.name, color = Color.White, style = MaterialTheme.typography.titleMedium)
            // "(R)" only marks the author's recommended build.
            build?.label?.removePrefix("(R)")?.trim()?.takeIf { it.isNotEmpty() }?.let { Text(it, color = Color.White, style = MaterialTheme.typography.bodySmall) }
        }
        Column(Modifier.padding(12.dp, 8.dp)) {
            val weapon = gear.weapon
            if (weapon == null) LabelledLine("Weapon", "No free ${info.weaponType}")
            else LabelledLine("Weapon", "${pack.weaponName(weapon.key)} R${weapon.refinement}, level ${weapon.level}", from(weapon.id))
            if (state.account.artifacts.isNotEmpty()) {
                if (gear.artifacts.activeSets.isNotEmpty()) LabelledLine("Set bonus", gear.artifacts.activeSets.joinToString("\n"))
                Slot.entries.forEach { slot ->
                    val piece = gear.artifacts.pieces[slot]
                    if (piece == null) LabelledLine(slotName(slot), "None free")
                    else LabelledLine(slotName(slot), "${pack.setName(piece.setKey)} +${piece.level}, ${statName(piece.mainStat)}", from(piece.id))
                }
                gear.artifacts.notes.filterNot { it.startsWith("No ") }.forEach { LabelledLine("Note", it) }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            gear.wantedSet?.let { LabelledLine("Farm", "4-piece ${pack.setName(it)}") }
            listOf(Slot.sands, Slot.goblet, Slot.circlet).forEach { slot ->
                gear.targetStats[slot]?.takeIf { it.isNotEmpty() }?.let { LabelledLine("Aim for", "${slotName(slot)}: " + it.joinToString(" or ", transform = ::statName)) }
            }
            build?.energyTarget?.takeIf { it > 100 }?.let {
                LabelledLine("Energy", "Aim for $it% Energy Recharge" + if (state.account.artifacts.isEmpty()) "" else ". This gear gives ${gear.artifacts.energy.roundToInt()}%")
            }
        }
    }
}

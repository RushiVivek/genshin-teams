package app.genshinteams.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.genshinteams.engine.model.Slot
import app.genshinteams.engine.pack.Pack
import app.genshinteams.engine.score.TeamMember

/** Text this large no longer fits four names side by side. */
private const val STACK_AT = 1.4f

/** The party as the game shows it: four portraits side by side, each on its element's colour. */
@Composable
fun PartyStrip(members: List<TeamMember>, pack: Pack, modifier: Modifier = Modifier, missing: String? = null) {
    val perRow = if (LocalDensity.current.fontScale >= STACK_AT) 2 else 4
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)), Arrangement.spacedBy(2.dp)) {
        members.chunked(perRow).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(2.dp)) {
                row.forEach { member ->
                    val info = pack.characters[member.key]
                    val name = pack.characterName(member.key)
                    val note = if (member.key == missing) "Not owned" else "C${member.constellation}"
                    Column(
                        Modifier.weight(1f).fillMaxHeight().background(elementColor(info?.element.orEmpty()))
                            .clearAndSetSemantics { contentDescription = listOfNotNull(name, info?.element, note).joinToString() },
                    ) {
                        Box(Modifier.fillMaxWidth().aspectRatio(if (perRow == 2) 1.6f else 1f)) {
                            Portrait(member.key, pack, Modifier.fillMaxSize())
                            Pill(note, Modifier.align(Alignment.TopEnd).padding(5.dp))
                        }
                        Text(
                            name, Modifier.fillMaxWidth().weight(1f).background(Color.Black.copy(alpha = 0.22f)).padding(4.dp, 6.dp)
                                .wrapContentHeight(), color = Color.White, textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelMedium.copy(lineBreak = LineBreak.Heading, hyphens = Hyphens.Auto),
                        )
                    }
                }
            }
        }
    }
}

/** A short note on top of a picture. */
@Composable
fun Pill(text: String, modifier: Modifier = Modifier) = Text(
    text, modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xCC14202E)).padding(5.dp, 1.dp),
    color = Color.White, style = MaterialTheme.typography.labelSmall,
)

/** Name card art behind a portrait and name. The element's colour fades into the art so the text stays readable. */
@Composable
fun CharacterBanner(key: String, pack: Pack, detail: String?) {
    val color = elementColor(pack.characters[key]?.element.orEmpty())
    Box(Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(color)) {
        NameCard(key, Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(0f to color, 0.55f to color.copy(alpha = 0.9f), 1f to color.copy(alpha = 0.15f))))
        Row(Modifier.heightIn(min = 84.dp), verticalAlignment = Alignment.CenterVertically) {
            Portrait(key, pack, Modifier.size(84.dp))
            Column(Modifier.padding(10.dp).fillMaxWidth(0.8f)) {
                Text(pack.characterName(key), color = Color.White, style = MaterialTheme.typography.titleLarge)
                if (detail != null) Text(detail, color = Color.White, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)

@Composable
fun Quiet(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** A label on the left, its value on the right. Wraps under the label when text is large. */
@Composable
fun LabelledLine(label: String, value: String, note: String? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), Arrangement.spacedBy(12.dp), Alignment.Top) {
        Text(label, Modifier.width(76.dp * LocalDensity.current.fontScale.coerceAtMost(1.4f)),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(value, style = MaterialTheme.typography.bodyMedium)
            if (note != null) Text(note, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

fun statName(key: String): String = when (key) {
    "hp" -> "Flat HP"; "hp_" -> "HP"; "atk" -> "Flat ATK"; "atk_" -> "ATK"; "def" -> "Flat DEF"; "def_" -> "DEF"
    "eleMas" -> "Elemental Mastery"; "enerRech_" -> "Energy Recharge"; "heal_" -> "Healing"
    "critRate_" -> "Crit rate"; "critDMG_" -> "Crit damage"
    else -> key.removeSuffix("_dmg_").replaceFirstChar(Char::uppercase) + " damage"
}

/** Fits under a small picture. */
fun shortStat(key: String): String = when (key) {
    "eleMas" -> "EM"; "enerRech_" -> "Energy"; "critDMG_" -> "Crit dmg"; "hp" -> "HP"; "atk" -> "ATK"; "def" -> "DEF"
    else -> statName(key).removeSuffix(" damage")
}

fun slotName(slot: Slot): String = slot.name.replaceFirstChar(Char::uppercase)
fun Pack.characterName(key: String): String = characters[key]?.name ?: key
fun Pack.weaponName(key: String): String = weapons[key]?.name ?: key
fun Pack.setName(key: String): String = sets[key]?.name ?: key

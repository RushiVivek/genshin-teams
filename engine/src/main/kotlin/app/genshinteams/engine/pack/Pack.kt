package app.genshinteams.engine.pack

import app.genshinteams.engine.model.Slot
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The pack format this version of the app understands. */
const val PACK_SCHEMA = 1

@Serializable
data class StatValue(val key: String, val value: Double)

@Serializable
data class TeamInfo(
    val survival: Int, val onField: Boolean, val offField: Boolean,
    val roles: Set<String>, val tags: Set<String>, val summary: String,
)

@Serializable
data class CharacterInfo(
    val name: String, val element: String, val weaponType: String, val rarity: Int,
    val ascensionStat: StatValue? = null,
    val constellations: List<String> = emptyList(),
    val team: TeamInfo? = null,
)

@Serializable
data class WeaponInfo(val name: String, val weaponType: String, val rarity: Int, val secondary: StatValue? = null)

@Serializable
data class SetInfo(val name: String, val slots: Set<Slot>, val twoPiece: String? = null)

@Serializable
data class Build(
    val name: String, val label: String,
    val weapons: List<String>, val sets: List<String>, val altSets: List<String>, val comboEffects: Set<String>,
    val mainStats: Map<Slot, List<String>>, val substats: Map<String, Double>,
    val energyTarget: Int, val recommendedConstellation: Int,
)

/** [pairs] raises the pair score with those characters once the constellation is met. */
@Serializable
data class ConstellationEffect(val min: Int, val change: Int, val reason: String, val pairs: Map<String, Int> = emptyMap())

/** Counts cover all four members, including the character the rule belongs to. */
@Serializable
data class Need(
    val elements: Set<String> = emptySet(), val tag: String? = null,
    val count: Int, val sameElement: Boolean = false,
)

@Serializable
data class TeamRule(
    val character: String, val needs: List<Need> = emptyList(),
    val onlyElements: Set<String>? = null, val noDendroWithPyroExcept: Set<String>? = null,
)

@Serializable
data class Pack(
    val schema: Int, val version: String,
    /** When it was made, in Unix seconds. 0 for packs from before updates existed. */
    val built: Long = 0,
    val characters: Map<String, CharacterInfo>,
    val weapons: Map<String, WeaponInfo>,
    val sets: Map<String, SetInfo>,
    val builds: Map<String, List<Build>>,
    val pairScores: Map<String, Map<String, Int>>,
    val rules: List<TeamRule>,
    val constellationEffects: Map<String, List<ConstellationEffect>>,
    /** Teams a person wrote down as good. They count even when the pair scores or rules would hide them. */
    val guideTeams: List<List<String>> = emptyList(),
)

fun Pack.pairScore(a: String, b: String): Int = pairScores[a]?.get(b) ?: pairScores[b]?.get(a) ?: 0

fun Pack.hasTeamData(key: String): Boolean = characters[key]?.team != null && !builds[key].isNullOrEmpty()

sealed interface PackResult {
    data class Ok(val pack: Pack) : PackResult
    data class Bad(val problems: List<String>) : PackResult
}

private val json = Json { ignoreUnknownKeys = true }

fun loadPack(text: String): PackResult {
    val pack = try {
        val tree = json.parseToJsonElement(text).jsonObject
        // Checked before decoding: a newer format may not decode at all.
        val schema = tree["schema"]?.jsonPrimitive?.int
        if (schema != PACK_SCHEMA) return PackResult.Bad(listOf("Unsupported schema $schema"))
        json.decodeFromJsonElement(Pack.serializer(), tree)
    } catch (e: IllegalArgumentException) { // includes SerializationException
        return PackResult.Bad(listOf("Unreadable pack: ${e.message}"))
    }
    val problems = check(pack)
    return if (problems.isEmpty()) PackResult.Ok(pack) else PackResult.Bad(problems)
}

private fun check(pack: Pack): List<String> = buildList {
    fun character(key: String, where: String) {
        if (key !in pack.characters) add("$where: unknown character $key")
    }
    for ((key, builds) in pack.builds) {
        character(key, "Builds")
        for (build in builds) {
            for (weapon in build.weapons) {
                val info = pack.weapons[weapon]
                if (info == null) add("$key: unknown weapon $weapon")
                else if (info.weaponType != pack.characters[key]?.weaponType) add("$key can't use $weapon")
            }
            for (set in build.sets + build.altSets) if (set !in pack.sets) add("$key: unknown set $set")
        }
    }
    for ((a, row) in pack.pairScores) {
        character(a, "Pair scores")
        for ((b, score) in row) {
            character(b, "Pair scores")
            if (score !in 0..10) add("Pair $a and $b: score $score is not 0 to 10")
        }
    }
    for (rule in pack.rules) character(rule.character, "Rules")
    for (team in pack.guideTeams) {
        if (team.toSet().size != 4) add("Guide team $team needs four different characters")
        team.forEach { character(it, "Guide teams") }
    }
    for ((key, effects) in pack.constellationEffects) {
        character(key, "Constellations")
        for (effect in effects) {
            if (effect.min !in 1..6) add("$key: no constellation ${effect.min}")
            for ((other, score) in effect.pairs) {
                character(other, "$key C${effect.min}")
                if (score !in 0..10) add("$key C${effect.min} with $other: score $score is not 0 to 10")
            }
        }
    }
}

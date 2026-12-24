package app.genshinteams.engine.score

import app.genshinteams.engine.gear.artifactValue
import app.genshinteams.engine.model.*
import app.genshinteams.engine.pack.*
import kotlin.math.roundToInt

data class MemberRating(val rating: Int, val reasons: List<String>)

/** What C1 to C6 are worth when nobody has written something better. */
private val defaultChange = listOf(5, 10, 3, 5, 3, 14)

/** A four-star needs its constellations to keep up: C6 lands a little above a new five-star. */
private const val FIVE_STAR_BASE = 70
private const val FOUR_STAR_BASE = 50
private const val FOUR_STAR_SHARE = 0.6
private const val BELOW_RECOMMENDED = 20
private const val WELL_BUILT = 40.0

/** How strong a character is for its constellation, whatever its level and gear. */
fun rateMember(c: OwnedCharacter, pack: Pack): MemberRating {
    val written = pack.constellationEffects[c.key].orEmpty().associateBy { it.min }
    val names = pack.characters[c.key]?.constellations.orEmpty()
    val met = (1..c.constellation.coerceAtMost(6))
    val change = met.sumOf { written[it]?.change ?: defaultChange[it - 1] }
    val fourStar = pack.characters[c.key]?.rarity == 4
    val strength = if (fourStar) FOUR_STAR_BASE + (FOUR_STAR_SHARE * change).roundToInt() else FIVE_STAR_BASE + change
    val needed = pack.builds[c.key]?.minOfOrNull { it.recommendedConstellation } ?: 0
    val penalty = if (c.constellation < needed) BELOW_RECOMMENDED else 0
    val reasons = met.mapNotNull { n -> (written[n]?.reason ?: names.getOrNull(n - 1))?.let { "C$n: $it" } }
    return MemberRating((strength - penalty).coerceIn(0, 100), reasons)
}

/** 0 to 100: how well a weapon suits this build. */
fun weaponScore(w: OwnedWeapon, b: Build, character: String, pack: Pack): Double {
    val info = pack.weapons[w.key] ?: return 0.0
    if (info.weaponType != pack.characters[character]?.weaponType) return 0.0
    val place = b.weapons.indexOf(w.key)
    val base = if (place >= 0) (100.0 - 5 * place).coerceAtLeast(50.0) else 8.0 * info.rarity
    return base * (0.7 + 0.3 * w.level.coerceAtMost(90) / 90)
}

/** 0 to 100: how finished the character is, with what it wears now. */
fun buildLevel(c: OwnedCharacter, account: Account, pack: Pack): Double {
    val builds = pack.builds[c.key].orEmpty()
    if (builds.isEmpty()) return 0.0
    val weapon = account.weapons.firstOrNull { it.location == c.key }
    val artifacts = account.artifacts.filter { it.location == c.key }
    val gear = builds.maxOf { b ->
        val worn = (artifacts.sumOf { artifactValue(it, b) } / WELL_BUILT).coerceAtMost(1.0)
        (weapon?.let { weaponScore(it, b, c.key, pack) } ?: 0.0) * 0.2 + worn * 20
    }
    val talents = ((c.auto + c.skill + c.burst) / 30.0).coerceAtMost(1.0)
    return 40 * (c.level / 90.0).coerceAtMost(1.0) + 20 * talents + gear
}

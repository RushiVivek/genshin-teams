package app.genshinteams.engine.gear

import app.genshinteams.engine.model.*
import app.genshinteams.engine.pack.*
import kotlin.math.roundToInt

/** [value] is in "useful rolls": 1 is one perfect roll of a stat the character wants. */
data class ArtifactBuild(
    val pieces: Map<Slot, OwnedArtifact>, val value: Double, val activeSets: List<String>,
    val energy: Double, val notes: List<String>,
)

/** Largest single roll on a 5-star artifact. */
private val maxRoll = mapOf(
    "critRate_" to 3.89, "critDMG_" to 7.77, "atk_" to 5.83, "hp_" to 5.83, "def_" to 7.29, "eleMas" to 23.31,
    "enerRech_" to 6.48, "hp" to 298.75, "atk" to 19.45, "def" to 23.15,
)
private const val MAIN_STAT = 8.0
private const val ENERGY_STEP = 6.48
private const val TWO_PIECE_ENERGY = 20.0
private const val ENERGY = "enerRech_"
private const val TWO_PAIRS = 5.0
private val SLOTS = Slot.entries.size

private fun OwnedArtifact.energy(): Double =
    (if (mainStat == ENERGY) 7.8 + 44.0 * level / 20 else 0.0) + substats.filter { it.key == ENERGY }.sumOf { it.value }

private fun weaponEnergy(weapon: OwnedWeapon?, pack: Pack): Double {
    val secondary = weapon?.let { pack.weapons[it.key]?.secondary } ?: return 0.0
    return if (secondary.key == ENERGY) secondary.value * (0.22 + 0.78 * weapon.level.coerceAtMost(90) / 90) else 0.0
}

/** Too small to beat a real gain. It only decides between equal items, so nobody swaps for nothing. */
internal fun convenience(location: String?, key: String): Double = when (location) { key -> 0.02; null -> 0.01; else -> 0.0 }

/** Worth of one artifact by itself, without set bonuses. */
fun artifactValue(a: OwnedArtifact, b: Build): Double {
    val substats = a.substats.sumOf { s -> (b.substats[s.key] ?: 0.0) * s.value / (maxRoll[s.key] ?: return@sumOf 0.0) }
    val main = if (a.mainStat in b.mainStats[a.slot].orEmpty()) MAIN_STAT * a.level / 20 else 0.0
    return substats + main
}

private class SetBonus(val value: Double, val names: List<String>, val energy: Double)

private fun setBonus(pieces: Collection<OwnedArtifact>, b: Build, pack: Pack): SetBonus {
    val counts = pieces.groupingBy { it.setKey }.eachCount()
    fun name(count: Int, key: String) = "$count-piece ${pack.sets[key]?.name ?: key}"
    val pairs = counts.filter { it.value >= 2 }.keys
    val energy = pairs.count { pack.sets[it]?.twoPiece == ENERGY } * TWO_PIECE_ENERGY
    val full = counts.entries.firstOrNull { it.value >= 4 }?.key
    val useful = pairs.count { pack.sets[it]?.twoPiece in b.comboEffects }
    val value = when {
        full in b.sets -> 10.0
        full in b.altSets -> 8.0
        useful == 2 -> TWO_PAIRS
        useful == 1 -> 2.0
        else -> 0.0
    }
    return SetBonus(value, if (full != null) listOf(name(4, full)) else pairs.map { name(2, it) }, energy)
}

/** Ways to give two slots to one set (1) and two to another (2), leaving one free (0). */
private val pairSplits: List<IntArray> = Slot.entries.indices.flatMap { a1 ->
    (a1 + 1 until SLOTS).flatMap { a2 ->
        val rest = Slot.entries.indices - setOf(a1, a2)
        rest.map { free -> IntArray(SLOTS) { if (it == a1 || it == a2) 1 else if (it == free) 0 else 2 } }
    }
}

/** The best piece of one set for each slot, with its numbers in arrays because pairs of sets are tried by the thousand. */
private class Row(val pieces: Map<Slot, OwnedArtifact>, worth: Map<String, Double>) {
    val has = BooleanArray(SLOTS) { Slot.entries[it] in pieces }
    val worth = DoubleArray(SLOTS) { i -> pieces[Slot.entries[i]]?.let { worth.getValue(it.id) } ?: 0.0 }
    val energy = DoubleArray(SLOTS) { i -> pieces[Slot.entries[i]]?.energy() ?: 0.0 }
}

/**
 * Finds the best five pieces for one character.
 *
 * Energy is the only thing tying the slots together, besides sets. So we try several worths for energy: with
 * a fixed worth, the best piece per slot is independent of the others, and each layout of sets is a simple lookup.
 * Every result is then judged by its real value.
 */
fun pickArtifacts(key: String, b: Build, weapon: OwnedWeapon?, available: List<OwnedArtifact>, pack: Pack): ArtifactBuild {
    if (available.isEmpty()) return ArtifactBuild(emptyMap(), 0.0, emptyList(), 100.0, listOf("No artifacts available"))

    val ascension = pack.characters[key]?.ascensionStat?.takeIf { it.key == ENERGY }?.value ?: 0.0
    val baseEnergy = 100 + ascension + weaponEnergy(weapon, pack)
    val worth = available.associateTo(HashMap(available.size * 2)) { it.id to artifactValue(it, b) + convenience(it.location, key) }

    fun judge(pieces: Map<Slot, OwnedArtifact>): Pair<Double, Double> {
        val bonus = setBonus(pieces.values, b, pack)
        val energy = baseEnergy + bonus.energy + pieces.values.sumOf { it.energy() }
        val shortage = (b.energyTarget - energy).coerceAtLeast(0.0) / ENERGY_STEP
        return pieces.values.sumOf { worth.getValue(it.id) } + bonus.value - shortage to energy
    }

    val fullSets = b.sets + b.altSets
    val pairSets = available.map { it.setKey }.distinct()
        .filter { pack.sets[it]?.twoPiece.let { effect -> effect != null && effect in b.comboEffects } }
    val pairEnergy = pairSets.map { if (pack.sets[it]?.twoPiece == ENERGY) TWO_PIECE_ENERGY else 0.0 }

    var best: Map<Slot, OwnedArtifact> = emptyMap()
    var bestValue = Double.NEGATIVE_INFINITY
    for (energyWorth in listOf(0.0, 0.25, 0.5, 0.75, 1.0)) {
        val score = available.associateTo(HashMap(available.size * 2)) { it.id to worth.getValue(it.id) + energyWorth * it.energy() / ENERGY_STEP }
        // Ties go to the lower id, so the same account always gives the same answer.
        val order = compareBy<OwnedArtifact> { score.getValue(it.id) }.thenByDescending { it.id }
        val any = available.groupBy { it.slot }.mapValues { (_, items) -> items.maxWith(order) }
        val bySet = available.filter { it.setKey in fullSets || it.setKey in pairSets }.groupBy { it.setKey }
            .mapValues { (_, items) -> items.groupBy { it.slot }.mapValues { (_, slot) -> slot.maxWith(order) } }

        fun consider(pieces: Map<Slot, OwnedArtifact>) {
            val value = judge(pieces).first
            if (value > bestValue) { bestValue = value; best = pieces }
        }
        consider(any)
        for (set in fullSets) {
            val own = bySet[set] ?: continue
            if (own.size < 4) continue
            for (free in Slot.entries) {
                val fixed = own - free
                if (fixed.size == 4) consider(fixed + listOfNotNull(any[free]?.let { free to it }))
            }
        }
        val rows = pairSets.map { Row(bySet.getValue(it), worth) }
        val loose = Row(any, worth)
        for (i in rows.indices) for (j in i + 1 until rows.size) {
            val from = arrayOf(loose, rows[i], rows[j])
            val setEnergy = pairEnergy[i] + pairEnergy[j]
            for (split in pairSplits) {
                var value = TWO_PAIRS
                var energy = baseEnergy + setEnergy
                var complete = true
                for (slot in 0 until SLOTS) {
                    val row = from[split[slot]]
                    if (split[slot] != 0 && !row.has[slot]) { complete = false; break }
                    value += row.worth[slot]
                    energy += row.energy[slot]
                }
                // The same sum as judge(), without building the pieces unless they could win.
                if (complete && value - (b.energyTarget - energy).coerceAtLeast(0.0) / ENERGY_STEP > bestValue - 1e-9) {
                    consider(Slot.entries.mapNotNull { slot -> from[split[slot.ordinal]].pieces[slot]?.let { slot to it } }.toMap())
                }
            }
        }
        for (set in pairSets) {
            val own = bySet.getValue(set)
            for (a in own.keys) for (c in own.keys) if (a < c) consider(any + mapOf(a to own.getValue(a), c to own.getValue(c)))
        }
    }

    val (value, energy) = judge(best)
    val notes = Slot.entries.filter { it !in best }.map { "No $it available" }.toMutableList()
    if (energy < b.energyTarget - 10) notes += "Energy Recharge is ${energy.roundToInt()}%, aim for ${b.energyTarget}%"
    return ArtifactBuild(best.toSortedMap(), value, setBonus(best.values, b, pack).names, energy, notes)
}

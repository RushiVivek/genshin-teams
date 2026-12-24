package app.genshinteams.engine.hoyolab

import app.genshinteams.engine.model.*
import kotlin.math.abs

/** HoYoLAB and scanners round a little differently. */
private const val ROUNDING = 0.11

private fun sameWearer(a: String?, b: String?) = a == b || (a != null && b != null && a.startsWith("Traveler") && b.startsWith("Traveler"))

/**
 * Finds which known item each synced one is. HoYoLAB doesn't number items, so [passes] go from certain to likely, and
 * each known item is used once.
 */
private fun <T> match(known: List<T>, synced: List<T>, passes: List<(T, T) -> Boolean>): Map<Int, Int> {
    val found = LinkedHashMap<Int, Int>()
    val used = HashSet<Int>()
    for (same in passes) for (s in synced.indices) if (s !in found) {
        val k = known.indices.firstOrNull { it !in used && same(known[it], synced[s]) } ?: continue
        found[s] = k
        used += k
    }
    return found
}

/** Known items keep their id and place in the list. New ones go last. Items a synced character no longer wears become spare. */
private fun <T> merge(
    known: List<T>, synced: List<T>, passes: List<(T, T) -> Boolean>, takeOff: (T) -> T, id: (T) -> String, withId: (T, String) -> T,
): List<T> {
    val matches = match(known, synced, passes)
    val updates = matches.entries.associate { (s, k) -> k to synced[s] }
    val ids = known.mapTo(HashSet(), id)
    var next = 0
    fun freshId(): String { while (!ids.add("h$next")) next++; return "h$next" }
    return known.mapIndexed { k, item -> updates[k]?.let { withId(it, id(item)) } ?: takeOff(item) } +
        synced.indices.filter { it !in matches }.map { withId(synced[it], freshId()) }
}

/** Versions before 0.2 didn't mark typed-in weapons, but gave them long random ids. */
private fun typedIn(w: OwnedWeapon) = w.byHand || w.id.length == UUID_LENGTH
private const val UUID_LENGTH = 36

private val weaponPasses = listOf<(OwnedWeapon, OwnedWeapon) -> Boolean>(
    // Exact ones first: two copies may have been swapped between characters.
    { k, s -> k.key == s.key && sameWearer(k.location, s.location) && k.level == s.level && k.refinement == s.refinement },
    { k, s -> k.key == s.key && k.level == s.level && k.refinement == s.refinement },
    { k, s -> k.key == s.key && sameWearer(k.location, s.location) && k.level <= s.level && k.refinement <= s.refinement },
    { k, s -> k.key == s.key && k.level <= s.level && k.refinement <= s.refinement },
    // Levels never go down, but a person can type the wrong one.
    { k, s -> k.key == s.key && typedIn(k) },
)

private fun sameKind(k: OwnedArtifact, s: OwnedArtifact) = k.setKey == s.setKey && k.slot == s.slot && k.rarity == s.rarity && k.mainStat == s.mainStat
private fun exact(k: OwnedArtifact, s: OwnedArtifact) = sameKind(k, s) && k.level == s.level && k.substats.size == s.substats.size &&
    k.substats.all { a -> s.substats.any { it.key == a.key && abs(it.value - a.value) <= ROUNDING } }
private fun levelled(k: OwnedArtifact, s: OwnedArtifact) = sameKind(k, s) && k.level < s.level &&
    k.substats.all { a -> s.substats.any { it.key == a.key && it.value >= a.value - ROUNDING } }
private fun rerolled(k: OwnedArtifact, s: OwnedArtifact) = sameKind(k, s) && k.level == s.level &&
    k.substats.map { it.key }.toSet() == s.substats.map { it.key }.toSet()

private val artifactPasses = listOf<(OwnedArtifact, OwnedArtifact) -> Boolean>(
    { k, s -> sameWearer(k.location, s.location) && exact(k, s) },
    ::exact,
    { k, s -> sameWearer(k.location, s.location) && levelled(k, s) },
    ::levelled,
    { k, s -> sameWearer(k.location, s.location) && rerolled(k, s) },
)

/** [known] with everything HoYoLAB says. Characters it doesn't list and spare gear are kept. */
fun mergeSync(known: Account, synced: SyncedAccount, uid: String? = known.syncedUid): Account {
    val updates = synced.characters.associateBy { it.key }
    val old = known.characters.map { it.key }.toSet()
    fun listed(location: String?) = location != null && synced.characters.any { sameWearer(it.key, location) }
    return known.copy(
        syncedUid = uid,
        characters = known.characters.map { c ->
            // HoYoLAB doesn't say the ascension, so a known one stays while the level does.
            updates[c.key]?.let { if (it.level == c.level) it.copy(ascension = c.ascension) else it } ?: c
        } + synced.characters.filter { it.key !in old },
        weapons = merge(known.weapons, synced.weapons, weaponPasses, { if (listed(it.location)) it.copy(location = null) else it }, { it.id }, { w, id -> w.copy(id = id) }),
        artifacts = merge(known.artifacts, synced.artifacts, artifactPasses, { if (listed(it.location)) it.copy(location = null) else it }, { it.id }, { a, id -> a.copy(id = id) }),
    )
}

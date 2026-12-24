package app.genshinteams.engine.gear

import app.genshinteams.engine.model.*
import app.genshinteams.engine.pack.*
import app.genshinteams.engine.score.Team
import app.genshinteams.engine.score.weaponScore

/**
 * [takenFrom] maps an item id to the character wearing it now, when that is someone else.
 * [wantedSet] is the best set for this build when it isn't complete.
 */
data class MemberGear(
    val key: String, val buildName: String, val weapon: OwnedWeapon?, val artifacts: ArtifactBuild,
    val takenFrom: Map<String, String>, val wantedSet: String?, val targetStats: Map<Slot, List<String>>,
)

data class GearPlan(val members: List<MemberGear>, val notes: List<String>)

private const val WEAPON_CHOICES = 6
private const val MASTERY = "eleMas"

private fun Build.isMastery() = listOf(Slot.sands, Slot.circlet).all { mainStats[it] == listOf(MASTERY) }

private fun chooseBuild(key: String, team: Team, pack: Pack): Build {
    val constellation = team.members.first { it.key == key }.constellation
    // Some builds only work from a certain constellation.
    val builds = pack.builds.getValue(key).let { all -> all.filter { it.recommendedConstellation <= constellation }.ifEmpty { all } }
    val elements = team.members.map { pack.characters.getValue(it.key).element }
    // Hyperbloom and burgeon: the trigger wants Elemental Mastery.
    if ("dendro" in elements && "hydro" in elements && pack.characters.getValue(key).element in setOf("electro", "pyro")) {
        builds.firstOrNull { it.isMastery() }?.let { return it }
    }
    return builds.firstOrNull { it.label.startsWith("(R)") } ?: builds.first()
}

private fun chooseWeapons(builds: Map<String, Build>, weapons: List<OwnedWeapon>, pack: Pack): Map<String, OwnedWeapon?> {
    val keys = builds.keys.toList()
    val choices = keys.map { key ->
        weapons.map { it to weaponScore(it, builds.getValue(key), key, pack) }.filter { it.second > 0 }
            .map { (weapon, score) -> weapon to score + convenience(weapon.location, key) }
            .sortedWith(compareByDescending<Pair<OwnedWeapon, Double>> { it.second }.thenBy { it.first.id }).take(WEAPON_CHOICES)
    }
    var best = emptyList<OwnedWeapon?>()
    var bestTotal = -1.0
    fun choose(i: Int, picked: List<OwnedWeapon?>, total: Double) {
        if (i == keys.size) {
            if (total > bestTotal) { bestTotal = total; best = picked }
            return
        }
        for ((weapon, score) in choices[i]) if (weapon !in picked) choose(i + 1, picked + weapon, total + score)
        choose(i + 1, picked + null, total)
    }
    choose(0, emptyList(), 0.0)
    return keys.zip(best).toMap()
}

/** How much good artifacts on this character matter to the team. */
private fun importance(key: String, pack: Pack): Double {
    val info = pack.characters.getValue(key).team
    return when { info == null || "DPS" !in info.roles -> 1.0; info.onField -> 1.3; else -> 1.15 }
}

/**
 * Members choose one after another, most important first. That can break up a support's complete set for a small
 * gain, so each member also gets a turn at going first, and the best total wins.
 */
private fun chooseArtifacts(
    builds: Map<String, Build>, weapons: Map<String, OwnedWeapon?>, available: List<OwnedArtifact>, pack: Pack,
): Map<String, ArtifactBuild> {
    val order = builds.keys.sortedByDescending { importance(it, pack) }
    fun attempt(first: String): Map<String, ArtifactBuild> {
        val used = mutableSetOf<String>()
        return (listOf(first) + (order - first)).associateWith { key ->
            pickArtifacts(key, builds.getValue(key), weapons[key], available.filter { it.id !in used }, pack)
                .also { build -> build.pieces.values.mapTo(used) { it.id } }
        }
    }
    return order.map(::attempt).maxBy { picked -> picked.entries.sumOf { (key, build) -> importance(key, pack) * build.value } }
}

/** Weapons and artifacts for all four members, with nothing used twice and nothing from [usedIds]. */
fun planGear(team: Team, account: Account, pack: Pack, usedIds: Set<String> = emptySet()): GearPlan {
    val builds = team.members.associate { it.key to chooseBuild(it.key, team, pack) }
    val weapons = chooseWeapons(builds, account.weapons.filter { it.id !in usedIds }, pack)

    val picked = chooseArtifacts(builds, weapons, account.artifacts.filter { it.id !in usedIds }, pack)

    val members = team.members.map { (key) ->
        val build = builds.getValue(key)
        val artifacts = picked.getValue(key)
        val worn = (artifacts.pieces.values.map { it.id to it.location } + listOfNotNull(weapons[key]?.let { it.id to it.location }))
        val counts = artifacts.pieces.values.groupingBy { it.setKey }.eachCount()
        MemberGear(
            key, build.name, weapons[key], artifacts,
            takenFrom = worn.mapNotNull { (id, from) -> if (from != null && from != key) id to from else null }.toMap(),
            wantedSet = build.sets.firstOrNull().takeIf { build.sets.none { (counts[it] ?: 0) >= 4 } },
            targetStats = build.mainStats,
        )
    }
    val notes = if (account.spareArtifactsKnown) emptyList() else listOf("Spare artifacts are not included")
    return GearPlan(members, notes)
}

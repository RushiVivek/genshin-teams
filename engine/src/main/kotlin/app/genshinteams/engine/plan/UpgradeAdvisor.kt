package app.genshinteams.engine.plan

import app.genshinteams.engine.gear.planGear
import app.genshinteams.engine.model.*
import app.genshinteams.engine.pack.*
import app.genshinteams.engine.score.*

sealed interface Upgrade {
    /** Finishing [key]'s build makes [team] your best, [gain] points better than what you have. */
    data class Build(val key: String, val gain: Double, val team: Team) : Upgrade
    data class Farm(val set: String, val forCharacters: List<String>) : Upgrade
    /** [team] would beat your best if you had [missingKey]. */
    data class OneAway(val missingKey: String, val team: Team) : Upgrade
}

private const val SUGGESTIONS = 5
private const val TEAMS_TO_EQUIP = 3
private const val BORROWED_BUILD = 70.0
private const val WORTH_MENTIONING = 0.1

fun suggestUpgrades(account: Account, pack: Pack): List<Upgrade> {
    val owned = usableMembers(account, pack)
    val top = findTeams(account, pack, limit = TEAMS_TO_EQUIP).teams
    val bestScore = top.firstOrNull()?.score ?: 0.0
    return build(owned, bestScore, pack) + farm(top, account, pack) + oneAway(owned, account, bestScore, pack)
}

/** The best team for each roster position. */
private fun Roster.bestPerMember(): Map<Int, Found> {
    val best = HashMap<Int, Found>()
    search { found ->
        for (id in found.ids) if (best[id].let { it == null || bestFirst.compare(found, it) < 0 }) best[id] = found
    }
    return best
}

private fun build(owned: List<TeamMember>, bestScore: Double, pack: Pack): List<Upgrade.Build> {
    val roster = Roster(owned, pack)
    // A member's build adds the same points to every team they are in, so their best team stays their best.
    return roster.bestPerMember().mapNotNull { (id, found) ->
        val member = roster.members[id]
        val added = BUILD_WEIGHT_PER_MEMBER * (100 - member.build)
        val gain = found.score + added - bestScore
        if (gain < WORTH_MENTIONING) return@mapNotNull null
        val team = roster.describe(found)
        Upgrade.Build(
            member.key, gain,
            team.copy(score = team.score + added, members = team.members.map { if (it.key == member.key) it.copy(build = 100.0) else it }),
        )
    }.sortedWith(compareByDescending<Upgrade.Build> { it.gain }.thenBy { it.key }).take(SUGGESTIONS)
}

private fun farm(top: List<Team>, account: Account, pack: Pack): List<Upgrade.Farm> =
    top.flatMap { team -> planGear(team, account, pack).members.mapNotNull { m -> m.wantedSet?.let { it to m.key } } }
        .groupBy({ it.first }, { it.second })
        .map { (set, keys) -> Upgrade.Farm(set, keys.distinct()) }
        .sortedByDescending { it.forCharacters.size }

private fun oneAway(owned: List<TeamMember>, account: Account, bestScore: Double, pack: Pack): List<Upgrade.OneAway> {
    val have = account.characters.map { it.key }.toSet()
    val missing = pack.characters.keys.filter { it !in have && !it.startsWith("Traveler") && pack.hasTeamData(it) }
    val lent = missing.map { TeamMember(it, 0, rateMember(OwnedCharacter(it, 90, 0, 6, 9, 9, 9), pack).rating, BORROWED_BUILD) }
    val roster = Roster(owned + lent, pack, lent = missing.toSet())
    return roster.bestPerMember().filter { (id, found) -> roster.members[id].key in missing && found.score > bestScore }
        .map { (id, found) -> Upgrade.OneAway(roster.members[id].key, roster.describe(found)) }
        .sortedWith(
            compareByDescending<Upgrade.OneAway> { it.team.score }
                .thenBy { pack.characters.getValue(it.missingKey).rarity }.thenBy { it.missingKey },
        ).take(SUGGESTIONS)
}

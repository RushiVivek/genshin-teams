package app.genshinteams.engine.plan

import app.genshinteams.engine.gear.GearPlan
import app.genshinteams.engine.gear.planGear
import app.genshinteams.engine.model.Account
import app.genshinteams.engine.pack.Pack
import app.genshinteams.engine.score.*

data class AbyssPlan(val first: Team, val firstGear: GearPlan, val second: Team, val secondGear: GearPlan)

private const val STARTING_TEAMS = 15
private const val PAIRS_TO_EQUIP = 3

private fun GearPlan.ids() = members.flatMap { m -> listOfNotNull(m.weapon?.id) + m.artifacts.pieces.values.map { it.id } }.toSet()
private fun GearPlan.value() = members.sumOf { it.artifacts.value }

/** The searches are independent and heavy enough to be worth spreading over the phone's cores. Keeps the order. */
private fun <A, B> List<A>.inParallel(work: (A) -> B): List<B> =
    parallelStream().map { listOf(work(it)) }.toArray().map { @Suppress("UNCHECKED_CAST") (it as List<B>).single() }

/** Two teams that share nobody and nothing. Null when the account can't field two. */
fun planAbyss(account: Account, pack: Pack, filters: Filters = Filters()): AbyssPlan? {
    val pairs = findTeams(account, pack, filters, STARTING_TEAMS).teams.inParallel { team ->
        val taken = team.members.map { it.key }.toSet()
        findTeams(account, pack, Filters(excluded = filters.excluded + taken), limit = 1).teams.firstOrNull()?.let { team to it }
    }.filterNotNull().distinctBy { (a, b) -> setOf(a.members.map { it.key }, b.members.map { it.key }) }
        .sortedByDescending { (a, b) -> a.score + b.score }.take(PAIRS_TO_EQUIP)

    // Whoever is equipped first gets the better gear, so try both ways round.
    return pairs.flatMap { (a, b) -> listOf(a to b, b to a) }.inParallel { (first, second) ->
        val firstGear = planGear(first, account, pack)
        AbyssPlan(first, firstGear, second, planGear(second, account, pack, firstGear.ids()))
    }.maxByOrNull { it.first.score + it.second.score + (it.firstGear.value() + it.secondGear.value()) / 10 }
}

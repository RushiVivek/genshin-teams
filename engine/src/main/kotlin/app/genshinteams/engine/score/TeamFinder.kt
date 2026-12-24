package app.genshinteams.engine.score

import app.genshinteams.engine.model.*
import app.genshinteams.engine.pack.*
import java.util.PriorityQueue
import kotlin.math.pow
import kotlin.math.roundToInt

data class Filters(val locked: Set<String> = emptySet(), val excluded: Set<String> = emptySet())

data class TeamMember(val key: String, val constellation: Int, val rating: Int, val build: Double)

data class Team(
    val members: List<TeamMember>, val chemistry: Double, val score: Double,
    val reasons: List<String>, val warnings: List<String>,
)

data class TeamSearch(val teams: List<Team>, val noTeamData: List<String>, val message: String?)

const val TEAM_SIZE = 4
private const val MIN_CHEMISTRY = 60.0
private const val MIN_SURVIVAL = 7
/** Pairs in a guide's team work at least this well together. */
private const val GUIDE_PAIR = 8
private const val LOW_SURVIVAL_COST = 10.0
private const val NO_ON_FIELD_COST = 5.0

/** Points a team gains for each point of build on one member. */
internal const val BUILD_WEIGHT_PER_MEMBER = 0.20 / TEAM_SIZE

/** One team as the search sees it: positions in the roster and the numbers that rank it. */
internal class Found(val ids: IntArray, val chemistry: Double, val score: Double)

/** Everything the search needs, worked out once so that millions of teams can be checked quickly. */
internal class Roster(members: List<TeamMember>, private val pack: Pack, private val lent: Set<String> = emptySet()) {
    val members = members.sortedBy { it.key }
    private val n = members.size
    private val info = this.members.map { pack.characters.getValue(it.key) }
    private val team = info.map { it.team!! }
    private val rules = pack.rules.associateBy { it.character }.let { all -> this.members.map { all[it.key] } }
    private val traveler = BooleanArray(n) { this.members[it].key.startsWith("Traveler") }
    private val borrowed = BooleanArray(n) { this.members[it].key in lent }
    private val pairs = Array(n) { a -> IntArray(n) { b -> if (a == b) 0 else pairOf(a, b) } }

    private fun pairOf(a: Int, b: Int): Int {
        fun boost(owner: Int, other: Int) = pack.constellationEffects[members[owner].key].orEmpty()
            .filter { it.min <= members[owner].constellation }.maxOfOrNull { it.pairs[members[other].key] ?: 0 } ?: 0
        return maxOf(pack.pairScore(members[a].key, members[b].key), boost(a, b), boost(b, a))
    }

    /** Guide teams this roster can make, by position. */
    private val guided: Map<List<Int>, IntArray> = run {
        val at = this.members.withIndex().associate { (i, m) -> m.key to i }
        pack.guideTeams.mapNotNull { keys -> keys.mapNotNull(at::get).takeIf { it.size == TEAM_SIZE }?.sorted() }
            .filter { ids -> ids.count { borrowed[it] } <= 1 }.associateWith { it.toIntArray() }
    }

    private fun allowed(a: Int, b: Int) = pairs[a][b] > 0 && !(traveler[a] && traveler[b]) && !(borrowed[a] && borrowed[b])

    /** Calls [visit] for every valid team. */
    fun search(locked: Set<String> = emptySet(), visit: (Found) -> Unit) {
        val must = members.indices.filter { members[it].key in locked }.toIntArray()
        val least = (MIN_CHEMISTRY / 10).pow(6) - 1e-6
        for (a in 0 until n) for (b in a + 1 until n) {
            if (!allowed(a, b)) continue
            val ab = pairs[a][b].toDouble()
            for (c in b + 1 until n) {
                if (!allowed(a, c) || !allowed(b, c)) continue
                val abc = ab * pairs[a][c] * pairs[b][c]
                if (abc * 1000 < least) continue
                for (d in c + 1 until n) {
                    val product = abc * pairs[a][d] * pairs[b][d] * pairs[c][d]
                    if (product < least || !allowed(a, d) || !allowed(b, d) || !allowed(c, d)) continue
                    if (must.any { it != a && it != b && it != c && it != d }) continue
                    val ids = intArrayOf(a, b, c, d)
                    if (!followsRules(ids) || ids.asList() in guided) continue
                    visit(score(ids, product))
                }
            }
        }
        for (ids in guided.values) {
            if (must.any { it !in ids }) continue
            var product = 1.0
            for (i in ids.indices) for (j in i + 1 until ids.size) product *= maxOf(pairs[ids[i]][ids[j]], GUIDE_PAIR)
            visit(score(ids, product))
        }
    }

    private fun score(ids: IntArray, product: Double): Found {
        val chemistry = 10 * product.pow(1.0 / 6)
        var score = 0.45 * chemistry + 0.35 * ids.sumOf { members[it].rating } / TEAM_SIZE +
            BUILD_WEIGHT_PER_MEMBER * ids.sumOf { members[it].build }
        if (survival(ids) < MIN_SURVIVAL) score -= LOW_SURVIVAL_COST
        if (ids.none { team[it].onField }) score -= NO_ON_FIELD_COST
        return Found(ids, chemistry, score)
    }

    private fun survival(ids: IntArray) = ids.sumOf { team[it].survival }

    private fun followsRules(ids: IntArray): Boolean = ids.all { id ->
        val rule = rules[id] ?: return@all true
        val elements = ids.map { info[it].element }
        rule.needs.all { need ->
            when {
                need.tag != null -> ids.count { need.tag in team[it].tags } >= need.count
                need.sameElement -> need.elements.any { e -> elements.count { it == e } >= need.count }
                else -> elements.count { it in need.elements } >= need.count
            }
        } && (rule.onlyElements == null || elements.all { it in rule.onlyElements }) &&
            (rule.noDendroWithPyroExcept == null || "dendro" !in elements ||
                ids.none { info[it].element == "pyro" && members[it].key !in rule.noDendroWithPyroExcept })
    }

    fun describe(found: Found): Team {
        val picked = found.ids.map { members[it] }
        val reasons = buildList {
            val label = when { found.chemistry >= 85 -> "Excellent"; found.chemistry >= 75 -> "Strong"; else -> "Decent" }
            add("$label teamwork (${found.chemistry.roundToInt()} of 100)")
            if (found.ids.asList() in guided) add("This team is in Genshin Rater's guides")
            // The constellations that matter most come first.
            picked.flatMap { m -> pack.constellationEffects[m.key].orEmpty().filter { it.min <= m.constellation }.map { m.key to it } }
                .sortedByDescending { (_, effect) -> effect.change }
                .forEach { (key, effect) -> add("${pack.characters.getValue(key).name} C${effect.min}: ${effect.reason}") }
        }
        val warnings = buildList {
            if (survival(found.ids) < MIN_SURVIVAL) add("No strong healer or shield, so you'll need to dodge well")
            if (found.ids.none { team[it].onField }) add("Nobody here is a natural on-field character")
        }
        return Team(picked, found.chemistry, found.score, reasons, warnings)
    }
}

internal val bestFirst: Comparator<Found> =
    compareByDescending<Found> { it.score }.thenBy { it.ids[0] }.thenBy { it.ids[1] }.thenBy { it.ids[2] }.thenBy { it.ids[3] }

internal fun usableMembers(account: Account, pack: Pack, excluded: Set<String> = emptySet()): List<TeamMember> =
    account.characters.filter { pack.hasTeamData(it.key) && it.key !in excluded }
        .map { TeamMember(it.key, it.constellation, rateMember(it, pack).rating, buildLevel(it, account, pack)) }

fun findTeams(account: Account, pack: Pack, filters: Filters = Filters(), limit: Int = 50): TeamSearch {
    val noData = account.characters.map { it.key }.filterNot(pack::hasTeamData).sorted()
    fun nothing(message: String) = TeamSearch(emptyList(), noData, message)
    fun name(key: String) = pack.characters[key]?.name ?: key

    if (filters.locked.size > TEAM_SIZE) return nothing("You can lock at most four characters.")
    val owned = account.characters.map { it.key }.toSet()
    filters.locked.firstOrNull { it !in owned }?.let { return nothing("You don't own ${name(it)}.") }
    filters.locked.firstOrNull { it in filters.excluded }?.let { return nothing("${name(it)} is both locked and excluded.") }
    filters.locked.firstOrNull { it in noData }
        ?.let { return nothing("${name(it)} has no team data yet, so no team can include them.") }

    val members = usableMembers(account, pack, filters.excluded)
    if (members.size < TEAM_SIZE) return nothing("You need at least four characters with team data.")

    val roster = Roster(members, pack)
    val best = PriorityQueue(bestFirst.reversed())
    roster.search(filters.locked) { found ->
        if (best.size < limit) best += found
        else if (bestFirst.compare(found, best.peek()) < 0) { best.poll(); best += found }
    }
    if (best.isEmpty()) return nothing("No good team fits. Try unlocking or including more characters.")
    return TeamSearch(best.sortedWith(bestFirst).map(roster::describe), noData, null)
}

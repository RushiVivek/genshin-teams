package app.genshinteams.engine

import app.genshinteams.engine.score.*
import kotlin.test.*

class TeamFinderTest {
    private val national = listOf("Bennett", "Xiangling", "Xingqiu", "RaidenShogun")
    private fun find(vararg keys: String, c: Int = 0, filters: Filters = Filters()) =
        findTeams(account(keys.map { char(it, c) }), miniPack, filters)
    private fun Team.keys() = members.map { it.key }.toSet()

    @Test fun `finds the obvious team`() = assertEquals(national.toSet(), find(*national.toTypedArray()).teams.single().keys())

    @Test fun `constellations change the order`() {
        val base = listOf("Bennett", "Xingqiu", "Sucrose", "KaedeharaKazuha").map { char(it) }
        fun top(xiangling: Int, raiden: Int) = findTeams(
            account(base + char("Xiangling", xiangling) + char("RaidenShogun", raiden)), miniPack,
            Filters(locked = setOf("Bennett", "Xingqiu", "Sucrose")),
        ).teams.first().keys()
        assertTrue("Xiangling" in top(xiangling = 6, raiden = 0))
        assertTrue("RaidenShogun" in top(xiangling = 0, raiden = 6))
    }

    @Test fun `a constellation can open a team`() {
        val others = listOf("Bennett", "Xingqiu", "Sucrose").map { char(it) }
        fun withHuTao(c: Int) = findTeams(account(others + char("HuTao", c)), miniPack).teams.single()
        assertTrue(withHuTao(6).chemistry > withHuTao(0).chemistry + 10)
        assertTrue(withHuTao(6).reasons.any { it == "Hu Tao C6: Survives a fatal hit" })
        assertTrue(withHuTao(0).reasons.none { "C6" in it })
    }

    @Test fun `a guide's team is offered even when pairs or rules say no, and only once`() {
        val keys = listOf("Bennett", "Xiangling", "Xingqiu", "RaidenShogun")
        val strict = miniPack.copy(
            pairScores = miniPack.pairScores + ("Bennett" to miniPack.pairScores["Bennett"].orEmpty() + ("RaidenShogun" to 0)) + ("RaidenShogun" to miniPack.pairScores["RaidenShogun"].orEmpty() + ("Bennett" to 0)),
        )
        val mine = account(keys.map { char(it, 6) })
        assertTrue(findTeams(mine, strict).teams.isEmpty())
        val team = findTeams(mine, strict.copy(guideTeams = listOf(keys))).teams.single()
        assertTrue(team.chemistry >= 80)
        assertEquals("This team is in Genshin Rater's guides", team.reasons[1])
        assertEquals(1, findTeams(mine, miniPack.copy(guideTeams = listOf(keys))).teams.size)
        assertTrue(findTeams(mine, strict.copy(guideTeams = listOf(keys)), Filters(excluded = setOf("Bennett"))).teams.isEmpty())
    }

    @Test fun `the most important constellation comes first`() {
        val team = findTeams(account(listOf(char("Bennett", 1), char("Xiangling", 4), char("Xingqiu"), char("RaidenShogun"))), miniPack).teams.single()
        assertEquals(listOf("Xiangling C4: Pyronado lasts 40% longer", "Bennett C1: His attack buff no longer needs low HP"), team.reasons.drop(1))
    }

    @Test fun `a broken rule drops the team`() {
        assertTrue(find("Nahida", "Sucrose", "Zhongli", "KaedeharaKazuha").teams.isEmpty())
        assertEquals(1, find("Nahida", "Sucrose", "Zhongli", "Xingqiu").teams.size)
    }

    @Test fun `locked characters are in every team`() {
        val teams = find(*national.toTypedArray(), "Sucrose", "Zhongli", filters = Filters(locked = setOf("Zhongli"))).teams
        assertTrue(teams.isNotEmpty() && teams.all { "Zhongli" in it.keys() })
    }

    @Test fun `excluded characters are in none`() {
        val teams = find(*national.toTypedArray(), "Sucrose", "Zhongli", filters = Filters(excluded = setOf("Bennett"))).teams
        assertTrue(teams.isNotEmpty() && teams.none { "Bennett" in it.keys() })
    }

    @Test fun `locked but unusable explains why`() {
        val search = find(*national.toTypedArray(), "Newcomer", filters = Filters(locked = setOf("Newcomer")))
        assertTrue(search.teams.isEmpty())
        assertEquals("Newcomer has no team data yet, so no team can include them.", search.message)
    }

    @Test fun `five locked characters explain why`() {
        val five = national + "Sucrose"
        assertEquals("You can lock at most four characters.", find(*five.toTypedArray(), filters = Filters(locked = five.toSet())).message)
    }

    @Test fun `no matching team explains why`() =
        assertEquals("No good team fits. Try unlocking or including more characters.", find("Nahida", "Sucrose", "Zhongli", "KaedeharaKazuha").message)

    @Test fun `low survival warns and lowers the score`() {
        val team = find("Xiangling", "Xingqiu", "Sucrose", "RaidenShogun").teams.single()
        assertTrue(team.warnings.any { "healer or shield" in it })
        assertTrue(find(*national.toTypedArray()).teams.single().warnings.isEmpty())
        assertTrue(team.score < find("Zhongli", "Xingqiu", "Sucrose", "RaidenShogun").teams.single().score)
    }

    @Test fun `character without team data is listed, not ranked`() {
        val search = find(*national.toTypedArray(), "Newcomer", "NeverHeardOf")
        assertEquals(listOf("NeverHeardOf", "Newcomer"), search.noTeamData)
        assertEquals(1, search.teams.size)
    }

    @Test fun `three characters`() =
        assertEquals("You need at least four characters with team data.", find("Bennett", "Xiangling", "Xingqiu", "Newcomer").message)

    @Test fun `two traveler elements never share a team`() =
        assertTrue(find("TravelerAnemo", "TravelerGeo", "Bennett", "Xiangling", "Xingqiu").teams.none { t -> t.keys().count { it.startsWith("Traveler") } > 1 })

    @Test fun `limit is respected, best first`() {
        val all = find(*national.toTypedArray(), "Sucrose", "Zhongli", "HuTao")
        val three = findTeams(account((national + listOf("Sucrose", "Zhongli", "HuTao")).map { char(it) }), miniPack, limit = 3)
        assertTrue(all.teams.size > 3)
        assertEquals(all.teams.take(3), three.teams)
        assertEquals(all.teams.map { it.score }.sortedDescending(), all.teams.map { it.score })
    }
}

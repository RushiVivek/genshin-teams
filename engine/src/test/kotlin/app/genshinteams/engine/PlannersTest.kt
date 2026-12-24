package app.genshinteams.engine

import app.genshinteams.engine.model.*
import app.genshinteams.engine.plan.*
import app.genshinteams.engine.score.*
import kotlin.test.*

class PlannersTest {
    private val eight = listOf("Bennett", "Xiangling", "Xingqiu", "RaidenShogun", "HuTao", "Zhongli", "Sucrose", "KaedeharaKazuha")
    private val gear = Slot.entries.flatMap { s -> (1..9).map { artifact("$s$it", "EmblemOfSeveredFate", s, "atk_", "critRate_" to it.toDouble()) } }
    private val weapons = listOf("AquilaFavonia", "SapwoodBlade", "TheCatch", "StaffOfHoma", "DragonsBane", "SacrificialFragments", "DullBlade")
        .mapIndexed { i, k -> weapon("w$i", k) }
    private val full = account(eight.map { char(it) }, weapons, gear)

    @Test fun `abyss teams share no character, weapon or artifact`() {
        val plan = assertNotNull(planAbyss(full, miniPack))
        val people = (plan.first.members + plan.second.members).map { it.key }
        assertEquals(eight.toSet(), people.toSet())
        val ids = (plan.firstGear.members + plan.secondGear.members)
            .flatMap { m -> listOfNotNull(m.weapon?.id) + m.artifacts.pieces.values.map { it.id } }
        assertEquals(ids.toSet().size, ids.size)
        assertEquals(40, ids.count { !it.startsWith("w") })
    }

    @Test fun `fewer than eight usable characters gives null`() =
        assertNull(planAbyss(account(eight.dropLast(1).map { char(it) }), miniPack))

    @Test fun `abyss respects filters`() {
        assertNull(planAbyss(full, miniPack, Filters(excluded = setOf("Bennett"))))
        val plan = assertNotNull(planAbyss(full, miniPack, Filters(locked = setOf("HuTao"))))
        assertTrue((plan.first.members + plan.second.members).any { it.key == "HuTao" })
    }

    @Test fun `the underbuilt key member is suggested first`() {
        val roster = listOf("Bennett", "Xingqiu", "RaidenShogun").map { char(it) } + char("Xiangling", level = 20, talents = 1)
        val first = suggestUpgrades(account(roster), miniPack).filterIsInstance<Upgrade.Build>().first()
        assertEquals("Xiangling", first.key)
        assertTrue(first.gain > 0)
        assertTrue(first.team.members.any { it.key == "Xiangling" && it.build == 100.0 })
    }

    @Test fun `one away never suggests an owned character`() {
        val roster = listOf("Bennett", "Xingqiu", "Xiangling", "Zhongli")
        val away = suggestUpgrades(account(roster.map { char(it) }), miniPack).filterIsInstance<Upgrade.OneAway>()
        assertTrue(away.isNotEmpty() && away.size <= 5)
        for (a in away) {
            assertTrue(a.missingKey !in roster)
            assertFalse(a.missingKey.startsWith("Traveler"))
            assertEquals(3, a.team.members.count { it.key in roster })
        }
    }

    @Test fun `one away beats the best team you have`() {
        val roster = listOf("Bennett", "Xingqiu", "Xiangling", "Zhongli").map { char(it) }
        val best = findTeams(account(roster), miniPack).teams.first().score
        assertTrue(suggestUpgrades(account(roster), miniPack).filterIsInstance<Upgrade.OneAway>().all { it.team.score > best })
    }

    @Test fun `a completed set is not suggested for farming`() {
        val national = listOf("Bennett", "Xiangling", "Xingqiu", "RaidenShogun").map { char(it) }
        val emblem = Slot.entries.flatMap { s -> (1..4).map { artifact("$s$it", "EmblemOfSeveredFate", s, "atk_", "critRate_" to 9.0) } }
        val farm = suggestUpgrades(account(national, artifacts = emblem), miniPack).filterIsInstance<Upgrade.Farm>()
        assertEquals(listOf(Upgrade.Farm("NoblesseOblige", listOf("Bennett"))), farm)
    }

    @Test fun `a tiny account gets no upgrades, not a crash`() = assertTrue(suggestUpgrades(account(), miniPack).isEmpty())

    @Test fun `large account plans in reasonable time`() {
        val (pack, account) = largeAccount()
        val start = System.nanoTime()
        assertNotNull(planAbyss(account, pack))
        val abyss = (System.nanoTime() - start) / 1e9
        suggestUpgrades(account, pack)
        println("abyss: %.2f s, upgrades: %.2f s".format(abyss, (System.nanoTime() - start) / 1e9 - abyss))
        assertTrue(abyss < 8, "took $abyss s")
    }
}

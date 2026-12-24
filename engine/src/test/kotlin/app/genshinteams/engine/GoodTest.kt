package app.genshinteams.engine

import app.genshinteams.engine.good.*
import kotlin.test.*

class GoodTest {
    private val good = resource("good-v3.json")
    private fun ok(json: String = good) = assertIs<ImportResult.Ok>(importGood(json, miniPack))
    private fun failed(json: String) = assertIs<ImportResult.Failed>(importGood(json, miniPack)).message

    @Test fun `reads characters, weapons and artifacts`() {
        val account = ok().account
        val bennett = account.characters.single { it.key == "Bennett" }
        assertEquals(listOf(80, 5, 1, 6, 9), with(bennett) { listOf(level, constellation, auto, skill, burst) })
        assertEquals("Bennett", account.weapons.first().location)
        assertNull(account.weapons.last().location)
        assertEquals(listOf("critRate_" to 3.9), account.artifacts.first().substats.map { it.key to it.value })
        assertTrue(account.spareArtifactsKnown)
    }

    @Test fun `traveler gear attaches`() {
        val account = ok().account
        assertEquals("TravelerAnemo", account.artifacts.first().location)
        assertEquals("TravelerAnemo", account.weapons[1].location)
    }

    @Test fun `with several travelers gear goes to the highest level`() {
        val two = good.replace("""{"key":"Bennett","level":80""", """{"key":"TravelerGeo","level":80""")
        assertEquals("TravelerGeo", ok(two).account.artifacts.first().location)
    }

    @Test fun `unknown character is kept and reported`() {
        assertEquals(setOf("BrandNew"), ok().unknownKeys)
        assertTrue(ok().account.characters.any { it.key == "BrandNew" })
    }

    @Test fun `not a GOOD file`() {
        for (text in listOf("{\"a\":1}", "[]", "hello", "")) assertEquals("This isn't a GOOD file.", failed(text), text)
    }

    @Test fun `cut-off file`() = assertEquals("This file is damaged or incomplete.", failed(good.take(200)))

    @Test fun `wrong types inside`() =
        assertEquals("This file is damaged or incomplete.", failed(good.replace("\"level\":80", "\"level\":\"high\"")))

    @Test fun `versions 1 and 2 load`() {
        for (v in 1..2) assertEquals(3, ok(good.replace("\"version\":3", "\"version\":$v")).account.characters.size)
    }

    @Test fun `missing sections become empty lists`() {
        val account = ok("""{"format":"GOOD","version":2}""").account
        assertTrue(account.characters.isEmpty() && account.weapons.isEmpty() && account.artifacts.isEmpty())
    }

    @Test fun `ids are unique even when gear is identical`() {
        val account = ok().account
        val ids = account.weapons.map { it.id } + account.artifacts.map { it.id }
        assertEquals(5, ids.toSet().size)
    }

    @Test fun `impossible constellation is limited`() =
        assertEquals(6, ok(good.replace("\"constellation\":5", "\"constellation\":9")).account.characters.first().constellation)

    @Test fun `export then import gives the same account`() {
        val account = ok().account
        assertEquals(account, ok(exportGood(account)).account)
        assertTrue("\"location\":\"Traveler\"" in exportGood(account))
    }
}

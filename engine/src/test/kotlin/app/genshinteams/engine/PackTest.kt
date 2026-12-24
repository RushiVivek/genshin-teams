package app.genshinteams.engine

import app.genshinteams.engine.pack.*
import kotlin.test.*

class PackTest {
    private fun problems(json: String) = assertIs<PackResult.Bad>(loadPack(json)).problems

    @Test fun `mini pack loads`() { assertIs<PackResult.Ok>(loadPack(miniPackJson)) }

    @Test fun `broken json is rejected, not thrown`() { assertTrue(problems("{").isNotEmpty()) }

    @Test fun `unknown weapon in a build is named`() {
        val json = miniPackJson.replaceFirst("\"weapons\": [\n     \"AquilaFavonia\"", "\"weapons\": [\n     \"Nope\"")
        assertNotEquals(miniPackJson, json)
        assertTrue(problems(json).any { "Nope" in it && "Bennett" in it })
    }

    @Test fun `weapon of the wrong type is named`() {
        val json = miniPackJson.replaceFirst("\"weapons\": [\n     \"AquilaFavonia\"", "\"weapons\": [\n     \"TheCatch\"")
        assertTrue(problems(json).any { "TheCatch" in it && "Bennett" in it })
    }

    @Test fun `newer schema is rejected`() {
        assertTrue(problems(miniPackJson.replace("\"schema\": 1", "\"schema\": 2")).any { "schema" in it })
    }

    @Test fun `pair score out of range is rejected`() {
        assertTrue(problems(miniPackJson.replaceFirst("\"Xiangling\": 10", "\"Xiangling\": 11")).any { "Xiangling" in it })
    }

    @Test fun `pair score ignores order and is 0 when unknown`() {
        assertEquals(10, miniPack.pairScore("Bennett", "Xiangling"))
        assertEquals(10, miniPack.pairScore("Xiangling", "Bennett"))
        assertEquals(0, miniPack.pairScore("Bennett", "Newcomer"))
    }
}

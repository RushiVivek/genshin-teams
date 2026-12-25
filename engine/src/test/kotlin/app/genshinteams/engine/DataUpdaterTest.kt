package app.genshinteams.engine

import app.genshinteams.engine.pack.*
import app.genshinteams.engine.update.*
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory
import kotlin.test.*

class DataUpdaterTest {
    private val dir = createTempDirectory().toFile()
    private val site = mutableMapOf<String, ByteArray>()
    private val asked = mutableListOf<String>()
    private val shippedText = File("../app/src/main/assets/pack.json").readText()
    private var shippedBuilt = 0L
    private fun packText(built: Long, extra: String = "") = shippedText.replaceFirst("{", "{$extra\"built\":$built,").replaceFirst("7.3-2026-12-23", "build $built")
    private val updater get() = DataUpdater(dir, { packText(shippedBuilt) }, setOf("character/Bennett"), { url, _ ->
        val path = url.removePrefix("$DATA_SITE/")
        asked += path
        site[path] ?: throw IOException("404")
    })

    @AfterTest fun clean() { dir.deleteRecursively() }

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private fun publish(built: Long, pictures: Map<String, String> = emptyMap(), app: String? = null, schema: Int = 1, pack: String = packText(built)) {
        val art = pictures.entries.joinToString(",", "{", "}") { (path, body) -> "\"$path\":\"${sha(body.toByteArray()).take(16)}\"" }
        site["pack.json"] = pack.toByteArray()
        site["art.json"] = art.toByteArray()
        pictures.forEach { (path, body) -> site["art/$path.webp"] = body.toByteArray() }
        site["latest.json"] = """{"schema":$schema,"built":$built,"app":${app?.let { "\"$it\"" }},"packSha256":"${sha(pack.toByteArray())}","artSha256":"${sha(art.toByteArray())}","later":1}""".toByteArray()
    }

    @Test fun `newer data is downloaded once and kept`() {
        publish(5, mapOf("character/Bennett" to "old", "character/Danica" to "new"))
        assertEquals("build 5", updater.check(updater.current()).pack?.version)
        assertEquals("build 5", updater.current().version)
        assertEquals("new", updater.picture("character/Danica").readText())
        assertFalse("art/character/Bennett.webp" in asked, "the app already has it")
        asked.clear()
        assertNull(updater.check(updater.current()).pack)
        assertEquals(listOf("latest.json"), asked)
    }

    @Test fun `an app with newer data than the download uses its own`() {
        publish(5)
        updater.check(updater.current())
        shippedBuilt = 9
        assertEquals("build 9", updater.current().version)
        assertNull(updater.check(updater.current()).pack)
    }

    @Test fun `damaged or mismatched data is refused`() {
        for (pack in listOf(packText(5).dropLast(9), packText(4), """{"schema":1}""")) {
            publish(5, pack = pack)
            assertFailsWith<IOException> { updater.check(updater.current()) }
            assertEquals("build 0", updater.current().version)
        }
        publish(5)
        site["pack.json"] = packText(4).toByteArray() // GitHub's copies are out of step
        assertFailsWith<IOException> { updater.check(updater.current()) }
        site["latest.json"] = "<html>".toByteArray()
        assertFailsWith<IOException> { updater.check(updater.current()) }
        site.clear()
        assertFailsWith<IOException> { updater.check(updater.current()) }
    }

    @Test fun `a downloaded pack that got damaged later is ignored and fetched again`() {
        publish(5)
        updater.check(updater.current())
        File(dir, "pack.json").writeText("{")
        assertEquals("build 0", updater.current().version)
        assertEquals("build 5", updater.check(updater.current()).pack?.version)
    }

    @Test fun `a missing picture does not hold back the data and is tried again`() {
        publish(5, mapOf("character/Danica" to "new", "item/Silverdawn" to "sword"))
        val picture = site.remove("art/character/Danica.webp")!!
        assertEquals("build 5", updater.check(updater.current()).pack?.version)
        assertFalse(updater.picture("character/Danica").exists())
        assertTrue(updater.picture("item/Silverdawn").exists())
        site["art/character/Danica.webp"] = "wrong".toByteArray()
        updater.check(updater.current())
        assertFalse(updater.picture("character/Danica").exists())
        site["art/character/Danica.webp"] = picture
        updater.check(updater.current())
        assertTrue(updater.picture("character/Danica").exists())
    }

    @Test fun `pictures stop after a few failures`() {
        publish(5, (1..20).associate { "item/Sword$it" to "x$it" })
        site.keys.removeAll { it.startsWith("art/") }
        assertEquals("build 5", updater.check(updater.current()).pack?.version)
        assertEquals(3, asked.count { it.startsWith("art/") })
    }

    @Test fun `strange picture names are never written`() {
        publish(5, mapOf("../account" to "bad", "character/../../x" to "bad", "/etc/x" to "bad", "character/Ok" to "good"))
        updater.check(updater.current())
        assertEquals(setOf("pack.json", "pictures-done", "Ok.webp"), dir.walk().filter { it.isFile }.map { it.name }.toSet())
        assertFalse(File(dir.parentFile, "account.webp").exists())
    }

    @Test fun `data for a newer app asks for an update`() {
        publish(5, schema = PACK_SCHEMA + 1, pack = "{}", app = "9.0.0")
        val found = updater.check(updater.current())
        assertTrue(found.appTooOld)
        assertEquals("9.0.0", found.appVersion)
        assertNull(found.pack)
    }

    @Test fun `app versions compare by number`() {
        assertTrue(isNewer("0.10.0", "0.9.1"))
        assertTrue(isNewer("1.0", "0.9.1"))
        assertFalse(isNewer("0.2.0", "0.2.0"))
        assertFalse(isNewer("0.2", "0.2.0"))
        assertFalse(isNewer("0.1.9", "0.2.0"))
        assertFalse(isNewer("what", "0.2.0"))
    }

    @Test fun `real downloads stop at errors and at the size limit`() {
        val agents = mutableSetOf<String?>()
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { x ->
            agents += x.requestHeaders.getFirst("User-Agent")
            x.sendResponseHeaders(if (x.requestURI.path == "/gone") 404 else 200, 0)
            x.responseBody.use { it.write(ByteArray(100)) }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            assertEquals(100, WebDownload.get("$base/ok", 100).size)
            assertFailsWith<IOException> { WebDownload.get("$base/ok", 99) }
            assertFailsWith<IOException> { WebDownload.get("$base/gone", 100) }
            assertEquals(setOf<String?>("genshin-teams"), agents, "the default names the phone")
        } finally {
            server.stop(0)
        }
    }
}

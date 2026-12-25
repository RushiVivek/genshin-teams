package app.genshinteams.engine.update

import app.genshinteams.engine.pack.PACK_SCHEMA
import app.genshinteams.engine.pack.Pack
import app.genshinteams.engine.pack.PackResult
import app.genshinteams.engine.pack.loadPack
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest

/** Filled by .github/workflows/data.yml. */
const val DATA_SITE = "https://raw.githubusercontent.com/RushiVivek/genshin-teams/data"

/** Gets a whole file. Throws IOException when it can't, or when the file is longer than the limit. */
fun interface Download { fun get(url: String, limit: Int): ByteArray }

object WebDownload : Download {
    override fun get(url: String, limit: Int): ByteArray {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("User-Agent", "genshin-teams") // Android's own names the phone
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode}")
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            connection.inputStream.use { input ->
                var n = input.read(buffer)
                while (n >= 0) {
                    out.write(buffer, 0, n)
                    if (out.size() > limit) throw IOException("Too large")
                    n = input.read(buffer)
                }
            }
            return out.toByteArray()
        } finally {
            connection.disconnect()
        }
    }
}

@Serializable
private data class Latest(val schema: Int, val built: Long = 0, val packSha256: String = "", val artSha256: String = "", val app: String? = null)

/** [pack] is null when there is nothing newer. [appVersion] is the newest released app. */
data class Found(val pack: Pack?, val appVersion: String?, val appTooOld: Boolean)

/** Whether version [a], such as 0.10.0, comes after [b]. */
fun isNewer(a: String, b: String): Boolean {
    val (left, right) = listOf(a, b).map { v -> v.split('.').map { it.toIntOrNull() ?: return false } }
    for (i in 0 until maxOf(left.size, right.size)) {
        val difference = left.getOrElse(i) { 0 } - right.getOrElse(i) { 0 }
        if (difference != 0) return difference > 0
    }
    return false
}

/**
 * Keeps the newest game data in [dir]. [shipped] reads the pack inside the app, and [shippedPictures] are the pictures
 * inside it, such as "character/Bennett". All calls block, and checks run one at a time.
 */
class DataUpdater(private val dir: File, private val shipped: () -> String, private val shippedPictures: Set<String>, private val download: Download) {
    private val json = Json { ignoreUnknownKeys = true }
    private val packFile = File(dir, "pack.json")
    /** Holds the build whose pictures are all here. */
    private val picturesDone = File(dir, "pictures-done")

    fun picture(path: String) = File(dir, "art/$path.webp")

    /** The newer of the pack in the app and the downloaded one. */
    fun current(): Pack {
        val own = when (val result = loadPack(shipped())) {
            is PackResult.Ok -> result.pack
            is PackResult.Bad -> error("The pack in this build is broken: ${result.problems.take(3)}") // RealPackTest guards this
        }
        val downloaded = try {
            if (packFile.exists()) (loadPack(packFile.readText()) as? PackResult.Ok)?.pack else null
        } catch (e: IOException) { null }
        return downloaded?.takeIf { it.built > own.built } ?: own
    }

    /** Downloads what is newer than [current]. Throws IOException when that fails; the data in use stays as it was. */
    fun check(current: Pack): Found = synchronized(LOCK) {
        val latest = readable { json.decodeFromString(Latest.serializer(), download.get("$DATA_SITE/latest.json", SMALL).decodeToString()) }
        if (latest.schema > PACK_SCHEMA) return@synchronized Found(null, latest.app, appTooOld = true)
        val pack = if (latest.built > current.built) fetchPack(latest) else null
        if (latest.built >= current.built && !(picturesDone.exists() && picturesDone.readText() == "${latest.built}")) fetchPictures(latest)
        Found(pack, latest.app, appTooOld = false)
    }

    private fun fetchPack(latest: Latest): Pack {
        val bytes = download.get("$DATA_SITE/pack.json", LARGE)
        if (sha256(bytes) != latest.packSha256) throw IOException("The pack doesn't match")
        val pack = (loadPack(bytes.decodeToString()) as? PackResult.Ok)?.pack
        if (pack == null || pack.built != latest.built) throw IOException("The pack can't be used")
        write(packFile, bytes)
        return pack
    }

    /** Pictures are extras, so problems only mean trying again next time. */
    private fun fetchPictures(latest: Latest) {
        try {
            val list = download.get("$DATA_SITE/art.json", LARGE)
            if (sha256(list) != latest.artSha256) return
            val pictures = readable { json.decodeFromString<Map<String, String>>(list.decodeToString()) }
            var failures = 0
            for ((path, hash) in pictures) {
                if (failures == GIVE_UP) break
                if (!PICTURE.matches(path) || path in shippedPictures || picture(path).exists()) continue
                try {
                    val bytes = download.get("$DATA_SITE/art/$path.webp", MEDIUM)
                    if (sha256(bytes).startsWith(hash)) write(picture(path), bytes) else failures++
                } catch (e: IOException) { failures++ }
            }
            if (failures == 0) write(picturesDone, "${latest.built}".toByteArray())
        } catch (e: IOException) { /* next time */ }
    }

    /** Writes beside the old file first, so a crash can't leave half a file. */
    private fun write(file: File, bytes: ByteArray) {
        file.parentFile.mkdirs()
        val next = File(file.path + ".next")
        next.outputStream().use { it.write(bytes); it.fd.sync() }
        if (!next.renameTo(file)) throw IOException("Couldn't replace ${file.name}")
    }

    private fun <T> readable(read: () -> T): T = try {
        read()
    } catch (e: IllegalArgumentException) { // includes SerializationException
        throw IOException("Unreadable", e)
    }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private companion object {
        /** Closing and opening the app quickly can start a second check. */
        val LOCK = Any()
        const val GIVE_UP = 3
        const val SMALL = 100_000
        const val MEDIUM = 1_000_000
        const val LARGE = 10_000_000
        val PICTURE = Regex("(character|card|item)/[A-Za-z0-9-]+")
    }
}

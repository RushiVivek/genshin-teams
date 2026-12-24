package app.genshinteams

import app.genshinteams.engine.model.Account
import app.genshinteams.engine.score.Filters
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
private data class SavedFilters(val locked: Set<String> = emptySet(), val excluded: Set<String> = emptySet())

/** Keeps the account in [dir], which is private to the app. */
class AccountStore(private val dir: File) {
    private val json = Json { ignoreUnknownKeys = true }

    /** Set when the save file couldn't be read. The unreadable file is kept here. */
    var damagedCopy: File? = null
        private set

    fun load(): Account = read(ACCOUNT, Account.serializer()) ?: Account()
    fun save(a: Account) = write(ACCOUNT, Account.serializer(), a)

    fun loadFilters(): Filters = (read(FILTERS, SavedFilters.serializer()) ?: SavedFilters()).let { Filters(it.locked, it.excluded) }
    fun saveFilters(f: Filters) = write(FILTERS, SavedFilters.serializer(), SavedFilters(f.locked, f.excluded))

    private fun <T> read(name: String, serializer: KSerializer<T>): T? {
        val file = File(dir, name)
        if (!file.exists()) return null
        return try {
            json.decodeFromString(serializer, file.readText())
        } catch (e: IllegalArgumentException) { // includes SerializationException
            val copy = File(dir, "damaged-$name")
            file.copyTo(copy, overwrite = true)
            if (name == ACCOUNT) damagedCopy = copy
            null
        }
    }

    /** Writes beside the old file first, so a crash can't leave half a file. */
    private fun <T> write(name: String, serializer: KSerializer<T>, value: T) {
        val next = File(dir, "$name.next")
        next.outputStream().use {
            it.write(json.encodeToString(serializer, value).toByteArray())
            it.fd.sync()
        }
        check(next.renameTo(File(dir, name))) { "Couldn't replace $name" }
    }

    private companion object {
        const val ACCOUNT = "account.json"
        const val FILTERS = "filters.json"
    }
}

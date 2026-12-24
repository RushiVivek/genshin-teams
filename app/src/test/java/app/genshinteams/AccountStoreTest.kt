package app.genshinteams

import app.genshinteams.engine.model.Account
import app.genshinteams.engine.score.Filters
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AccountStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private fun store() = AccountStore(folder.root)

    @Test fun `a new install has an empty account`() = assertEquals(Account(), store().load())

    @Test fun `account and filters come back`() {
        val filters = Filters(setOf("Bennett"), setOf("Qiqi"))
        store().save(sampleAccount)
        store().saveFilters(filters)
        assertEquals(sampleAccount, store().load())
        assertEquals(filters, store().loadFilters())
    }

    @Test fun `damaged save file opens as an empty account and keeps a copy`() {
        store().save(sampleAccount)
        val file = folder.root.listFiles()!!.single()
        val broken = file.readText().take(100)
        file.writeText(broken)

        val store = store()
        assertEquals(Account(), store.load())
        val copy: File = store.damagedCopy!!
        store.save(Account())
        assertEquals(broken, copy.readText())
    }

    @Test fun `saving leaves no temporary file behind`() {
        store().save(sampleAccount)
        assertEquals(1, folder.root.listFiles()!!.size)
    }
}

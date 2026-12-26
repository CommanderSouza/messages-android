// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossify.messages

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import org.fossify.messages.databases.MessagesDatabase
import org.fossify.messages.models.Conversation
import org.fossify.messages.models.Message
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Without the recycle bin, what was in it is back in its conversations, and nothing else is lost. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class RecycleBinMigrationTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    /** The app keeps one database open; each start here is a new one. */
    @Before
    @After
    fun forget() {
        val open = MessagesDatabase::class.java.getDeclaredField("db").apply { isAccessible = true }
        (open.get(null) as MessagesDatabase?)?.close()
        open.set(null, null)
    }

    private fun <T> onDatabase(block: MessagesDatabase.() -> T): T {
        var result: Result<T>? = null
        // Room refuses the main thread.
        kotlin.concurrent.thread { result = runCatching { MessagesDatabase.getInstance(context).block() } }.join()
        return result!!.getOrThrow()
    }

    private fun message(id: Long, body: String) =
        Message(id, body, 1, 0, arrayListOf(), id.toInt(), true, 1, false, null, "", "Ana", "", 1)

    @Test
    fun messagesInTheBinComeBack() {
        onDatabase {
            ConversationsDao().insertOrUpdate(Conversation(1, "", 2, true, "Ana", "", false, "1", isArchived = true))
            MessagesDao().insertMessages(message(1, "kept"), message(2, "in the bin"))
        }
        forget()
        // Back to version 11, which had one table more.
        SQLiteDatabase.openDatabase(context.getDatabasePath("conversations.db").path, null, SQLiteDatabase.OPEN_READWRITE).use {
            it.execSQL("CREATE TABLE `recycle_bin_messages` (`id` INTEGER NOT NULL PRIMARY KEY, `deleted_ts` INTEGER NOT NULL)")
            it.execSQL("CREATE UNIQUE INDEX `index_recycle_bin_messages_id` ON `recycle_bin_messages` (`id`)")
            it.execSQL("INSERT INTO recycle_bin_messages VALUES (2, 1)")
            it.version = 11
        }

        assertEquals(listOf("kept", "in the bin"), onDatabase { MessagesDao().getThreadMessages(1) }.map { it.body })
        assertEquals("in the bin", onDatabase { ConversationsDao().getAllArchived() }.single().snippet)
        val tables = onDatabase { openHelper.readableDatabase.query("SELECT name FROM sqlite_master WHERE name LIKE '%recycle%'").use { it.count } }
        assertEquals(0, tables)
    }
}

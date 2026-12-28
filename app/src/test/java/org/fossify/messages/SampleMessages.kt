// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossify.messages

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import org.robolectric.Robolectric

/** Made-up people and conversations, in the place of Android's contacts and message store. */
class SampleMessages : ContentProvider() {
    private class Text(val thread: Long, val minutesAgo: Long, val sent: Boolean, val body: String, val read: Boolean = true)

    private val people = listOf(
        "Ana Lima" to "+5535991230001", "Bruno Costa" to "+5535991230002", "Carla Souza" to "+5535991230003",
        null to "+5535991234567", "Daniel Rocha" to "+5535991230005",
    )
    /** The sixth conversation is a group of the first three. */
    private fun members(thread: Long) = if (thread == 6L) listOf(1L, 2L, 3L) else listOf(thread)
    private val texts = listOf(
        Text(1, 1500, false, "Are you coming on Saturday?"), Text(1, 1490, true, "Yes! I bring the bread"),
        Text(1, 1485, true, "And coffee, if you want some"), Text(1, 30, false, "Perfect"),
        Text(1, 12, false, "See you at the market at ten? There is parking at https://example.com", false),
        Text(2, 95, false, "The photos are in the shared folder"), Text(3, 1600, true, "Thanks, it arrived today"),
        Text(4, 4400, false, "Your code is 482913"), Text(5, 9000, false, "Call me when you can"),
        Text(6, 300, false, "I can take the tent"),
    )

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor {
        val now = System.currentTimeMillis()
        val where = selection.orEmpty()
        fun picked(thread: Long, column: String) = !Regex("\\b$column\\s*=\\s*\\?").containsMatchIn(where) || args?.firstOrNull() == thread.toString()
        val last = uri.lastPathSegment.orEmpty()
        val rows: List<Map<String, Any?>> = when {
            uri.authority == "sms" -> texts.withIndex().filter { (_, t) -> picked(t.thread, "thread_id") && !(Regex("read\\s*=\\s*0").containsMatchIn(where) && t.read) }
                .map { (i, t) ->
                    mapOf(
                        "_id" to i + 1L, "body" to t.body, "type" to if (t.sent) 2 else 1, "address" to people[members(t.thread).last().toInt() - 1].second,
                        "date" to now - t.minutesAgo * 60_000, "read" to if (t.read) 1 else 0, "thread_id" to t.thread, "sub_id" to 1, "status" to if (t.sent) 0 else -1,
                    )
                }.sortedByDescending { it["date"] as Long }
            uri.authority == "mms-sms" && last == "canonical-addresses" ->
                people.mapIndexed { i, (_, number) -> mapOf<String, Any?>("_id" to i + 1, "address" to number) }.filter { args?.firstOrNull() == it["_id"].toString() }
            uri.authority == "mms-sms" -> texts.groupBy { it.thread }.map { (thread, all) ->
                val latest = all.last()
                mapOf(
                    "_id" to thread, "snippet" to latest.body, "date" to now - latest.minutesAgo * 60_000, "read" to if (latest.read) 1 else 0,
                    "recipient_ids" to members(thread).joinToString(" "), "message_count" to all.size, "archived" to 0,
                )
            }.filter { picked(it["_id"] as Long, "_id") }
            uri.authority == BLOCKED -> listOf("+5535991230077", "+5511988880000", "0800 123 4567").mapIndexed { i, number -> mapOf("_id" to i + 1L, "original_number" to number) }
            "phone_lookup" in uri.pathSegments -> people.filter { it.first != null && it.second == Uri.decode(last) }.map { mapOf("display_name" to it.first) }
            else -> emptyList()
        }
        val columns = projection ?: rows.flatMap { it.keys }.distinct().toTypedArray()
        return MatrixCursor(columns).apply { rows.forEach { r -> addRow(columns.map { r[it] }) } }
    }

    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<out String>?) = 0

    companion object {
        const val BLOCKED = "com.android.blockednumber"

        fun use(vararg stores: String = arrayOf("sms", "mms", "mms-sms", "com.android.contacts")) = stores.forEach { name ->
            Robolectric.buildContentProvider(SampleMessages::class.java).create(ProviderInfo().apply { authority = name; this.name = name; exported = true })
        }
    }
}

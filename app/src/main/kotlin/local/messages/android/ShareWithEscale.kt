package local.messages.android

import android.app.role.RoleManager
import android.content.Context
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.Telephony.Sms
import androidx.room.InvalidationTracker
import local.escale.integration.EscaleProvider
import org.fossify.commons.extensions.getIntValue
import org.fossify.commons.extensions.getLongValue
import org.fossify.commons.extensions.getStringValue
import org.fossify.commons.extensions.hasPermission
import org.fossify.commons.extensions.normalizePhoneNumber
import org.fossify.commons.extensions.normalizeString
import org.fossify.commons.extensions.queryCursor
import org.fossify.commons.helpers.PERMISSION_READ_SMS
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.messages.extensions.config
import org.fossify.messages.extensions.conversationsDB
import org.fossify.messages.extensions.getMessagesDB
import org.fossify.messages.extensions.messagesDB
import org.fossify.messages.models.Conversation

/**
 * What Escale can ask here: `recent`, with a `limit`, gives the newest conversations and how many are unread; `search`,
 * with the words in arg and a `limit`, finds conversations by name or number and messages by what they say.
 *
 * Only what this app's own list shows is shared: nothing archived, blocked or in the recycle bin. With the app locked
 * by a PIN, a pattern or a fingerprint, nothing is.
 */
class ShareWithEscale : EscaleProvider() {
    override fun answer(context: Context, method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != "recent" && method != "search") return null
        // Not Sms.getDefaultSmsPackage, which gives null while Android has yet to put this app's rights in order
        val ready = context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_SMS) &&
            context.hasPermission(PERMISSION_READ_SMS) && !context.config.isAppPasswordProtectionOn
        val answer = Bundle().apply { putBoolean("ready", ready) }
        if (ready) {
            val conversations = context.conversationsDB.getNonArchived().sortedByDescending { it.date }
            val limit = extras?.getInt("limit", 5) ?: 5
            if (method == "recent") {
                answer.putInt("unread", conversations.count { !it.read })
                answer.found(conversations.take(limit).map { Found(it) })
            } else {
                answer.found(search(context, conversations, arg.orEmpty().trim(), limit))
            }
        }
        return answer
    }

    /** A conversation, or one [message] of it. */
    private class Found(val conversation: Conversation, val message: Long = -1, val text: String = conversation.snippet, val date: Int = conversation.date)

    private fun Bundle.found(found: List<Found>) {
        putLongArray("ids", found.map { it.conversation.threadId }.toLongArray())
        putLongArray("messages", found.map { it.message }.toLongArray())
        putStringArray("titles", found.map { it.conversation.title }.toTypedArray())
        putStringArray("texts", found.map { it.text.take(TEXT_LENGTH) }.toTypedArray())
        putLongArray("times", found.map { it.date * 1000L }.toLongArray())
        putIntArray("unreadCounts", found.map { if (it.conversation.read) 0 else it.conversation.unreadCount.coerceAtLeast(1) }.toIntArray())
        putBooleanArray("groups", found.map { it.conversation.isGroupConversation }.toBooleanArray())
        // Escale can open Android's pictures by itself; those of private contacts stay here
        putStringArray("photos", found.map { f -> f.conversation.photoUri.takeIf { it.startsWith(ContactsContract.AUTHORITY_URI.toString()) }.orEmpty() }.toTypedArray())
    }

    private fun search(context: Context, conversations: List<Conversation>, text: String, limit: Int): List<Found> {
        if (text.length < 2) return emptyList()
        val name = text.normalizeString()
        val digits = if (text.any { it.isLetter() }) "" else text.normalizePhoneNumber()
        val named = conversations.filter {
            it.title.normalizeString().contains(name, true) || digits.length > 2 && it.phoneNumber.normalizePhoneNumber().contains(digits)
        }.map { Found(it) }
        return (named + messages(context, conversations.associateBy { it.threadId }, text, limit)).take(limit)
    }

    /** Text messages come from Android, which has them all; multimedia ones from this app, which has read them before. */
    private fun messages(context: Context, conversations: Map<Long, Conversation>, text: String, limit: Int): List<Found> {
        val deleted = context.messagesDB.getAllRecycleBinMessages().mapTo(HashSet()) { it.id }
        val pattern = "%" + text.replace(Regex("[\\\\%_]")) { "\\" + it.value } + "%"
        val found = ArrayList<Found>()
        context.queryCursor(
            uri = Sms.CONTENT_URI,
            projection = arrayOf(Sms._ID, Sms.THREAD_ID, Sms.BODY, Sms.DATE),
            selection = "${Sms.BODY} LIKE ? ESCAPE '\\'",
            selectionArgs = arrayOf(pattern),
            sortOrder = "${Sms.DATE} DESC LIMIT ${limit + deleted.size + SPARE}",
        ) { cursor ->
            val conversation = conversations[cursor.getLongValue(Sms.THREAD_ID)] ?: return@queryCursor
            val id = cursor.getLongValue(Sms._ID)
            if (id !in deleted) found += Found(conversation, id, cursor.getStringValue(Sms.BODY).orEmpty(), (cursor.getLongValue(Sms.DATE) / 1000).toInt())
        }
        context.messagesDB.getMessagesWithText("%$text%").filter { it.isMMS && it.id !in deleted }.mapNotNullTo(found) { message ->
            conversations[message.threadId]?.let { Found(it, message.id, message.body, message.date) }
        }
        return found.sortedByDescending { it.date }
    }

    companion object {
        private const val TEXT_LENGTH = 200

        /** For messages found in blocked or archived conversations, which are then left out. */
        private const val SPARE = 50

        /** Has Escale ask again when this app's list changes; a message wakes the app, so none is missed. */
        fun follow(context: Context) = ensureBackgroundThread {
            context.getMessagesDB().invalidationTracker.addObserver(object : InvalidationTracker.Observer("conversations", "messages", "recycle_bin_messages") {
                override fun onInvalidated(tables: Set<String>) = changed(context)
            })
        }
    }
}

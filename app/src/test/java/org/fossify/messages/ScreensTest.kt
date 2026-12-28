// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossify.messages

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.os.Looper
import android.provider.Telephony.Sms
import android.telephony.SubscriptionManager
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.bumptech.glide.Glide
import com.bumptech.glide.GlideBuilder
import com.bumptech.glide.request.RequestOptions
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Duration
import org.fossify.commons.R as CommonsR
import org.fossify.commons.activities.ManageBlockedNumbersActivity
import org.fossify.commons.dialogs.ConfirmationDialog
import org.fossify.commons.models.PhoneNumber
import org.fossify.commons.models.SimpleContact
import org.fossify.messages.activities.ArchivedConversationsActivity
import org.fossify.messages.activities.ConversationDetailsActivity
import org.fossify.messages.activities.MainActivity
import org.fossify.messages.activities.ManageBlockedKeywordsActivity
import org.fossify.messages.activities.NewConversationActivity
import org.fossify.messages.activities.SettingsActivity
import org.fossify.messages.activities.SimpleActivity
import org.fossify.messages.activities.ThreadActivity
import org.fossify.messages.activities.VCardViewerActivity
import org.fossify.messages.adapters.AttachmentsAdapter
import org.fossify.messages.adapters.ThreadAdapter
import org.fossify.messages.dialogs.AddBlockedKeywordDialog
import org.fossify.messages.dialogs.ExportBlockedKeywordsDialog
import org.fossify.messages.dialogs.ExportMessagesDialog
import org.fossify.messages.dialogs.GroupMessageSendDialog
import org.fossify.messages.dialogs.MessageDetailsDialog
import org.fossify.messages.dialogs.RenameConversationDialog
import org.fossify.messages.dialogs.ScheduleMessageDialog
import org.fossify.messages.dialogs.SelectTextDialog
import org.fossify.messages.extensions.config
import org.fossify.messages.extensions.conversationsDB
import org.fossify.messages.extensions.messagesDB
import org.fossify.messages.extensions.saveSmsDraft
import org.fossify.messages.helpers.EXTRA_VCARD_URI
import org.fossify.messages.helpers.THREAD_ID
import org.fossify.messages.helpers.THREAD_TITLE
import org.fossify.messages.models.Attachment
import org.fossify.messages.models.AttachmentSelection
import org.fossify.messages.models.Conversation
import org.fossify.messages.models.Message
import org.fossify.messages.models.MessageAttachment
import org.fossify.messages.models.ThreadItem
import org.fossify.messages.models.ThreadItem.ThreadDateTime
import org.fossify.messages.models.ThreadItem.ThreadError
import org.fossify.messages.models.ThreadItem.ThreadSending
import org.joda.time.DateTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSubscriptionManager

/**
 * The conversations and the settings, drawn on the JVM in light and dark and with
 * Escale's square and round corners. `gradle :app:recordRoborazziDebug` redraws src/test/screenshots.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-xhdpi")
class ScreensTest(private val dark: Boolean, private val corner: Int) {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val name = (if (dark) "dark" else "light") + "_r$corner"

    @Before
    fun setUp() {
        if (dark) RuntimeEnvironment.setQualifiers("+night")
        shadowOf(context as Application).grantPermissions(
            Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS, Manifest.permission.READ_SMS,
            Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_PHONE_STATE, Manifest.permission.POST_NOTIFICATIONS,
        )
        SampleLook.use(context, corner)
        // Bitmaps in graphics memory do not exist here.
        Glide.init(context, GlideBuilder().setDefaultRequestOptions(RequestOptions().disallowHardwareConfig()))
        // Messages works only as the default SMS app; its list mirrors Android's message store.
        val roles = context.getSystemService(android.app.role.RoleManager::class.java)
        shadowOf(roles).addAvailableRole(android.app.role.RoleManager.ROLE_SMS)
        shadowOf(roles).addHeldRole(android.app.role.RoleManager.ROLE_SMS)
    }

    private val started = mutableListOf<ActivityController<out Activity>>()

    private fun start(activity: Class<out Activity>, intent: Intent = Intent(context, activity)): Activity =
        Robolectric.buildActivity(activity, intent).also { started += it }.setup().get()

    /** A screen left open would lay its list out again during the next test, and fail there. */
    @After
    fun close() = started.forEach { it.close() }

    private fun settle() = repeat(40) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)); Thread.sleep(60) }

    private fun shoot(file: String, activity: Activity) {
        settle()
        // Lists filled after the first layout need one more pass.
        activity.window.decorView.requestLayout()
        settle()
        // The lists fade their rows in; a picture taken at once would show none.
        fun still(v: android.view.View) {
            v.clearAnimation()
            if (v is android.view.ViewGroup) {
                v.layoutAnimation = null
                for (i in 0 until v.childCount) still(v.getChildAt(i))
            }
        }
        still(activity.window.decorView)
        activity.window.decorView.captureRoboImage("src/test/screenshots/${file}_$name.png")
    }

    /** With no message store the list shows its empty state. */
    @Test
    fun empty() = shoot("empty", start(MainActivity::class.java))

    private fun database(work: () -> Unit) = kotlin.concurrent.thread { work() }.join()

    /** The conversations: one pinned, one with a draft, a group and one not read. */
    private fun conversations(): Activity {
        SampleMessages.use()
        context.config.pinnedConversations = setOf("3")
        database { context.saveSmsDraft("What about Sunday then?", 2) }
        return start(MainActivity::class.java).also { settle() }
    }

    @Test
    fun main() = shoot("main", conversations())

    private fun Activity.row(list: Int, position: Int) = findViewById<RecyclerView>(list).layoutManager!!.findViewByPosition(position)!!

    @Test
    fun selection() {
        val activity = conversations()
        shoot("main", activity)
        activity.row(R.id.conversations_list, 1).performLongClick()
        settle()
        activity.row(R.id.conversations_list, 2).performClick()
        settle()
        assertEquals(listOf(false, true, true, false), (0..3).map { activity.row(R.id.conversations_list, it).isSelected })
        shoot("selection", activity)
    }

    /** A menu lies in a window of its own. */
    @Test
    fun menu() {
        val activity = conversations()
        activity.findViewById<Toolbar>(CommonsR.id.top_toolbar).showOverflowMenu()
        shootScreen("menu")
    }

    private fun search(words: String): Activity {
        database {
            context.messagesDB.insertMessages(
                message(101, "The photos are in the shared folder", bruno), message(102, "Which photos do you want printed?", ana), message(103, "Photos of the garden", null),
            )
        }
        return conversations().also {
            it.findViewById<EditText>(CommonsR.id.top_toolbar_search).apply { requestFocus(); setText(words) }
            settle()
        }
    }

    @Test
    fun search() = shoot("search", search("photo"))

    @Test
    fun searchNothing() = shoot("search_nothing", search("xyz"))

    @Test
    fun archive() {
        val now = (System.currentTimeMillis() / 1000).toInt()
        database {
            context.conversationsDB.insertOrUpdate(Conversation(21, "The tap no longer drips", now - 90_000, true, "Plumber", "", false, "+5535991230021", isArchived = true))
            context.conversationsDB.insertOrUpdate(Conversation(22, "See you all next year!", now - 900_000, true, "Beach house 2025", "", true, "+5535991230022", isArchived = true))
        }
        shoot("archive", start(ArchivedConversationsActivity::class.java))
    }

    @Test
    fun archiveEmpty() = shoot("archive_empty", start(ArchivedConversationsActivity::class.java))

    private fun thread(activity: Class<out Activity>): Activity {
        SampleMessages.use()
        val ana = Conversation(1, "Perfect", (System.currentTimeMillis() / 1000).toInt(), true, "Ana Lima", "", false, "+5535991230001")
        kotlin.concurrent.thread { context.conversationsDB.insertOrUpdate(ana) }.join()
        return start(activity, Intent(context, activity).putExtra(THREAD_ID, 1L).putExtra(THREAD_TITLE, "Ana Lima"))
    }

    private fun person(id: Int, name: String) = PhoneNumber("+553599123000$id", 0, "", "+553599123000$id").let {
        SimpleContact(id, id, name, "", arrayListOf(it), arrayListOf(), arrayListOf())
    }
    private val ana = person(1, "Ana Lima")
    private val bruno = person(2, "Bruno Costa")
    private val carla = person(3, "Carla Souza")

    /** Sent by [from], or by the user when null. */
    private fun message(
        id: Long, body: String, from: SimpleContact?, files: List<Attachment> = emptyList(),
        type: Int = if (from == null) Sms.MESSAGE_TYPE_SENT else Sms.MESSAGE_TYPE_INBOX, scheduled: Boolean = false,
    ) = Message(
        id, body, type, -1, arrayListOf(ana, bruno, carla), (System.currentTimeMillis() / 1000).toInt() - 5000 + id.toInt(), true, 6, files.isNotEmpty(),
        if (files.isEmpty()) null else MessageAttachment(id, body, ArrayList(files)), from?.phoneNumbers?.first()?.normalizedNumber.orEmpty(), from?.name.orEmpty(),
        "", 1, scheduled,
    )

    private fun file(name: String, bytes: ByteArray) = Uri.fromFile(File(context.cacheDir, name).apply { writeBytes(bytes) })

    private fun attachment(name: String, type: String, bytes: ByteArray) = Attachment(null, 1, file(name, bytes).toString(), type, 0, 0, name)

    /** A drawn landscape, in place of a photo. */
    private fun picture(): ByteArray {
        val bitmap = Bitmap.createBitmap(640, 400, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            fun paint(color: Long) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.toInt() }
            drawColor(0xFF9CC9E8.toInt())
            drawCircle(480f, 110f, 50f, paint(0xFFFFE08A))
            drawOval(-200f, 220f, 420f, 700f, paint(0xFF5E8F5C))
            drawOval(260f, 260f, 900f, 700f, paint(0xFF426E4B))
        }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private val card = """
        BEGIN:VCARD
        VERSION:3.0
        FN:Elisa Martins
        TEL;TYPE=CELL:+5535991230009
        TEL;TYPE=WORK:+553534710000
        EMAIL;TYPE=HOME:elisa@example.com
        ORG:Garden Street Bakery
        BDAY:1990-05-17
        NOTE:Orders before nine
        END:VCARD
    """.trimIndent().replace("\n", "\r\n")

    /** The group's conversation showing [items] in place of what is in the message store. */
    private fun group(vararg items: ThreadItem): Activity {
        SampleMessages.use()
        val group = Conversation(6, "", (System.currentTimeMillis() / 1000).toInt(), true, "Climbing on Saturdays", "", true, "+5535991230001")
        database { context.conversationsDB.insertOrUpdate(group) }
        val intent = Intent(context, ThreadActivity::class.java).putExtra(THREAD_ID, 6L).putExtra(THREAD_TITLE, "Climbing on Saturdays")
        val activity = start(ThreadActivity::class.java, intent)
        settle()
        (activity.findViewById<RecyclerView>(R.id.thread_messages_list).adapter as ThreadAdapter).updateMessages(items.toList(), items.lastIndex)
        settle()
        return activity
    }

    private fun day(minutesAgo: Int) = ThreadDateTime((System.currentTimeMillis() / 1000).toInt() - minutesAgo * 60, "1")

    private fun talk() = group(
        day(90), message(1, "Who brings the tent?", ana), message(2, "And the stove, mine is broken since last summer", ana), message(3, "I can take the tent", carla),
        message(4, "I have a stove", null), message(5, "It is small, but it boils water for all of us", null), message(6, "Great!", bruno),
        day(20), message(7, "Leaving at six then", null, type = Sms.MESSAGE_TYPE_FAILED), ThreadError(7, "Leaving at six then"),
        message(8, "Good morning! We are on the way", null, scheduled = true),
    )

    @Test
    fun groupConversation() = shoot("group", talk())

    @Test
    fun messageSelection() {
        val activity = talk()
        shoot("group", activity)
        activity.row(R.id.thread_messages_list, 2).performLongClick()
        settle()
        activity.row(R.id.thread_messages_list, 4).performClick()
        shoot("message_selection", activity)
    }

    @Test
    fun media() = shoot(
        "media",
        group(
            day(60), message(1, "The view from the top", ana, listOf(attachment("view.png", "image/png", picture()))),
            message(2, "", bruno, listOf(attachment("card.vcf", "text/x-vcard", card.toByteArray()))),
            message(3, "The route", null, listOf(attachment("route and parking.pdf", "application/pdf", ByteArray(48_000)))),
            message(4, "", null, listOf(attachment("song.mp3", "audio/mpeg", ByteArray(9_000)))), ThreadSending(4),
        ),
    )

    private fun twoSims() {
        val sims = listOf(1 to "Work", 2 to "Home").map { (id, name) ->
            ShadowSubscriptionManager.SubscriptionInfoBuilder.newBuilder().setId(id).setDisplayName(name).buildSubscriptionInfo()
        }
        shadowOf(context.getSystemService(SubscriptionManager::class.java)).setActiveSubscriptionInfoList(sims)
    }

    /** Everything the writing bar can hold: a time, files, a long text, its length and the SIM. */
    @Test
    fun writing() {
        twoSims()
        context.config.showCharacterCounter = true
        val files = listOf(file("view.png", picture()) to "image/png", file("list.pdf", ByteArray(4000)) to "application/pdf", file("card.vcf", card.toByteArray()) to "text/x-vcard")
        val activity = thread(ThreadActivity::class.java)
        settle()
        val adapter = AttachmentsAdapter(activity as ThreadActivity, activity.findViewById(R.id.thread_attachments_recyclerview), {}, {})
        activity.findViewById<RecyclerView>(R.id.thread_attachments_recyclerview).apply { this.adapter = adapter; visibility = View.VISIBLE }
        files.forEach { (uri, type) -> adapter.addAttachment(AttachmentSelection(uri.toString(), uri, type, uri.lastPathSegment!!, false)) }
        activity.findViewById<TextView>(R.id.scheduled_message_button).text = "28 December, 9:00 AM"
        activity.findViewById<View>(R.id.scheduled_message_holder).visibility = View.VISIBLE
        activity.findViewById<EditText>(R.id.thread_type_message).setText("Here is the list for the market. I can go by the bakery too, if you tell me before nine")
        // The picture fades in from its first frame on.
        settle()
        activity.window.decorView.draw(Canvas(Bitmap.createBitmap(800, 1600, Bitmap.Config.ARGB_8888)))
        shoot("writing", activity)
    }

    @Test
    fun people() {
        SampleMessages.use()
        val activity = group(message(1, "Who brings the tent?", ana))
        activity.findViewById<Toolbar>(R.id.thread_toolbar).menu.performIdentifierAction(R.id.manage_people, 0)
        activity.findViewById<EditText>(R.id.add_contact_or_number).setText("+55359912")
        shoot("people", activity)
    }

    /** Nobody can answer a sender whose name is not a number. */
    @Test
    fun shortCode() {
        val activity = thread(ThreadActivity::class.java)
        settle()
        activity.findViewById<View>(R.id.message_holder).visibility = View.GONE
        activity.findViewById<View>(R.id.short_code_holder).visibility = View.VISIBLE
        shoot("short_code", activity)
    }

    @Test
    fun conversation() = shoot("conversation", thread(ThreadActivity::class.java))

    @Test
    fun attachments() {
        val activity = thread(ThreadActivity::class.java)
        settle()
        activity.findViewById<android.view.View>(R.id.thread_add_attachment).performClick()
        shoot("attachments", activity)
    }

    @Test
    fun details() = shoot("details", thread(ConversationDetailsActivity::class.java))

    @Test
    fun groupDetails() {
        SampleMessages.use()
        val group = Conversation(6, "", 0, true, "Climbing on Saturdays", "", true, "+5535991230001")
        database { context.conversationsDB.insertOrUpdate(group) }
        context.config.addCustomNotificationsByThreadId(6)
        shoot("group_details", start(ConversationDetailsActivity::class.java, Intent(context, ConversationDetailsActivity::class.java).putExtra(THREAD_ID, 6L)))
    }

    private fun composing(): Activity {
        val activity = thread(NewConversationActivity::class.java)
        settle()
        val people = listOf("Ana Lima", "Bruno Costa", "Carla Souza", "Daniel Rocha", "Elisa Martins", "Felipe Alves", "Gabriela Dias").mapIndexed { i, n -> person(i + 1, n) }
        // The contacts come from several tables of Android's store; the screen is what matters here.
        NewConversationActivity::class.java.getDeclaredMethod("setupAdapter", ArrayList::class.java).apply { isAccessible = true }.invoke(activity, ArrayList(people))
        return activity
    }

    @Test
    fun compose() = shoot("compose", composing())

    @Test
    fun composeNobody() = shoot("compose_nobody", thread(NewConversationActivity::class.java))

    @Test
    fun sharedContact() {
        val uri = file("card.vcf", card.toByteArray())
        shoot("shared_contact", start(VCardViewerActivity::class.java, Intent(context, VCardViewerActivity::class.java).putExtra(EXTRA_VCARD_URI, uri)))
    }

    @Test
    fun keywords() {
        context.config.blockedKeywords = setOf("lottery", "you have won", "loan")
        shoot("keywords", start(ManageBlockedKeywordsActivity::class.java))
    }

    @Test
    fun noKeywords() = shoot("no_keywords", start(ManageBlockedKeywordsActivity::class.java))

    @Test
    fun blockedNumbers() {
        SampleMessages.use(SampleMessages.BLOCKED)
        shootBlocked("blocked_numbers")
    }

    /** Compose draws no second frame after the first test here, so the screen opens again with its list loaded. */
    private fun shootBlocked(file: String) {
        val activity = start(ManageBlockedNumbersActivity::class.java)
        settle()
        activity.recreate()
        shootScreen(file)
    }

    @Test
    fun noBlockedNumbers() = shootBlocked("no_blocked_numbers")

    /** A dialog lies in a window of its own, which only a picture of the whole screen has. */
    @OptIn(ExperimentalRoborazziApi::class)
    private fun shootScreen(file: String) {
        settle()
        captureScreenRoboImage("src/test/screenshots/${file}_$name.png")
    }

    private fun dialog(file: String, show: (SimpleActivity) -> Unit) {
        show(conversations() as SimpleActivity)
        shootScreen("dialog_$file")
    }

    @Test
    fun dialogSchedule() = dialog("schedule") { ScheduleMessageDialog(it, DateTime.now().plusDays(1).withTime(9, 0, 0, 0)) {} }

    @Test
    fun dialogKeyword() = dialog("keyword") { AddBlockedKeywordDialog(it, "lottery") {} }

    @Test
    fun dialogRename() = dialog("rename") { RenameConversationDialog(it, Conversation(6, "", 0, true, "Climbing on Saturdays", "", true, "")) {} }

    @Test
    fun dialogDetails() = dialog("details") { MessageDetailsDialog(it, message(1, "Who brings the tent?", ana)) }

    @Test
    fun dialogSelectText() = dialog("select_text") { SelectTextDialog(it, "See you at the market at ten? There is parking behind the bakery.") }

    @Test
    fun dialogExport() = dialog("export") { ExportMessagesDialog(it) {} }

    @Test
    fun dialogExportKeywords() = dialog("export_keywords") { ExportBlockedKeywordsDialog(it, "", true) {} }

    @Test
    fun dialogGroup() = dialog("group") { GroupMessageSendDialog(it, {}, {}) }

    @Test
    fun dialogDelete() = dialog("delete") { ConfirmationDialog(it, "Are you sure you want to delete 2 conversations?") {} }

    /** Android's largest text, with a long name. */
    @Test
    fun largeText() {
        RuntimeEnvironment.setFontScale(2f)
        SampleLook.use(context, corner)
        shoot("large_main", conversations())
        val long = person(9, "Maria Aparecida Fernanda Cavalcanti")
        shoot("large_group", group(day(9), message(1, "Who brings the tent?", long), message(2, "And the stove?", long), message(3, "I have a small one", null)))
        val details = Intent(context, ConversationDetailsActivity::class.java).putExtra(THREAD_ID, 6L)
        shoot("large_details", start(ConversationDetailsActivity::class.java, details))
        shoot("large_compose", composing())
    }

    @Test
    fun settings() = shoot("settings", start(SettingsActivity::class.java))

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0} corner={1}")
        fun cases() = listOf(arrayOf<Any>(false, 0), arrayOf<Any>(false, 24), arrayOf<Any>(true, 0), arrayOf<Any>(true, 24))
    }
}

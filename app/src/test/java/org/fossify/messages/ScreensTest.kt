// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossify.messages

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import org.fossify.messages.activities.ConversationDetailsActivity
import org.fossify.messages.activities.MainActivity
import org.fossify.messages.activities.NewConversationActivity
import org.fossify.messages.activities.SettingsActivity
import org.fossify.messages.activities.ThreadActivity
import org.fossify.messages.extensions.conversationsDB
import org.fossify.messages.helpers.THREAD_ID
import org.fossify.messages.helpers.THREAD_TITLE
import org.fossify.messages.models.Conversation
import org.junit.After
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

    private fun settle() = repeat(40) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)); Thread.sleep(60) }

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

    @Test
    fun main() = with(SampleMessages) { use(); shoot("main", start(MainActivity::class.java)) }

    private fun thread(activity: Class<out Activity>): Activity {
        SampleMessages.use()
        val ana = Conversation(1, "Perfect", (System.currentTimeMillis() / 1000).toInt(), true, "Ana Lima", "", false, "+5535991230001")
        kotlin.concurrent.thread { context.conversationsDB.insertOrUpdate(ana) }.join()
        return start(activity, Intent(context, activity).putExtra(THREAD_ID, 1L).putExtra(THREAD_TITLE, "Ana Lima"))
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
    fun compose() = shoot("compose", thread(NewConversationActivity::class.java))

    @Test
    fun settings() = shoot("settings", start(SettingsActivity::class.java))

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0} corner={1}")
        fun cases() = listOf(arrayOf<Any>(false, 0), arrayOf<Any>(false, 24), arrayOf<Any>(true, 0), arrayOf<Any>(true, 24))
    }
}

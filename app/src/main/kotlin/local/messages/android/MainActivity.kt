package local.messages.android

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import org.fossify.messages.activities.NewConversationActivity
import org.fossify.messages.activities.SplashActivity
import org.fossify.messages.activities.ThreadActivity
import org.fossify.messages.helpers.SEARCHED_MESSAGE_ID
import org.fossify.messages.helpers.THREAD_ID
import org.fossify.messages.helpers.THREAD_TITLE

/**
 * Where Escale opens the app, as in the others it works with: at the conversation in `id`, with its `title` and the
 * `message` to scroll to if there is one, at a new conversation, or at the start.
 */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getLongExtra("id", 0)
        startActivity(
            when {
                intent.action == ACTION_NEW -> Intent(this, NewConversationActivity::class.java)
                intent.action == ACTION_OPEN && id != 0L -> Intent(this, ThreadActivity::class.java)
                    .putExtra(THREAD_ID, id)
                    .putExtra(THREAD_TITLE, intent.getStringExtra("title"))
                    .putExtra(SEARCHED_MESSAGE_ID, intent.getLongExtra("message", -1))
                    // One already open shows its own conversation and would keep doing so
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                else -> Intent(this, SplashActivity::class.java)
            }
        )
        finish()
    }

    private companion object {
        const val ACTION_OPEN = "local.messages.action.OPEN"
        const val ACTION_NEW = "local.messages.action.NEW"
    }
}

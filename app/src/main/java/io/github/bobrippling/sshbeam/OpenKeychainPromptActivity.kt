package io.github.bobrippling.sshbeam

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.Bundle
import androidx.core.content.IntentCompat
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * An invisible trampoline that resolves an OpenKeychain
 * `RESULT_CODE_USER_INTERACTION_REQUIRED` `PendingIntent` on [resolve]'s
 * caller's behalf.
 *
 * This exists because that resolution (`startIntentSenderForResult`) needs
 * an `Activity`, but [OpenKeychainIdentity] signs challenges from a
 * background thread inside [BeamService], which has none of its own.
 */
class OpenKeychainPromptActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val pendingIntent =
            IntentCompat.getParcelableExtra(intent, EXTRA_PENDING_INTENT, PendingIntent::class.java)

        if (pendingIntent == null) {
            finishWith(null)
            return
        }

        try {
            @Suppress("DEPRECATION")
            startIntentSenderForResult(pendingIntent.intentSender, REQUEST_CODE, null, 0, 0, 0)
        } catch (e: IntentSender.SendIntentException) {
            e.printStackTrace()
            finishWith(null)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        finishWith(data)
    }

    private fun finishWith(result: Intent?) {
        pendingResult?.offer(result ?: NO_RESULT)
        finish()
    }

    companion object {
        private const val REQUEST_CODE = 1
        private const val EXTRA_PENDING_INTENT = "pending_intent"

        /** Sentinel for "resolved, but with no data", vs. a `null` poll() timeout. */
        private val NO_RESULT = Intent()

        @Volatile
        private var pendingResult: ArrayBlockingQueue<Intent>? = null

        /**
         * Launches [pendingIntent] and blocks (with a generous timeout, for
         * however long the user takes) until it's resolved, returning the
         * resulting [Intent]'s extras — or `null` if it was cancelled,
         * failed, or timed out.
         */
        @Synchronized
        fun resolve(context: Context, pendingIntent: PendingIntent): Intent? {
            val queue = ArrayBlockingQueue<Intent>(1)
            pendingResult = queue

            val intent = Intent(context, OpenKeychainPromptActivity::class.java)
                .putExtra(EXTRA_PENDING_INTENT, pendingIntent)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

            context.startActivity(intent)

            val result = try {
                queue.poll(2, TimeUnit.MINUTES)
            } finally {
                pendingResult = null
            }

            return if (result == null || result === NO_RESULT) null else result
        }
    }
}

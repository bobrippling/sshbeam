package io.github.bobrippling.sshbeam

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.content.IntentCompat
import org.openintents.ssh.authentication.ISshAuthenticationService
import org.openintents.ssh.authentication.SshAuthenticationApi
import org.openintents.ssh.authentication.SshAuthenticationConnection
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** OpenKeychain's own package name, so we can bind directly to it. */
const val OPENKEYCHAIN_PACKAGE = "org.sufficientlysecure.keychain"

class OpenKeychainUnavailableException :
    Exception("Couldn't reach OpenKeychain. Is it installed?")

/**
 * A short-lived, blocking connection to
 * [OpenKeychain](https://www.openkeychain.org/)'s SSH Authentication API.
 *
 * Every method here blocks the calling thread (binding a service, and the
 * underlying `ISshAuthenticationService.execute()` Binder call, are
 * synchronous as far as this class is concerned) — callers must run these
 * off the main thread. [close] once done.
 */
class OpenKeychainClient(context: Context) : AutoCloseable {
    private val context = context.applicationContext
    private val connection = SshAuthenticationConnection(this.context, OPENKEYCHAIN_PACKAGE)

    private fun connect(): SshAuthenticationApi {
        val latch = CountDownLatch(1)
        var failed = false

        val bound = connection.connect(object : SshAuthenticationConnection.OnBound {
            override fun onBound(sshAgent: ISshAuthenticationService) = latch.countDown()
            override fun onError() {
                failed = true
                latch.countDown()
            }
        })

        if (!bound || !latch.await(10, TimeUnit.SECONDS) || failed || !connection.isConnected) {
            throw OpenKeychainUnavailableException()
        }

        return SshAuthenticationApi(context, connection.service)
    }

    /**
     * Runs [intent] against OpenKeychain. If it comes back with
     * `RESULT_CODE_USER_INTERACTION_REQUIRED`, [resolveUserInteraction] is
     * called with the `PendingIntent` OpenKeychain wants resolved (e.g. to
     * let the user pick/approve a key); its result (or `null`, if it
     * couldn't be resolved) is merged back in and the request retried, a
     * handful of times at most.
     */
    fun execute(
        intent: Intent,
        resolveUserInteraction: (PendingIntent) -> Intent?
    ): Intent {
        val api = connect()
        var request = intent
        var result = api.executeApi(request)
        var attempts = 0

        while (
            result.getIntExtra(
                SshAuthenticationApi.EXTRA_RESULT_CODE,
                SshAuthenticationApi.RESULT_CODE_ERROR
            ) == SshAuthenticationApi.RESULT_CODE_USER_INTERACTION_REQUIRED &&
            attempts < 5
        ) {
            attempts++

            val pendingIntent = IntentCompat.getParcelableExtra(
                result, SshAuthenticationApi.EXTRA_PENDING_INTENT, PendingIntent::class.java
            ) ?: break

            val resolved = resolveUserInteraction(pendingIntent) ?: break
            request = Intent(intent).putExtras(resolved)
            result = api.executeApi(request)
        }

        return result
    }

    override fun close() {
        if (connection.isConnected) connection.disconnect()
    }
}

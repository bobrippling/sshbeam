package io.github.bobrippling.sshbeam

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Message
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.SftpProgressMonitor
import java.io.ByteArrayInputStream
import java.net.ConnectException
import java.net.UnknownHostException

/**
 * A manual, equivalent replacement for `android.app.IntentService`, which is
 * deprecated. This mirrors IntentService's own implementation: a single
 * dedicated background thread processes queued intents one at a time, and
 * the service stops itself once the queue drains.
 */
class BeamService : Service() {

    private lateinit var serviceLooper: Looper
    private lateinit var serviceHandler: ServiceHandler

    private inner class ServiceHandler(looper: Looper) : Handler(looper) {
        override fun handleMessage(msg: Message) {
            handleIntent(msg.obj as? Intent)
            stopSelf(msg.arg1)
        }
    }

    companion object {
        const val EXTRA_NAME = "io.github.bobrippling.sshbeam.Beam.FILENAME"
        const val EXTRA_DESTINATION = "io.github.bobrippling.sshbeam.Beam.DESTINATION"
        const val EXTRA_SERVER = "io.github.bobrippling.sshbeam.Beam.SERVER"
        const val EXTRA_AUTH = "io.github.bobrippling.sshbeam.Beam.AUTH"

        private const val CANCEL_ACTION = "io.github.bobrippling.sshbeam.CancelBeam"
        private const val CHANNEL_ID = "sshbeam_transfer"

        private const val NOTIF_ID = 1
    }

    @Volatile
    private var isRunning = true

    private val cancelIntent by lazy {
        PendingIntent.getBroadcast(
            this,
            0,
            Intent(CANCEL_ACTION),
            PendingIntent.FLAG_IMMUTABLE
        )
    }

    private inner class CancelIntentReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == CANCEL_ACTION) {
                isRunning = false
                startForeground(
                    NOTIF_ID,
                    finishedBuilder().setContentText("Cancelling...").build()
                )
            }
        }
    }

    private fun ongoingBuilder() = NotificationCompat.Builder(this, CHANNEL_ID)
        .setContentTitle("SSH Beam")
        .setContentText("Preparing transfer")
        .setSmallIcon(R.drawable.icon_ticker)
        .setProgress(1, 0, false)
        .setOngoing(true)
        .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelIntent)

    private fun finishedBuilder() = NotificationCompat.Builder(this, CHANNEL_ID)
        .setContentTitle("SSH Beam")
        .setContentText("Done")
        .setSmallIcon(R.drawable.icon_ticker)
        .setOngoing(false)

    private fun notificationManager() =
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    override fun onCreate() {
        super.onCreate()

        notificationManager().createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Transfers", NotificationManager.IMPORTANCE_LOW)
        )

        // Start in the foreground immediately: Android requires this to
        // happen within a few seconds of startForegroundService() being
        // called.
        startForeground(NOTIF_ID, ongoingBuilder().build())

        val thread = HandlerThread("IntentService[SSH Beam]")
        thread.start()

        serviceLooper = thread.looper
        serviceHandler = ServiceHandler(serviceLooper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val msg = serviceHandler.obtainMessage()
        msg.arg1 = startId
        msg.obj = intent
        serviceHandler.sendMessage(msg)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        serviceLooper.quit()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return

        val (inputStream, size) = intent.data?.let { uri ->
            uri.openInputStream(this) to uri.dataSize(this)
        } ?: run {
            val data = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty().toByteArray(Charsets.UTF_8)
            ByteArrayInputStream(data) to data.size.toLong()
        }

        if (inputStream == null) return

        val filename = intent.getStringExtra(EXTRA_NAME).orEmpty()
        val destination = intent.getStringExtra(EXTRA_DESTINATION).orEmpty()
        val server = IntentCompat.getParcelableExtra(intent, EXTRA_SERVER, SftpServer::class.java)!!
        val auth = IntentCompat.getParcelableExtra(intent, EXTRA_AUTH, SftpAuth::class.java)!!

        startForeground(
            NOTIF_ID,
            ongoingBuilder()
                .setContentTitle(filename)
                .setTicker("Starting transfer")
                .setContentText("Starting transfer")
                .build()
        )

        val cancelIntentReceiver = CancelIntentReceiver()
        val filter = IntentFilter(CANCEL_ACTION)
        ContextCompat.registerReceiver(
            this,
            cancelIntentReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        val session = server.createSession(auth, this)
        val monitor = Monitor(filename, size)

        try {
            session.connect()
            session.cd(destination)
            session.put(filename, inputStream, monitor)
        } catch (e: Throwable) {
            failWith(filename, e)
        } finally {
            session.disconnect()
            inputStream.close()
        }

        stopForeground(STOP_FOREGROUND_DETACH)
        unregisterReceiver(cancelIntentReceiver)
    }

    private fun failWith(filename: String, e: Throwable) {
        val root = e.rootCause

        // Friendlier text for the failures users are actually likely to
        // hit; anything else falls back to JSch/the JDK's own (terser, but
        // still meaningful) message rather than a generic "it broke". The
        // full exception is always in logcat too (e.printStackTrace()
        // below), so nothing is lost by not showing the raw message here.
        val message = when {
            e is JSchException && e.cause is ConnectException ->
                "Connection failed"

            e is JSchException && e.cause is UnknownHostException ->
                "Unknown host: ${e.cause?.message}"

            // Thrown by JSch's own IO.getByte() when the socket is closed
            // mid-protocol - typically the server hanging up because
            // authentication (e.g. an interactive OpenKeychain prompt)
            // took longer than its LoginGraceTime allows.
            root.message == "End of IO Stream Read" ->
                "Connection closed unexpectedly (the server may have timed out)"

            root.message?.startsWith("Auth fail") == true ->
                "Authentication rejected by the server"

            root.message?.startsWith("Auth cancel") == true ->
                "Authentication cancelled"

            else -> root.message ?: root.javaClass.simpleName
        }

        notificationManager().notify(
            NOTIF_ID,
            finishedBuilder()
                .setContentTitle(filename)
                .setTicker("Transfer failed")
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .build()
        )
        e.printStackTrace()
    }

    private inner class Monitor(private val filename: String, private val size: Long) :
        SftpProgressMonitor {

        private var startTime = 0L
        private var progress = 0L

        private val isComplete get() = progress == size

        override fun end() {
            val message = when {
                isComplete -> "Transfer complete!"
                isRunning -> "Transfer failed"
                else -> "Transfer cancelled"
            }

            notificationManager().notify(
                NOTIF_ID,
                finishedBuilder()
                    .setContentTitle(filename)
                    .setContentText(message)
                    .setTicker(message)
                    .build()
            )
        }

        override fun count(cnt: Long): Boolean {
            if (isRunning) {
                progress += cnt

                val elapsed = (System.currentTimeMillis() - startTime).toDouble() / 1000.0
                val speed = progress.toDouble() / elapsed
                val timeLeft = (size / speed - elapsed).toInt()

                val speedLabel = when {
                    speed < 1000.0 -> "${speed.toLong()} B/s"
                    speed < 1_000_000.0 -> "${(speed / 1000.0).toInt()}kB/s"
                    speed < 1_000_000_000.0 -> "${(speed / 1_000_000.0).toInt()}MB/s"
                    else -> "${(speed / 1_000_000_000.0).toInt()}GB/s"
                }

                val leftLabel = when {
                    timeLeft < 60 -> "$timeLeft seconds left ($speedLabel)"
                    timeLeft < 60 * 60 -> "${timeLeft / 60} minutes left ($speedLabel)"
                    timeLeft < 60 * 60 * 24 -> "${timeLeft / 60 / 60} hours left ($speedLabel)"
                    else -> "${timeLeft / 60 / 60 / 24} days left ($speedLabel)"
                }

                startForeground(
                    NOTIF_ID,
                    ongoingBuilder()
                        .setContentTitle(filename)
                        .setProgress(size.toInt(), progress.toInt(), false)
                        .setContentText(leftLabel)
                        .build()
                )
            }

            return isRunning
        }

        override fun init(op: Int, src: String?, dest: String?, max: Long) {
            progress = 0L
            startTime = System.currentTimeMillis()

            startForeground(
                NOTIF_ID,
                ongoingBuilder()
                    .setContentTitle(filename)
                    .setProgress(size.toInt(), progress.toInt(), false)
                    .setContentText("Connected")
                    .build()
            )
        }
    }
}

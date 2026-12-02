package io.github.bobrippling.sshbeam

import android.content.Context
import android.util.Log
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.KeyPair
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpException
import com.jcraft.jsch.SftpProgressMonitor
import java.io.File
import java.io.InputStream
import java.util.Properties

class FileExistsException(filename: String) : Exception("File already exists on the remote server")
class MissingParameterException(message: String) : Exception(message)

/**
 * Forwards JSch's own protocol-level logging (auth method negotiation,
 * preauth pubkey query results, etc.) to logcat under the "JSch" tag. This
 * is the only way to tell "the key isn't authorized on the server at all"
 * apart from "the key is authorized but something about the
 * signature/negotiation is wrong" — both surface identically as a generic
 * "Auth fail for methods '...'" to callers otherwise.
 *
 * Only WARN/ERROR go to logcat in release builds: JSch's DEBUG/INFO levels
 * log every single step of algorithm negotiation (cipher/kex/mac/signature
 * proposals, each preauth query, ...) on *every* connection, which is far
 * too noisy for normal use. Debug builds keep the full trace, since it's
 * what actually diagnosed the last two bugs here.
 */
private object AndroidJSchLogger : com.jcraft.jsch.Logger {
    override fun isEnabled(level: Int) =
        BuildConfig.DEBUG || level >= com.jcraft.jsch.Logger.WARN

    override fun log(level: Int, message: String?) {
        when (level) {
            com.jcraft.jsch.Logger.DEBUG -> Log.d("JSch", message.orEmpty())
            com.jcraft.jsch.Logger.INFO -> Log.i("JSch", message.orEmpty())
            com.jcraft.jsch.Logger.WARN -> Log.w("JSch", message.orEmpty())
            else -> Log.e("JSch", message.orEmpty())
        }
    }
}

class SftpSession(private val session: Session) {
    private var channel: ChannelSftp? = null

    init {
        JSch.setLogger(AndroidJSchLogger)

        val config = Properties()
        config.setProperty("StrictHostKeyChecking", "no")
        session.setConfig(config)
    }

    fun connect() {
        session.connect()
        val chan = session.openChannel("sftp") as ChannelSftp
        chan.connect()
        channel = chan
    }

    fun disconnect() {
        session.disconnect()
        channel?.disconnect()
        channel = null
    }

    fun cd(dir: String) {
        channel?.cd(dir)
    }

    fun put(name: String, inputStream: InputStream, monitor: SftpProgressMonitor) {
        val chan = channel ?: throw IllegalStateException("Not connected")

        val exists = try {
            chan.lstat(name)
            true
        } catch (e: SftpException) {
            if (e.id == ChannelSftp.SSH_FX_NO_SUCH_FILE) false else throw e
        }

        if (exists) throw FileExistsException(name)

        chan.put(inputStream, name, monitor)
    }
}

val SftpKey.privateKey: String get() = privateKeyFile.readText()
val SftpKey.publicKey: String get() = publicKeyFile.readText()

fun SftpServer.canonicalName(): String {
    if (server.isEmpty() || username.isEmpty()) {
        throw MissingParameterException("Please configure your server address and username!")
    }
    return "$username@$server:$port"
}

fun SftpServer.createSession(auth: SftpAuth, context: Context) =
    SftpSession(auth.createSession(this, context))

fun SftpServer.generatedKey(context: Context): SftpKey? {
    val filename = canonicalName()
    val privateKeyFile = File(context.filesDir, filename)
    val publicKeyFile = File(context.filesDir, "$filename.pub")
    return if (privateKeyFile.exists() && publicKeyFile.exists()) {
        SftpKey(privateKeyFile, publicKeyFile)
    } else {
        null
    }
}

fun SftpServer.createKey(context: Context): SftpKey {
    val filename = canonicalName()

    // Generate an RSA key pair (not DSA: ssh-dss has been rejected by
    // OpenSSH by default since ~2015, so a DSA key would be useless against
    // any modern server).
    val key = KeyPair.genKeyPair(JSch(), KeyPair.RSA, 2048)

    context.openFileOutput(filename, Context.MODE_PRIVATE).use { key.writePrivateKey(it) }
    context.openFileOutput("$filename.pub", Context.MODE_PRIVATE).use {
        key.writePublicKey(it, "sshbeam@android")
    }

    return generatedKey(context)!!
}

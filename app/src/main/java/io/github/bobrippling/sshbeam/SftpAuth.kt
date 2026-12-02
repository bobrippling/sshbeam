package io.github.bobrippling.sshbeam

import android.content.Context
import android.os.Parcelable
import com.jcraft.jsch.Session
import com.jcraft.jsch.UserInfo

/**
 * Something that can authenticate an SFTP session: a password
 * ([SftpPassword]), a locally-generated key pair ([SftpKey]), or a key held
 * in [OpenKeychain][OpenKeychainAuth].
 */
abstract class SftpAuth : Parcelable, UserInfo {
    /**
     * [context] is only used by [OpenKeychainAuth] (to bind OpenKeychain's
     * service); the other implementations ignore it.
     */
    abstract fun createSession(server: SftpServer, context: Context): Session
}

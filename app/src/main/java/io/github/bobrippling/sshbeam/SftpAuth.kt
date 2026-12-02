package io.github.bobrippling.sshbeam

import android.os.Parcelable
import com.jcraft.jsch.Session
import com.jcraft.jsch.UserInfo

/**
 * Something that can authenticate an SFTP session: either a password
 * ([SftpPassword]) or a generated key pair ([SftpKey]).
 */
abstract class SftpAuth : Parcelable, UserInfo {
    abstract fun createSession(server: SftpServer): Session
}

package io.github.bobrippling.sshbeam

import android.content.Context
import android.os.Parcel
import android.os.Parcelable
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session

/**
 * Authenticates using a key held in OpenKeychain, identified by [keyId]
 * (an opaque identifier from OpenKeychain's own `ACTION_SELECT_KEY`).
 * [keyDescription] is only for display (e.g. in preferences).
 */
class SftpOpenKeychainAuth(
    val keyId: String,
    val keyDescription: String
) : SftpAuth() {

    private constructor(parcel: Parcel) : this(parcel.readString()!!, parcel.readString()!!)

    override fun describeContents() = 0

    override fun writeToParcel(out: Parcel, flags: Int) {
        out.writeString(keyId)
        out.writeString(keyDescription)
    }

    override fun getPassphrase(): String? = null

    override fun getPassword(): String? = null

    override fun promptPassphrase(message: String?) = false

    override fun promptPassword(message: String?) = false

    override fun promptYesNo(message: String?) = true

    override fun showMessage(message: String?) {}

    override fun createSession(server: SftpServer, context: Context): Session {
        android.util.Log.i("SSH Beam", "Creating SFTP session (openkeychain)")

        val jsch = JSch()
        val identity = OpenKeychainIdentity(context.applicationContext, keyId)
        jsch.addIdentity(identity, null)

        return jsch.getSession(server.username, server.server, server.port)
    }

    companion object CREATOR : Parcelable.Creator<SftpOpenKeychainAuth> {
        override fun createFromParcel(parcel: Parcel) = SftpOpenKeychainAuth(parcel)
        override fun newArray(size: Int): Array<SftpOpenKeychainAuth?> = arrayOfNulls(size)
    }
}

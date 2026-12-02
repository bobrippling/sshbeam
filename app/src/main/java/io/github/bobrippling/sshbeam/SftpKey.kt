package io.github.bobrippling.sshbeam

import android.content.Context
import android.os.Parcel
import android.os.Parcelable
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import java.io.File

class SftpKey(
    val privateKeyFile: File,
    val publicKeyFile: File
) : SftpAuth() {

    private constructor(parcel: Parcel) : this(
        File(parcel.readString()!!),
        File(parcel.readString()!!)
    )

    override fun describeContents() = 0

    override fun writeToParcel(out: Parcel, flags: Int) {
        out.writeString(privateKeyFile.absolutePath)
        out.writeString(publicKeyFile.absolutePath)
    }

    override fun getPassphrase(): String? = null

    override fun getPassword(): String? = null

    fun setPassword(passwd: String?) {}

    override fun promptPassphrase(message: String?) = false

    override fun promptPassword(message: String?) = false

    override fun promptYesNo(message: String?) = true

    override fun showMessage(message: String?) {}

    override fun createSession(server: SftpServer, context: Context): Session {
        android.util.Log.i("SSH Beam", "Creating SFTP session (public_key)")

        val jsch = JSch()
        jsch.addIdentity(privateKeyFile.absolutePath, publicKeyFile.absolutePath)

        return jsch.getSession(server.username, server.server, server.port)
    }

    companion object CREATOR : Parcelable.Creator<SftpKey> {
        override fun createFromParcel(parcel: Parcel) = SftpKey(parcel)
        override fun newArray(size: Int): Array<SftpKey?> = arrayOfNulls(size)
    }
}

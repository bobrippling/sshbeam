package io.github.bobrippling.sshbeam

import android.content.Context
import android.os.Parcel
import android.os.Parcelable
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session

class SftpPassword(private var password: String?) : SftpAuth() {

    private constructor(parcel: Parcel) : this(parcel.readString())

    override fun describeContents() = 0

    override fun writeToParcel(out: Parcel, flags: Int) {
        out.writeString(password)
    }

    override fun getPassphrase(): String? = null

    override fun getPassword(): String? = password

    fun setPassword(passwd: String?) {
        password = passwd
    }

    override fun promptPassphrase(message: String?) = false

    override fun promptPassword(message: String?) = true

    override fun promptYesNo(message: String?) = true

    override fun showMessage(message: String?) {}

    override fun createSession(server: SftpServer, context: Context): Session {
        android.util.Log.i("SSH Beam", "Creating SFTP session (password)")

        val jsch = JSch()
        val session = jsch.getSession(server.username, server.server, server.port)
        session.setUserInfo(this)
        return session
    }

    companion object CREATOR : Parcelable.Creator<SftpPassword> {
        override fun createFromParcel(parcel: Parcel) = SftpPassword(parcel)
        override fun newArray(size: Int): Array<SftpPassword?> = arrayOfNulls(size)
    }
}

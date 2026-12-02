package io.github.bobrippling.sshbeam

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class SftpServer(
    val server: String,
    val port: Int,
    val username: String
) : Parcelable

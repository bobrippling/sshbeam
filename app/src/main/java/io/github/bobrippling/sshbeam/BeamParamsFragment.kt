package io.github.bobrippling.sshbeam

import android.os.Bundle
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.PreferenceFragmentCompat

class BeamParamsFragment : PreferenceFragmentCompat() {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.params, rootKey)
    }

    override fun onResume() {
        super.onResume()
        setupPreferences()
    }

    private fun getTextValue(key: String): String =
        findPreference<EditTextPreference>(key)?.text.orEmpty()

    private fun setTextValue(key: String, value: String) {
        findPreference<EditTextPreference>(key)?.text = value
    }

    private fun getListValue(key: String): String =
        findPreference<ListPreference>(key)?.value.orEmpty()

    val authMethod: String get() = getListValue("ssh_auth_method")

    fun auth(context: android.content.Context): SftpAuth = when (authMethod) {
        "password" -> SftpPassword(getTextValue("ssh_auth_password"))
        "public_key" -> server.generatedKey(context)
            ?: throw IllegalStateException("No key has been generated yet")
        else -> throw IllegalStateException("Ooops, wrong auth_method")
    }

    val server: SftpServer
        get() = SftpServer(
            getTextValue("ssh_server_address"),
            getTextValue("ssh_server_port").toIntOrNull() ?: 0,
            getTextValue("ssh_auth_username")
        )

    val destination: String get() = getTextValue("ssh_transfer_destination")

    var filename: String
        get() = getTextValue("ssh_transfer_filename")
        set(value) = setTextValue("ssh_transfer_filename", value)

    private fun enablePasswordPref(enabled: Boolean) {
        findPreference<androidx.preference.Preference>("ssh_auth_password")?.isEnabled = enabled
    }

    fun setupPreferences() {
        when (authMethod) {
            "public_key" -> enablePasswordPref(false)
            "password" -> enablePasswordPref(true)
            else -> throw IllegalStateException("Ooops, wrong auth_method")
        }
    }
}

package io.github.bobrippling.sshbeam

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import org.openintents.ssh.authentication.SshAuthenticationApi

class BeamParamsFragment : PreferenceFragmentCompat() {

    companion object {
        private const val OPENKEYCHAIN_KEY_ID = "ssh_auth_openkeychain_key_id"
        private const val OPENKEYCHAIN_KEY_DESCRIPTION = "ssh_auth_openkeychain_key_description"
        private const val OPENKEYCHAIN_SELECT_PREF = "ssh_auth_openkeychain_select"
        private const val NO_KEY_SELECTED = "No key selected"
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.params, rootKey)

        findPreference<Preference>(OPENKEYCHAIN_SELECT_PREF)?.setOnPreferenceClickListener {
            selectOpenKeychainKey()
            true
        }
    }

    override fun onResume() {
        super.onResume()
        setupPreferences()
        updateOpenKeychainSummary()
    }

    private fun getTextValue(key: String): String =
        findPreference<EditTextPreference>(key)?.text.orEmpty()

    private fun setTextValue(key: String, value: String) {
        findPreference<EditTextPreference>(key)?.text = value
    }

    private fun getListValue(key: String): String =
        findPreference<ListPreference>(key)?.value.orEmpty()

    private fun getStringPref(key: String): String? =
        preferenceManager.sharedPreferences?.getString(key, null)

    val authMethod: String get() = getListValue("ssh_auth_method")

    val openKeychainKeyId: String? get() = getStringPref(OPENKEYCHAIN_KEY_ID)

    fun auth(context: Context): SftpAuth = when (authMethod) {
        "password" -> SftpPassword(getTextValue("ssh_auth_password"))
        "public_key" -> server.generatedKey(context)
            ?: throw IllegalStateException("No key has been generated yet")
        "openkeychain" -> {
            val keyId = openKeychainKeyId
                ?: throw IllegalStateException("No OpenKeychain key has been selected yet")
            SftpOpenKeychainAuth(keyId, getStringPref(OPENKEYCHAIN_KEY_DESCRIPTION) ?: keyId)
        }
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
        findPreference<Preference>("ssh_auth_password")?.isEnabled = enabled
    }

    private fun enableOpenKeychainPref(enabled: Boolean) {
        findPreference<Preference>(OPENKEYCHAIN_SELECT_PREF)?.isEnabled = enabled
    }

    fun setupPreferences() {
        when (authMethod) {
            "public_key" -> {
                enablePasswordPref(false)
                enableOpenKeychainPref(false)
            }
            "password" -> {
                enablePasswordPref(true)
                enableOpenKeychainPref(false)
            }
            "openkeychain" -> {
                enablePasswordPref(false)
                enableOpenKeychainPref(true)
            }
            else -> throw IllegalStateException("Ooops, wrong auth_method")
        }
    }

    private fun updateOpenKeychainSummary() {
        findPreference<Preference>(OPENKEYCHAIN_SELECT_PREF)?.summary =
            getStringPref(OPENKEYCHAIN_KEY_DESCRIPTION) ?: NO_KEY_SELECTED
    }

    /**
     * Runs OpenKeychain's key picker (`ACTION_SELECT_KEY`) on a background
     * thread, storing the chosen key's id/description in this fragment's
     * preferences on success.
     */
    private fun selectOpenKeychainKey() {
        val context = requireContext().applicationContext
        val mainHandler = Handler(Looper.getMainLooper())

        Thread {
            try {
                OpenKeychainClient(context).use { client ->
                    val result = client.execute(Intent(SshAuthenticationApi.ACTION_SELECT_KEY)) { pendingIntent ->
                        OpenKeychainPromptActivity.resolve(context, pendingIntent)
                    }

                    val success = result.getIntExtra(
                        SshAuthenticationApi.EXTRA_RESULT_CODE,
                        SshAuthenticationApi.RESULT_CODE_ERROR
                    ) == SshAuthenticationApi.RESULT_CODE_SUCCESS

                    val keyId = result.getStringExtra(SshAuthenticationApi.EXTRA_KEY_ID)

                    if (success && keyId != null) {
                        val description =
                            result.getStringExtra(SshAuthenticationApi.EXTRA_KEY_DESCRIPTION) ?: keyId

                        preferenceManager.sharedPreferences?.edit()
                            ?.putString(OPENKEYCHAIN_KEY_ID, keyId)
                            ?.putString(OPENKEYCHAIN_KEY_DESCRIPTION, description)
                            ?.apply()

                        // OpenKeychain has a long-standing, still-open bug where it
                        // signs incorrectly for ed25519 keys specifically (the key is
                        // recognized fine, but every signature is then rejected by the
                        // server): https://github.com/open-keychain/open-keychain/issues/2686
                        // RSA keys are unaffected. Warn up front rather than let
                        // someone rediscover this via a failed transfer.
                        val publicKeyLine = client.execute(
                            Intent(SshAuthenticationApi.ACTION_GET_SSH_PUBLIC_KEY)
                                .putExtra(SshAuthenticationApi.EXTRA_KEY_ID, keyId)
                        ) { pendingIntent -> OpenKeychainPromptActivity.resolve(context, pendingIntent) }
                            .getStringExtra(SshAuthenticationApi.EXTRA_SSH_PUBLIC_KEY)

                        val isEd25519 = publicKeyLine?.trim()?.startsWith("ssh-ed25519") == true

                        mainHandler.post {
                            updateOpenKeychainSummary()
                            if (isEd25519) {
                                Toast.makeText(
                                    context,
                                    "Warning: OpenKeychain has a known bug signing with " +
                                        "Ed25519 keys (transfers will fail with " +
                                        "\"Authentication rejected\" - see open-keychain/" +
                                        "open-keychain#2686). Use an RSA key instead for now.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    } else {
                        mainHandler.post {
                            Toast.makeText(context, "No key was selected", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                mainHandler.post {
                    Toast.makeText(context, e.message, Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }
}

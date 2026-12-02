package io.github.bobrippling.sshbeam

import android.Manifest
import android.app.ProgressDialog
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import io.github.bobrippling.sshbeam.databinding.MainBinding
import org.openintents.ssh.authentication.SshAuthenticationApi

class MainActivity : AppCompatActivity(), SharedPreferences.OnSharedPreferenceChangeListener {

    private lateinit var binding: MainBinding

    private val requestNotificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* no-op: transfer works either way, it just won't show a notification */ }

    private fun beamParams() =
        supportFragmentManager.findFragmentById(R.id.params) as BeamParamsFragment

    /**
     * Whether we were launched to share something (`ACTION_SEND`), as
     * opposed to being opened directly from the launcher just to view/edit
     * the configuration.
     */
    private val isShareIntent: Boolean get() = intent.action == Intent.ACTION_SEND

    private val uri: Uri?
        get() = intent.data
            ?: IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)

    private val text: String? get() = intent.getStringExtra(Intent.EXTRA_TEXT)
    private val subject: String? get() = intent.getStringExtra(Intent.EXTRA_SUBJECT)
    private val mimeType: String? get() = intent.type

    private fun generateKey(onSuccess: (SftpKey) -> Unit) {
        val params = beamParams()
        val existing = params.server.generatedKey(this)
        if (existing != null) {
            onSuccess(existing)
            return
        }

        @Suppress("DEPRECATION")
        val dialog = ProgressDialog.show(this, "SSH Beam", "Generating key...", true)
        val mainHandler = Handler(Looper.getMainLooper())

        Thread {
            try {
                val key = params.server.createKey(this)
                mainHandler.post {
                    dialog.dismiss()
                    onSuccess(key)
                }
            } catch (e: Exception) {
                e.printStackTrace()
                mainHandler.post {
                    dialog.dismiss()
                    Toast.makeText(this, e.message, Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = MainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        if (savedInstanceState == null) {
            supportFragmentManager
                .beginTransaction()
                .add(R.id.params, BeamParamsFragment(), "beam_params")
                .commit()
        }

        binding.cancel.setOnClickListener { finish() }

        binding.send.setOnClickListener {
            val params = beamParams()
            when {
                params.server.server.isEmpty() -> toast("Server address is required")
                params.server.username.isEmpty() -> toast("User name is required")
                params.server.port == 0 -> toast("Invalid port")
                params.filename.isEmpty() -> toast("Filename is required")
                params.authMethod == "public_key" -> generateKey { createTransferIntent() }
                else -> createTransferIntent()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)

        // MainActivity is both the launcher activity and the share target:
        // if the app is already resident, Android reuses this instance and
        // delivers the new intent here instead of via onCreate(), so
        // getIntent() must be updated or we'd keep acting on the stale one
        // (e.g. still think we have nothing to share).
        setIntent(intent)
    }

    override fun onResume() {
        super.onResume()

        beamParams().preferenceManager.sharedPreferences
            ?.registerOnSharedPreferenceChangeListener(this)

        // The Cancel/Send bar only makes sense when we're actually sharing
        // something; when opened directly from the launcher, this is just
        // the configuration screen. Re-evaluated on every resume (not just
        // onCreate) since onNewIntent can change which of those this is.
        binding.actions.visibility = if (isShareIntent) View.VISIBLE else View.GONE

        // Opened directly from the launcher: just show the configuration,
        // there's nothing being shared to validate.
        if (!isShareIntent) return

        if (uri == null && text == null) {
            toast("Nothing to share")
            finish()
            return
        }

        if (uri?.isAvailable(this) == false) {
            toast("Unable to share")
            finish()
            return
        }

        beamParams().filename =
            uri?.dataName(this) ?: createFilename(mimeType, text, subject)
    }

    override fun onPause() {
        super.onPause()
        beamParams().preferenceManager.sharedPreferences
            ?.unregisterOnSharedPreferenceChangeListener(this)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.beam_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.ui_sharekey -> {
                val params = beamParams()
                when {
                    params.authMethod == "openkeychain" -> shareOpenKeychainPublicKey()
                    params.server.server.isEmpty() -> toast("Server address is required")
                    params.server.username.isEmpty() -> toast("User name is required")
                    params.server.port == 0 -> toast("Invalid port")
                    else -> generateKey { key ->
                        val intent = Intent(Intent.ACTION_SEND)
                        intent.putExtra(Intent.EXTRA_TEXT, key.publicKey)
                        intent.type = "text/plain"
                        startActivity(intent)
                    }
                }
            }

            R.id.ui_help -> startActivity(Intent(this, HelpActivity::class.java))
        }

        return true
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) {
        if (key == "ssh_auth_method") beamParams().setupPreferences()
    }

    private fun createTransferIntent() {
        val params = beamParams()

        val intent = Intent(this, BeamService::class.java)
        intent.putExtra(BeamService.EXTRA_NAME, params.filename)
        intent.putExtra(BeamService.EXTRA_DESTINATION, params.destination)
        intent.putExtra(BeamService.EXTRA_SERVER, params.server)
        intent.putExtra(BeamService.EXTRA_AUTH, params.auth(this))

        val currentUri = uri
        if (currentUri != null) {
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            intent.setDataAndType(currentUri, mimeType)
        } else {
            intent.putExtra(Intent.EXTRA_TEXT, text)
        }

        ContextCompat.startForegroundService(this, intent)
        finish()
    }

    /**
     * Shares the SSH public key of whichever key is currently selected in
     * OpenKeychain, fetched via its SSH Authentication API rather than one
     * generated locally (there is none, in this auth mode).
     */
    private fun shareOpenKeychainPublicKey() {
        val keyId = beamParams().openKeychainKeyId
        if (keyId == null) {
            toast("No OpenKeychain key selected")
            return
        }

        val context = applicationContext
        val mainHandler = Handler(Looper.getMainLooper())

        Thread {
            try {
                OpenKeychainClient(context).use { client ->
                    val intent = Intent(SshAuthenticationApi.ACTION_GET_SSH_PUBLIC_KEY)
                        .putExtra(SshAuthenticationApi.EXTRA_KEY_ID, keyId)

                    val result = client.execute(intent) { pendingIntent ->
                        OpenKeychainPromptActivity.resolve(context, pendingIntent)
                    }

                    val publicKey = result.getStringExtra(SshAuthenticationApi.EXTRA_SSH_PUBLIC_KEY)

                    mainHandler.post {
                        if (publicKey != null) {
                            val shareIntent = Intent(Intent.ACTION_SEND)
                            shareIntent.putExtra(Intent.EXTRA_TEXT, publicKey)
                            shareIntent.type = "text/plain"
                            startActivity(shareIntent)
                        } else {
                            toast("Couldn't retrieve the public key from OpenKeychain")
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                mainHandler.post { toast(e.message ?: "OpenKeychain error") }
            }
        }.start()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}

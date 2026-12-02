package io.github.bobrippling.sshbeam

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Base64
import com.jcraft.jsch.Identity
import org.openintents.ssh.authentication.SshAuthenticationApi

/**
 * A JSch [Identity] backed by a key held in OpenKeychain: the private key
 * material never leaves OpenKeychain, SSH Beam only ever receives the
 * signatures it produces.
 */
class OpenKeychainIdentity(
    private val context: Context,
    private val keyId: String
) : Identity {

    private var publicKeyBlob: ByteArray? = null
    private var algName: String = "ssh-rsa"

    private fun resolveUserInteraction(pendingIntent: PendingIntent) =
        OpenKeychainPromptActivity.resolve(context, pendingIntent)

    override fun setPassphrase(passphrase: ByteArray?) = true

    override fun getPublicKeyBlob(): ByteArray? {
        publicKeyBlob?.let { return it }

        OpenKeychainClient(context).use { client ->
            val intent = Intent(SshAuthenticationApi.ACTION_GET_SSH_PUBLIC_KEY)
                .putExtra(SshAuthenticationApi.EXTRA_KEY_ID, keyId)

            val result = client.execute(intent, ::resolveUserInteraction)
            val line = result.getStringExtra(SshAuthenticationApi.EXTRA_SSH_PUBLIC_KEY) ?: return null

            // "<algorithm> <base64-blob> [comment]"
            val parts = line.trim().split(Regex("\\s+"), limit = 3)
            if (parts.size < 2) return null

            algName = parts[0]
            val blob = Base64.decode(parts[1], Base64.DEFAULT)
            publicKeyBlob = blob
            return blob
        }
    }

    override fun getSignature(data: ByteArray): ByteArray? = getSignature(data, algName)

    override fun getSignature(data: ByteArray, alg: String): ByteArray? {
        val hashAlgorithm = hashAlgorithmFor(alg) ?: return null

        OpenKeychainClient(context).use { client ->
            val intent = Intent(SshAuthenticationApi.ACTION_SIGN)
                .putExtra(SshAuthenticationApi.EXTRA_KEY_ID, keyId)
                .putExtra(SshAuthenticationApi.EXTRA_CHALLENGE, data)
                .putExtra(SshAuthenticationApi.EXTRA_HASH_ALGORITHM, hashAlgorithm)

            val result = client.execute(intent, ::resolveUserInteraction)
            return result.getByteArrayExtra(SshAuthenticationApi.EXTRA_SIGNATURE)
        }
    }

    /**
     * JSch calls this *before* [getPublicKeyBlob] to decide which signature
     * algorithms this identity is even a candidate for, so it must trigger
     * the same OpenKeychain round trip eagerly rather than relying on the
     * [algName] default.
     */
    override fun getAlgName(): String {
        getPublicKeyBlob()
        return algName
    }

    override fun getName() = "openkeychain:$keyId"

    override fun isEncrypted() = false

    override fun clear() {}

    companion object {
        /**
         * Maps a JSch-negotiated SSH signature algorithm name to the hash
         * algorithm OpenKeychain's `ACTION_SIGN` expects. `null` means "not
         * supported".
         */
        private fun hashAlgorithmFor(alg: String): Int? = when (alg) {
            "ssh-rsa" -> SshAuthenticationApi.SHA1
            "rsa-sha2-256" -> SshAuthenticationApi.SHA256
            "rsa-sha2-512" -> SshAuthenticationApi.SHA512
            "ecdsa-sha2-nistp256" -> SshAuthenticationApi.SHA256
            "ecdsa-sha2-nistp384" -> SshAuthenticationApi.SHA384
            "ecdsa-sha2-nistp521" -> SshAuthenticationApi.SHA512
            // Ignored by OpenKeychain for EdDSA (PureEdDSA hashes internally); any value does.
            "ssh-ed25519" -> SshAuthenticationApi.SHA512
            else -> null
        }
    }
}

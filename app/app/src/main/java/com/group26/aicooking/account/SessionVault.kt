package com.group26.aicooking.account

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Serializable internal data class VaultContents(val session: AccountSession? = null, val revocations: List<String> = emptyList(),
    val pendingPreferenceSetup: Set<String> = emptySet()) {
    override fun toString() = "VaultContents(<redacted>)"
}

/** Only encrypted session/revocation tokens are persisted. Passwords never enter this class. */
internal class SessionVault(context: Context, name: String = "account-session") {
    private val preferences = context.getSharedPreferences(name, Context.MODE_PRIVATE)
    private val alias = "group26-$name-v1"
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    @Synchronized fun read(): VaultContents {
        val encoded = preferences.getString("encrypted", null) ?: return VaultContents()
        return try {
            val bytes = Base64.decode(encoded, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            accountJson.decodeFromString<VaultContents>(cipher.doFinal(bytes.copyOfRange(12, bytes.size)).decodeToString())
        } catch (_: Exception) {
            // A missing/invalid key means no authenticated session, never a guest bypass.
            check(preferences.edit().remove("encrypted").commit())
            VaultContents()
        }
    }
    @Synchronized fun write(contents: VaultContents) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.iv + cipher.doFinal(accountJson.encodeToString(contents).toByteArray())
        check(preferences.edit().putString("encrypted", Base64.encodeToString(encrypted, Base64.NO_WRAP)).commit())
    }
}

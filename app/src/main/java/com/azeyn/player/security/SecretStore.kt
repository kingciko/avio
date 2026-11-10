package com.azeyn.player.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SecretStoreException(message: String, cause: Throwable? = null) : GeneralSecurityException(message, cause)

/** AES-256-GCM encryption backed by a non-exportable Android Keystore key. */
class SecretStore {
    private val alias = "azeyn.player.secrets.v1"
    private val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun encrypt(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    fun decrypt(value: String): String {
        try {
            val bytes = Base64.decode(value, Base64.NO_WRAP)
            if (bytes.size <= 12) throw IllegalArgumentException("Verschlüsselte Daten sind unvollständig.")
            val iv = bytes.copyOfRange(0, 12)
            val payload = bytes.copyOfRange(12, bytes.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            return String(cipher.doFinal(payload), Charsets.UTF_8)
        } catch (error: AEADBadTagException) {
            throw SecretStoreException("Gespeicherte Daten können mit dem aktuellen Geräteschlüssel nicht entschlüsselt werden. Möglicherweise wurde der Android-Keystore zurückgesetzt. Bitte Zugangsdaten der betroffenen Playlist erneut eingeben. Vorhandene verschlüsselte Daten wurden nicht automatisch gelöscht.", error)
        } catch (error: SecretStoreException) {
            throw error
        } catch (error: Exception) {
            throw SecretStoreException("Ein gespeicherter verschlüsselter Eintrag ist beschädigt oder der Geräteschlüssel ist nicht verfügbar. Die gespeicherten Daten wurden nicht automatisch gelöscht.", error)
        }
    }

    private fun key(): SecretKey {
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias, KeyGenParameterSpec.PURPOSE_ENCRYPT or KeyGenParameterSpec.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        return generator.generateKey()
    }
}
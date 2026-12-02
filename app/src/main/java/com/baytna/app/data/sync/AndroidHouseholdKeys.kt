package com.baytna.app.data.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Household keys at rest on this phone: each one is encrypted with a key held in the Android Keystore (which never
 * leaves the phone's secure hardware) before it is written to private preferences. App backup is off, so the keys
 * never leave the phone this way either.
 */
class AndroidHouseholdKeys(context: Context) : HouseholdKeys {
    private val prefs = context.getSharedPreferences("household_keys", Context.MODE_PRIVATE)

    private fun wrappingKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    @Synchronized
    override fun get(householdId: String): ByteArray? {
        val stored = prefs.getString("key_$householdId", null) ?: return null
        return runCatching {
            val raw = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, wrappingKey(), GCMParameterSpec(128, raw, 0, IV_BYTES))
            cipher.doFinal(raw, IV_BYTES, raw.size - IV_BYTES)
        }.getOrNull()
    }

    @Synchronized
    override fun put(householdId: String, key: ByteArray) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, wrappingKey())
        val raw = cipher.iv + cipher.doFinal(key)
        // commit, not apply: losing a freshly made key in a crash would lock the household.
        prefs.edit().putString("key_$householdId", Base64.encodeToString(raw, Base64.NO_WRAP)).commit()
    }

    @Synchronized
    override fun remove(householdId: String) {
        prefs.edit().remove("key_$householdId").remove("migrated_$householdId").commit()
    }

    override fun isMigrated(householdId: String) = prefs.getBoolean("migrated_$householdId", false)

    override fun setMigrated(householdId: String) {
        prefs.edit().putBoolean("migrated_$householdId", true).commit()
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "baytna_household_keys"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
    }
}

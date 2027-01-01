package org.internethunter.android.profiles

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Profile metadata is indexed separately; every share link / full proxy config is AES-GCM encrypted. */
class EncryptedProfileStore(context: Context) {
    private val appContext = context.applicationContext
    private val metadata = appContext.getSharedPreferences("internet_hunter_profiles", Context.MODE_PRIVATE)
    private val secrets = appContext.getSharedPreferences("internet_hunter_encrypted_profiles", Context.MODE_PRIVATE)

    @Synchronized
    fun save(imported: ProfileConfigParser.ImportedProfile, priority: Int = 100): ProfileRecord {
        require(imported.configJson.isNotBlank()) { "پیکربندی خالی است." }
        val record = ProfileRecord(
            id = imported.id.ifBlank { UUID.randomUUID().toString() },
            name = imported.name.take(64),
            protocol = imported.protocol.take(24),
            priority = priority.coerceIn(0, 1000),
            createdAtEpochMs = System.currentTimeMillis(),
        )
        val encrypted = encrypt(imported.configJson.toByteArray(Charsets.UTF_8))
        secrets.edit().putString(record.id, encrypted).apply()
        val all = list().filterNot { it.id == record.id } + record
        metadata.edit().putString(KEY_INDEX, JSONArray().apply {
            all.sortedBy { it.priority }.forEach { item ->
                put(JSONObject().put("id", item.id).put("name", item.name)
                    .put("protocol", item.protocol).put("priority", item.priority)
                    .put("created", item.createdAtEpochMs))
            }
        }.toString()).apply()
        return record
    }

    fun list(): List<ProfileRecord> {
        val json = metadata.getString(KEY_INDEX, "[]") ?: "[]"
        val array = runCatching { JSONArray(json) }.getOrElse { JSONArray() }
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.optString("id")
                if (id.isBlank() || secrets.contains(id).not()) continue
                add(ProfileRecord(id, item.optString("name", "Profile"), item.optString("protocol", "unknown"),
                    item.optInt("priority", 100), item.optLong("created", 0)))
            }
        }.sortedBy { it.priority }
    }

    fun readConfig(id: String): String {
        val encoded = secrets.getString(id, null) ?: throw IllegalArgumentException("پروفایل پیدا نشد.")
        val json = JSONObject(encoded)
        val iv = Base64.decode(json.getString("iv"), Base64.NO_WRAP)
        val cipherText = Base64.decode(json.getString("data"), Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(cipherText), Charsets.UTF_8)
    }

    @Synchronized
    fun delete(id: String) {
        secrets.edit().remove(id).apply()
        val keep = list().filterNot { it.id == id }
        metadata.edit().putString(KEY_INDEX, JSONArray().apply {
            keep.forEach { put(JSONObject().put("id", it.id).put("name", it.name)
                .put("protocol", it.protocol).put("priority", it.priority).put("created", it.createdAtEpochMs)) }
        }.toString()).apply()
    }

    private fun encrypt(clear: ByteArray): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val data = cipher.doFinal(clear)
        return JSONObject().put("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .put("data", Base64.encodeToString(data, Base64.NO_WRAP)).toString()
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(KeyGenParameterSpec.Builder(KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build())
        return generator.generateKey()
    }

    private companion object {
        const val KEY_INDEX = "profile_index_v1"
        const val KEY_ALIAS = "internet_hunter_profile_key_v1"
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
    }
}

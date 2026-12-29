package com.xiaoman.ledger.data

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
 * 敏感凭证（AI API Key、云端登录令牌）的加密存储：
 * - 用 Android Keystore 里的 AES-256-GCM 密钥加密值，再写入独立的 SharedPreferences（qingzhang_secure）；
 * - 该偏好文件已在 backup_rules / data_extraction_rules 中排除，不进入系统云备份与换机迁移；
 * - Keystore 不可用时退回应用私有目录明文（raw: 前缀），保证功能不崩溃；
 * - 密钥被系统清除/更换导致解密失败时返回空串，由调用方按「未配置 / 需重新登录」处理。
 */
class SecurePrefs(context: Context) {
    private val sp = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getString(key: String): String? {
        val stored = sp.getString(key, null) ?: return null
        return when {
            stored.startsWith(ENC_PREFIX) -> decrypt(stored.removePrefix(ENC_PREFIX)).orEmpty()
            stored.startsWith(RAW_PREFIX) -> stored.removePrefix(RAW_PREFIX)
            else -> stored
        }
    }

    fun putString(key: String, value: String) {
        if (value.isEmpty()) {
            sp.edit().remove(key).apply()
            return
        }
        val encrypted = encrypt(value)
        val stored = if (encrypted != null) ENC_PREFIX + encrypted else RAW_PREFIX + value
        sp.edit().putString(key, stored).apply()
    }

    fun remove(key: String) {
        sp.edit().remove(key).apply()
    }

    private fun secretKey(): SecretKey? = runCatching {
        val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey) ?: run {
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            generator.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generator.generateKey()
        }
    }.getOrNull()

    private fun encrypt(plain: String): String? {
        return runCatching {
            val key = secretKey() ?: return@runCatching null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            val packed = ByteArray(1 + iv.size + body.size)
            packed[0] = iv.size.toByte()
            System.arraycopy(iv, 0, packed, 1, iv.size)
            System.arraycopy(body, 0, packed, 1 + iv.size, body.size)
            Base64.encodeToString(packed, Base64.NO_WRAP)
        }.getOrNull()
    }

    private fun decrypt(payload: String): String? {
        return runCatching {
            val key = secretKey() ?: return@runCatching null
            val packed = Base64.decode(payload, Base64.NO_WRAP)
            if (packed.size < 2) return@runCatching null
            val ivSize = packed[0].toInt()
            if (ivSize <= 0 || 1 + ivSize >= packed.size) return@runCatching null
            val iv = packed.copyOfRange(1, 1 + ivSize)
            val body = packed.copyOfRange(1 + ivSize, packed.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(body), Charsets.UTF_8)
        }.getOrNull()
    }

    private companion object {
        const val PREFS_NAME = "qingzhang_secure"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "qingzhang_secure_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val ENC_PREFIX = "enc1:"
        const val RAW_PREFIX = "raw:"
    }
}

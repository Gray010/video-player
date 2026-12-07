package com.gray.player.network

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** A saved SMB share, e.g. a NAS folder. An empty user means guest access. */
data class SmbServer(
    val id: String = UUID.randomUUID().toString(),
    val host: String,
    val share: String,
    val user: String = "",
    val domain: String = "",
    val password: String = "",
) {
    val label get() = "$host/$share"
}

/** Saved servers. Passwords are encrypted with a key that never leaves the phone's keystore. */
class SmbServers(context: Context) {
    private val prefs = context.getSharedPreferences("network", Context.MODE_PRIVATE)
    private val _servers = MutableStateFlow(load())
    val servers: StateFlow<List<SmbServer>> = _servers.asStateFlow()

    fun save(server: SmbServer) {
        _servers.update { list -> list.filter { it.id != server.id } + server }
        persist()
    }

    fun remove(id: String) {
        _servers.update { list -> list.filter { it.id != id } }
        persist()
    }

    private fun persist() {
        val json = JSONArray(
            _servers.value.map {
                JSONObject().put("id", it.id).put("host", it.host).put("share", it.share).put("user", it.user)
                    .put("domain", it.domain).put("password", if (it.password.isEmpty()) "" else encrypt(it.password))
            },
        )
        prefs.edit { putString("smb", json.toString()) }
    }

    private fun load(): List<SmbServer> = runCatching {
        val array = JSONArray(prefs.getString("smb", "[]"))
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            SmbServer(
                o.getString("id"), o.getString("host"), o.getString("share"), o.optString("user"), o.optString("domain"),
                o.optString("password").let { if (it.isEmpty()) "" else runCatching { decrypt(it) }.getOrDefault("") },
            )
        }
    }.getOrDefault(emptyList())

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
        }.generateKey()
    }

    private fun encrypt(text: String): String {
        val cipher = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val bytes = cipher.iv + cipher.doFinal(text.toByteArray())
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun decrypt(data: String): String {
        val bytes = Base64.decode(data, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORM).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12)) }
        return String(cipher.doFinal(bytes, 12, bytes.size - 12))
    }

    private companion object {
        const val KEY = "aether_smb"
        const val TRANSFORM = "AES/GCM/NoPadding"
    }
}

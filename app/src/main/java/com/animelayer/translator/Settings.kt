package com.animelayer.translator

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class Prefs(context: Context) {
    private val p = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    var lang: String
        get() = p.getString("lang", "ja")!!
        set(v) = p.edit().putString("lang", v).apply()
    var auto: Boolean
        get() = p.getBoolean("auto", false)
        set(v) = p.edit().putBoolean("auto", v).apply()
    var model: String
        get() = p.getString("model", "gemini-3.5-flash-lite")!!
        set(v) = p.edit().putString("model", v.trim()).apply()
    var opacity: Float
        get() = p.getFloat("opacity", 0.8f)
        set(v) = p.edit().putFloat("opacity", v).apply()
    var textSize: Float
        get() = p.getFloat("textSize", 18f)
        set(v) = p.edit().putFloat("textSize", v).apply()
    var history: Boolean
        get() = p.getBoolean("history", false)
        set(v) = p.edit().putBoolean("history", v).apply()
    var manga: Boolean
        get() = p.getBoolean("manga", false)
        set(v) = p.edit().putBoolean("manga", v).apply()
    var comic: Boolean
        get() = p.getBoolean("comic", true)
        set(v) = p.edit().putBoolean("comic", v).apply()
    var center: Boolean
        get() = p.getBoolean("center", true)
        set(v) = p.edit().putBoolean("center", v).apply()
    var spacing: Float
        get() = p.getFloat("spacing", 0.9f)
        set(v) = p.edit().putFloat("spacing", v).apply()
    var padding: Float
        get() = p.getFloat("padding", 3f)
        set(v) = p.edit().putFloat("padding", v).apply()
    var theme: Int
        get() = p.getInt("theme", 0)
        set(v) = p.edit().putInt("theme", v).apply()
    fun resetStyle() = p.edit().apply {
        listOf("comic", "center", "spacing", "padding", "opacity", "textSize").forEach { remove(it) }
    }.apply()
    var apiKey: String
        get() = runCatching {
            val (iv, data) = p.getString("key", "")!!.split(":").map { Base64.decode(it, Base64.NO_WRAP) }
            String(cipher(Cipher.DECRYPT_MODE, iv).doFinal(data))
        }.getOrDefault("")
        set(v) {
            if (v.isBlank()) return p.edit().remove("key").apply()
            val c = cipher(Cipher.ENCRYPT_MODE, null)
            val data = c.doFinal(v.trim().toByteArray())
            p.edit().putString("key", listOf(c.iv, data).joinToString(":") { Base64.encodeToString(it, Base64.NO_WRAP) }).apply()
        }

    private fun cipher(mode: Int, iv: ByteArray?): Cipher {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key = (store.getKey("alt", null) as SecretKey?)
            ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
                init(
                    KeyGenParameterSpec.Builder("alt", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .build()
                )
                generateKey()
            }
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            if (iv == null) init(mode, key) else init(mode, key, GCMParameterSpec(128, iv))
        }
    }
}

fun gemini(key: String, model: String, texts: List<String>): List<String> {
    val prompt = "Terjemahkan tiap string di array JSON ini ke bahasa Indonesia yang natural (dialog anime, game, manga). " +
        "Balas hanya array JSON string dengan jumlah dan urutan yang sama.\n" + JSONArray(texts)
    val part = JSONObject().put("text", prompt)
    val body = JSONObject()
        .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(part))))
        .put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
    val c = URL("https://generativelanguage.googleapis.com/v1beta/models/${Uri.encode(model)}:generateContent")
        .openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 10_000
        c.readTimeout = 20_000
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("x-goog-api-key", key)
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        check(c.responseCode == 200) { "HTTP ${c.responseCode}" }
        val reply = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            .getJSONArray("candidates").getJSONObject(0).getJSONObject("content")
            .getJSONArray("parts").getJSONObject(0).getString("text")
        val out = JSONArray(reply)
        check(out.length() == texts.size) { "hasil tidak lengkap" }
        return List(out.length()) { out.getString(it) }
    } finally {
        c.disconnect()
    }
}

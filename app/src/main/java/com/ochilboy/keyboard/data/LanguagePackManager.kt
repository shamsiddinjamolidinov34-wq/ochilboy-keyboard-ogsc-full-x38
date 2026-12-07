package com.ochilboy.keyboard.data

import android.content.Context
import com.ochilboy.keyboard.model.DownloadableLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.security.MessageDigest

class LanguagePackManager(private val context: Context) {

    private val client = OkHttpClient()
    private val packsDir = File(context.filesDir, "lang_packs").apply { mkdirs() }

    private val manifestUrl = "https://raw.githubusercontent.com/ochilboy-keyboard/lang-packs/main/languages.json"

    val builtInCatalog = listOf(
        DownloadableLanguage("en", "English", 1450, "https://raw.githubusercontent.com/ochilboy-keyboard/lang-packs/main/en.json", ""),
        DownloadableLanguage("ru", "Русский", 2100, "https://raw.githubusercontent.com/ochilboy-keyboard/lang-packs/main/ru.json", ""),
        DownloadableLanguage("tr", "Türkçe", 1600, "https://raw.githubusercontent.com/ochilboy-keyboard/lang-packs/main/tr.json", "")
    )

    fun isPackDownloaded(code: String): Boolean {
        return File(packsDir, "$code.json").exists()
    }

    suspend fun fetchCatalog(): List<DownloadableLanguage> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(manifestUrl).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext builtInCatalog
                val body = resp.body?.string() ?: return@withContext builtInCatalog
                val arr = JSONArray(body)
                val list = mutableListOf<DownloadableLanguage>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    list.add(
                        DownloadableLanguage(
                            code = obj.getString("code"),
                            name = obj.getString("name"),
                            sizeKb = obj.optInt("sizeKb", 500),
                            url = obj.getString("url"),
                            sha256 = obj.optString("sha256", "")
                        )
                    )
                }
                list
            }
        } catch (_: Exception) {
            builtInCatalog
        }
    }

    suspend fun downloadPack(pack: DownloadableLanguage): Result<File> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(pack.url).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}"))
                }
                val bytes = resp.body?.bytes()
                    ?: return@withContext Result.failure(IllegalStateException("Bo'sh javob"))

                if (pack.sha256.isNotBlank()) {
                    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
                    val hex = digest.joinToString("") { "%02x".format(it) }
                    if (!hex.equals(pack.sha256, ignoreCase = true)) {
                        return@withContext Result.failure(SecurityException("SHA-256 mos kelmadi"))
                    }
                }

                val outFile = File(packsDir, "${pack.code}.json")
                outFile.writeBytes(bytes)
                Result.success(outFile)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

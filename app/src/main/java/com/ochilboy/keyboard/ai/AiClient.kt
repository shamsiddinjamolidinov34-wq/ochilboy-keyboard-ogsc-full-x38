package com.ochilboy.keyboard.ai

import com.ochilboy.keyboard.model.AiProvider
import com.ochilboy.keyboard.model.TextTone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

class AiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .build()

    private val defaultGeminiModels = listOf(
        "gemini-2.5-flash",
        "gemini-2.0-flash",
        "gemini-2.0-flash-lite",
        "gemini-1.5-flash",
        "gemini-1.5-flash-latest",
        "gemini-1.5-pro"
    )

    suspend fun testApiKey(
        provider: AiProvider,
        apiKey: String,
        onGeminiModelFound: ((String) -> Unit)? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) return@withContext Result.failure(IllegalArgumentException("Kalit bo'sh"))
        try {
            val req = when (provider) {
                AiProvider.GEMINI -> Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models?key=$cleanKey")
                    .get()
                    .build()
                AiProvider.OPENAI -> Request.Builder()
                    .url("https://api.openai.com/v1/models")
                    .addHeader("Authorization", "Bearer $cleanKey")
                    .get()
                    .build()
            }
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string() ?: ""
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException(extractError(resp.code, body)))
                }
                if (provider == AiProvider.GEMINI) {
                    val discovered = pickBestGeminiModel(body)
                    if (discovered != null) {
                        onGeminiModelFound?.invoke(discovered)
                        return@withContext Result.success("Kalit faol! Tanlangan model: $discovered")
                    }
                }
                Result.success("Kalit faol va to‘g‘ri!")
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException(formatNetworkOrError(e)))
        }
    }

    private fun pickBestGeminiModel(modelsJson: String): String? {
        return try {
            val arr = JSONObject(modelsJson).optJSONArray("models") ?: return null
            val available = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val methods = obj.optJSONArray("supportedGenerationMethods")?.toString() ?: ""
                if (methods.contains("generateContent")) {
                    val name = obj.optString("name").removePrefix("models/")
                    if (name.isNotBlank()) available.add(name)
                }
            }
            defaultGeminiModels.firstOrNull { it in available }
                ?: available.firstOrNull { it.contains("flash", ignoreCase = true) }
                ?: available.firstOrNull { it.contains("gemini", ignoreCase = true) }
        } catch (_: Exception) {
            null
        }
    }

    private fun buildModelOrder(preferredModel: String?, apiKey: String): List<String> {
        val ordered = LinkedHashSet<String>()
        if (!preferredModel.isNullOrBlank()) ordered.add(preferredModel)
        defaultGeminiModels.forEach { ordered.add(it) }

        // Agar oddiy ro'yxatdan tashqari model kerak bo'lsa, /models dan ham tekshiramiz
        try {
            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models?key=$apiKey")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string() ?: ""
                    val arr = JSONObject(body).optJSONArray("models")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val obj = arr.getJSONObject(i)
                            val methods = obj.optJSONArray("supportedGenerationMethods")?.toString() ?: ""
                            if (methods.contains("generateContent")) {
                                val name = obj.optString("name").removePrefix("models/")
                                if (name.contains("flash", ignoreCase = true)) ordered.add(name)
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
        return ordered.toList()
    }

    suspend fun processText(
        provider: AiProvider,
        apiKey: String,
        text: String,
        instruction: String,
        preferredGeminiModel: String? = null,
        onGeminiModelResolved: ((String) -> Unit)? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) return@withContext Result.failure(IllegalStateException("API kalit kiritilmagan"))
        if (text.isBlank()) return@withContext Result.failure(IllegalArgumentException("Matn bo'sh"))

        val prompt = "$instruction\nFaqat tayyor natija matnini qaytar, ortiqcha izoh yozma:\n$text"
        return@withContext when (provider) {
            AiProvider.GEMINI -> callGeminiWithFallback(
                cleanKey,
                JSONArray().put(JSONObject().put("text", prompt)),
                preferredGeminiModel,
                onGeminiModelResolved
            )
            AiProvider.OPENAI -> callOpenAiText(cleanKey, prompt)
        }
    }

    suspend fun translateText(
        provider: AiProvider,
        apiKey: String,
        text: String,
        targetLanguage: String,
        preferredGeminiModel: String? = null,
        onGeminiModelResolved: ((String) -> Unit)? = null
    ): Result<String> = processText(
        provider,
        apiKey,
        text,
        "Ushbu matnni $targetLanguage tiliga tabiiy va aniq tarjima qil.",
        preferredGeminiModel,
        onGeminiModelResolved
    )

    suspend fun applyToneAndFix(
        provider: AiProvider,
        apiKey: String,
        text: String,
        tone: TextTone,
        preferredGeminiModel: String? = null,
        onGeminiModelResolved: ((String) -> Unit)? = null
    ): Result<String> {
        val tonePrompt = when (tone) {
            TextTone.NORMAL -> "Matndagi imlo xatolarini tuzat."
            TextTone.FORMAL -> "Matnni imlo xatolarisiz, rasmiy va odobli uslubda yoz."
            TextTone.FRIENDLY -> "Matnni imlo xatolarisiz, iliq va do'stona uslubda yoz."
            TextTone.EMOTIONAL -> "Matnni imlo xatolarisiz qilib, ma'nosiga mos emotsiya va 1-2 ta mos emoji qo'sh."
        }
        return processText(provider, apiKey, text, tonePrompt, preferredGeminiModel, onGeminiModelResolved)
    }

    suspend fun transcribeAudio(
        provider: AiProvider,
        apiKey: String,
        audioFile: File,
        translateToLanguage: String? = null,
        preferredGeminiModel: String? = null,
        onGeminiModelResolved: ((String) -> Unit)? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) return@withContext Result.failure(IllegalStateException("API kalit kiritilmagan"))
        return@withContext when (provider) {
            AiProvider.GEMINI -> callGeminiAudio(cleanKey, audioFile, translateToLanguage, preferredGeminiModel, onGeminiModelResolved)
            AiProvider.OPENAI -> callOpenAiAudio(cleanKey, audioFile, translateToLanguage)
        }
    }

    private fun callGeminiAudio(
        apiKey: String,
        file: File,
        translateTo: String?,
        preferredGeminiModel: String?,
        onGeminiModelResolved: ((String) -> Unit)?
    ): Result<String> {
        return try {
            val b64 = android.util.Base64.encodeToString(file.readBytes(), android.util.Base64.NO_WRAP)
            val instruction = if (translateTo.isNullOrBlank()) {
                "Audiodagi nutqni aniq matnga aylantir, tinish belgilarini to'g'ri qo'y va gapning mazmuni hamda ohangiga mos 1-2 ta emotsiya (emoji)ni avtomatik qo'sh. Faqat tayyor matnni qaytar."
            } else {
                "Audiodagi nutqni eshitib, uni to'g'ridan-to'g'ri $translateTo tiliga tabiiy tarjima qil va mazmuniga mos 1-2 ta emotsiya (emoji)ni avtomatik qo'sh. Faqat tarjima matnini qaytar."
            }
            val parts = JSONArray()
                .put(JSONObject().put("text", instruction))
                .put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject()
                            .put("mime_type", "audio/wav")
                            .put("data", b64)
                    )
                )
            callGeminiWithFallback(apiKey, parts, preferredGeminiModel, onGeminiModelResolved)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(formatNetworkOrError(e)))
        }
    }

    private fun callGeminiWithFallback(
        apiKey: String,
        parts: JSONArray,
        preferredModel: String?,
        onModelResolved: ((String) -> Unit)?
    ): Result<String> {
        val models = buildModelOrder(preferredModel, apiKey)
        val payload = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", parts)))
        var lastError = "Gemini javob bermadi"

        for (model in models) {
            try {
                val req = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey")
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string() ?: ""
                    if (resp.isSuccessful) {
                        val candidates = JSONObject(body).optJSONArray("candidates")
                        val partText = candidates?.optJSONObject(0)
                            ?.optJSONObject("content")
                            ?.optJSONArray("parts")
                            ?.optJSONObject(0)
                            ?.optString("text")
                            ?.trim()
                        if (!partText.isNullOrBlank()) {
                            onModelResolved?.invoke(model)
                            return Result.success(partText)
                        } else {
                            lastError = "Model ($model) bo‘sh javob qaytardi"
                        }
                    } else {
                        lastError = "$model -> ${extractError(resp.code, body)}"
                        // Kalitning o'zi noto'g'ri bo'lsa (401/403), boshqa modellarni sinab o'tirmaymiz
                        if (resp.code == 401 || resp.code == 403) {
                            return Result.failure(IllegalStateException(lastError))
                        }
                    }
                }
            } catch (e: Exception) {
                lastError = formatNetworkOrError(e)
                if (e is UnknownHostException || e is ConnectException) {
                    return Result.failure(IllegalStateException(lastError))
                }
            }
        }
        return Result.failure(IllegalStateException(lastError))
    }

    private fun callOpenAiText(apiKey: String, prompt: String): Result<String> {
        return try {
            val payload = JSONObject()
                .put("model", "gpt-4o-mini")
                .put(
                    "messages",
                    JSONArray().put(
                        JSONObject().put("role", "user").put("content", prompt)
                    )
                )
            val req = Request.Builder()
                .url("https://api.openai.com/v1/chat/completions")
                .addHeader("Authorization", "Bearer $apiKey")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string() ?: ""
                if (!resp.isSuccessful) return Result.failure(IllegalStateException(extractError(resp.code, body)))
                val text = JSONObject(body)
                    .getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")
                    .trim()
                Result.success(text)
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException(formatNetworkOrError(e)))
        }
    }

    private fun callOpenAiAudio(apiKey: String, file: File, translateTo: String?): Result<String> {
        return try {
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("model", "whisper-1")
                .addFormDataPart("file", file.name, file.asRequestBody("audio/wav".toMediaType()))
                .build()
            val req = Request.Builder()
                .url("https://api.openai.com/v1/audio/transcriptions")
                .addHeader("Authorization", "Bearer $apiKey")
                .post(body)
                .build()
            client.newCall(req).execute().use { resp ->
                val respStr = resp.body?.string() ?: ""
                if (!resp.isSuccessful) return Result.failure(IllegalStateException(extractError(resp.code, respStr)))
                val transcript = JSONObject(respStr).getString("text").trim()
                if (translateTo.isNullOrBlank()) {
                    callOpenAiText(apiKey, "Quyidagi og'zaki nutq matnini tinish belgilari bilan tartibga solib, mazmuni va ohangiga mos 1-2 ta emotsiya (emoji) qo'sh. Faqat tayyor matnni yoz:\n$transcript")
                } else {
                    callOpenAiText(apiKey, "Quyidagi matnni $translateTo tiliga tarjima qil va mazmuniga mos 1-2 ta emotsiya (emoji) qo'sh, faqat tarjimani yoz:\n$transcript")
                }
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException(formatNetworkOrError(e)))
        }
    }

    private fun extractError(code: Int, body: String): String {
        return try {
            val msg = JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
            if (msg.isNotBlank()) "Kod $code: $msg" else "Xatolik kodi: $code"
        } catch (_: Exception) {
            "Xatolik kodi: $code"
        }
    }

    private fun formatNetworkOrError(e: Exception): String {
        return when (e) {
            is UnknownHostException, is ConnectException ->
                "Internet mavjud emas. Internetni yoqib, qayta urinib ko‘ring."
            is SocketTimeoutException ->
                "Internet sekin yoki javob bermayapti. Qayta urinib ko‘ring."
            is IOException ->
                "Internet ulanishida uzilish yuz berdi. Internetni tekshiring."
            else -> e.localizedMessage ?: "Noma'lum xato"
        }
    }

}

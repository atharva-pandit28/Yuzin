package com.example.domain.speech

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.util.Base64
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class NeuralCloudTtsProvider(
    private val context: Context,
    private val apiKeyProvider: () -> String
) : SpeechSynthesizer {

    override val providerName: String = "Google Cloud Neural2"

    private val _isSpeaking = MutableStateFlow(false)
    override val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private var mediaPlayer: MediaPlayer? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    companion object {
        val CuratedVoices = listOf(
            NeuralVoiceDescriptor("hi-IN-Neural2-A", "Kavya (Hindi Female)", "hi-IN", "Feminine", "Warm, expressive, natural conversational Hindi"),
            NeuralVoiceDescriptor("hi-IN-Neural2-B", "Arjun (Hindi Male)", "hi-IN", "Masculine", "Deep, grounded, candid conversational Hindi"),
            NeuralVoiceDescriptor("hi-IN-Neural2-D", "Pooja (Hindi Female)", "hi-IN", "Feminine", "Friendly, clear, modern vocal tone"),
            NeuralVoiceDescriptor("hi-IN-Neural2-C", "Kabir (Hindi Male)", "hi-IN", "Masculine", "Reflective, calm, thoughtful vocal tone"),
            NeuralVoiceDescriptor("en-IN-Neural2-A", "Ananya (Indian English Female)", "en-IN", "Feminine", "Fluent Indian English & Hinglish accent"),
            NeuralVoiceDescriptor("en-IN-Neural2-B", "Rohan (Indian English Male)", "en-IN", "Masculine", "Conversational Indian English & Hinglish accent"),
            NeuralVoiceDescriptor("en-US-Neural2-F", "Maya (US English Female)", "en-US", "Feminine", "Modern, dynamic American English"),
            NeuralVoiceDescriptor("en-US-Neural2-C", "Leo (US English Male)", "en-US", "Masculine", "Casual, natural American English")
        )
    }

    override suspend fun speak(
        text: String,
        voiceId: String,
        gender: String,
        language: String,
        speakingRate: Float,
        pitch: Float,
        onStart: (() -> Unit)?,
        onDone: (() -> Unit)?,
        onError: ((String) -> Unit)?
    ) {
        val apiKey = apiKeyProvider().trim()
        if (apiKey.isEmpty() || apiKey == "MY_GOOGLE_CLOUD_TTS_API_KEY") {
            onError?.invoke("No Google Cloud TTS key configured. Using device speech.")
            return
        }

        stop()

        withContext(Dispatchers.IO) {
            try {
                // 1. Select optimal voice
                val descriptor = resolveVoiceDescriptor(text, voiceId, gender, language)

                // 2. Check disk cache
                val cacheKey = hashString("${descriptor.voiceId}_${text}_$speakingRate")
                val cacheDir = File(context.cacheDir, "neural_tts_cache")
                if (!cacheDir.exists()) cacheDir.mkdirs()
                val audioFile = File(cacheDir, "$cacheKey.mp3")

                if (!audioFile.exists() || audioFile.length() == 0L) {
                    // 3. Make HTTP request to Google Cloud Text-to-Speech API
                    val ssmlGender = if (descriptor.gender == "Masculine") "MALE" else "FEMALE"

                    val jsonPayload = JSONObject().apply {
                        put("input", JSONObject().put("text", text))
                        put("voice", JSONObject().apply {
                            put("languageCode", descriptor.languageCode)
                            put("name", descriptor.voiceId)
                            put("ssmlGender", ssmlGender)
                        })
                        put("audioConfig", JSONObject().apply {
                            put("audioEncoding", "MP3")
                            put("speakingRate", speakingRate.coerceIn(0.7f, 1.4f).toDouble())
                            // Conservative pitch adjustment in semitones (-2.0 to +2.0)
                            val semitones = ((pitch - 1.0f) * 4.0f).coerceIn(-3.0f, 3.0f)
                            put("pitch", semitones.toDouble())
                        })
                    }

                    val mediaType = "application/json; charset=utf-8".toMediaType()
                    val requestBody = jsonPayload.toString().toRequestBody(mediaType)
                    val url = "https://texttospeech.googleapis.com/v1/text:synthesize?key=$apiKey"

                    val request = Request.Builder()
                        .url(url)
                        .post(requestBody)
                        .build()

                    val response = client.newCall(request).execute()
                    val responseBody = response.body?.string().orEmpty()

                    if (!response.isSuccessful) {
                        val parsedMessage = try {
                            val errJson = JSONObject(responseBody)
                            errJson.optJSONObject("error")?.optString("message").orEmpty()
                        } catch (_: Exception) { "" }

                        val diagnosticMsg = when (response.code) {
                            403 -> "Cloud TTS disabled or key restricted in GCP console (HTTP 403: ${parsedMessage.ifBlank { "Forbidden" }})"
                            401 -> "Invalid Google Cloud TTS API key (HTTP 401)"
                            400 -> "Bad synthesis request (HTTP 400: ${parsedMessage.ifBlank { "Bad Request" }})"
                            429 -> "TTS quota exceeded (HTTP 429)"
                            else -> "Cloud TTS HTTP ${response.code}: $parsedMessage"
                        }

                        withContext(Dispatchers.Main) {
                            onError?.invoke(diagnosticMsg)
                        }
                        return@withContext
                    }

                    val jsonResp = JSONObject(responseBody)
                    val audioBase64 = jsonResp.optString("audioContent", "")
                    if (audioBase64.isBlank()) {
                        withContext(Dispatchers.Main) {
                            onError?.invoke("Neural TTS returned empty audio")
                        }
                        return@withContext
                    }

                    val audioBytes = Base64.decode(audioBase64, Base64.DEFAULT)
                    FileOutputStream(audioFile).use { fos ->
                        fos.write(audioBytes)
                    }
                }

                // 4. Play audio via MediaPlayer on Main thread
                withContext(Dispatchers.Main) {
                    playAudioFile(audioFile, onStart, onDone, onError)
                }

            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _isSpeaking.value = false
                    onError?.invoke(e.localizedMessage ?: "Neural speech playback failed")
                }
            }
        }
    }

    private fun playAudioFile(
        file: File,
        onStart: (() -> Unit)?,
        onDone: (() -> Unit)?,
        onError: ((String) -> Unit)?
    ) {
        stop()

        try {
            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                        .build()
                )
                setDataSource(file.absolutePath)
                setOnPreparedListener { mp ->
                    _isSpeaking.value = true
                    onStart?.invoke()
                    mp.start()
                }
                setOnCompletionListener {
                    _isSpeaking.value = false
                    stop()
                    onDone?.invoke()
                }
                setOnErrorListener { _, what, extra ->
                    _isSpeaking.value = false
                    stop()
                    onError?.invoke("MediaPlayer error ($what, $extra)")
                    true
                }
                prepareAsync()
            }
        } catch (e: Exception) {
            _isSpeaking.value = false
            onError?.invoke(e.localizedMessage ?: "Failed to initialize media player")
        }
    }

    private fun resolveVoiceDescriptor(
        text: String,
        requestedVoiceId: String,
        gender: String,
        language: String
    ): NeuralVoiceDescriptor {
        // If a specific neural voice is requested and recognized
        CuratedVoices.find { it.voiceId == requestedVoiceId }?.let { return it }

        val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
        val langLower = language.lowercase()
        val isFeminine = gender.equals("Feminine", ignoreCase = true)

        return when {
            hasDevanagari || langLower == "hindi" || langLower == "hi" -> {
                if (isFeminine) {
                    CuratedVoices.find { it.voiceId == "hi-IN-Neural2-A" }!!
                } else {
                    CuratedVoices.find { it.voiceId == "hi-IN-Neural2-B" }!!
                }
            }
            langLower == "hinglish" -> {
                if (isFeminine) {
                    CuratedVoices.find { it.voiceId == "en-IN-Neural2-A" }!!
                } else {
                    CuratedVoices.find { it.voiceId == "en-IN-Neural2-B" }!!
                }
            }
            else -> {
                if (isFeminine) {
                    CuratedVoices.find { it.voiceId == "en-US-Neural2-F" }!!
                } else {
                    CuratedVoices.find { it.voiceId == "en-US-Neural2-C" }!!
                }
            }
        }
    }

    override fun stop() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            stopInternal()
        } else {
            mainHandler.post { stopInternal() }
        }
    }

    private fun stopInternal() {
        try {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) mp.stop()
                mp.reset()
                mp.release()
            }
        } catch (_: Exception) {}
        mediaPlayer = null
        _isSpeaking.value = false
    }

    override fun shutdown() {
        stop()
    }

    private fun hashString(input: String): String {
        val bytes = MessageDigest.getInstance("MD5").digest(input.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }
}

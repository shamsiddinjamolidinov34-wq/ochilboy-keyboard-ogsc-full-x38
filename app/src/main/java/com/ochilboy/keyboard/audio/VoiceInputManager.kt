package com.ochilboy.keyboard.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class VoiceInputManager(private val context: Context) {

    private var audioRecord: AudioRecord? = null
    private var recordingThread: Thread? = null
    @Volatile private var isCapturing = false
    private val pcmBuffer = ByteArrayOutputStream()
    private var speechRecognizer: SpeechRecognizer? = null

    fun hasRecordPermission(): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun startWavRecording(): Result<Unit> {
        if (!hasRecordPermission()) {
            return Result.failure(SecurityException("Mikrofon ruxsati berilmagan"))
        }
        return try {
            val sampleRate = 16000
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val ar = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf
            )
            if (ar.state != AudioRecord.STATE_INITIALIZED) {
                ar.release()
                return Result.failure(IllegalStateException("Mikrofonni ishga tushirib bo'lmadi"))
            }

            synchronized(pcmBuffer) { pcmBuffer.reset() }
            isCapturing = true
            ar.startRecording()
            audioRecord = ar

            recordingThread = Thread {
                val buf = ByteArray(minBuf)
                while (isCapturing) {
                    val read = ar.read(buf, 0, buf.size)
                    if (read > 0) {
                        synchronized(pcmBuffer) {
                            pcmBuffer.write(buf, 0, read)
                        }
                    }
                }
            }.apply { start() }

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun stopWavRecording(): File? {
        isCapturing = false
        try {
            recordingThread?.join(500)
        } catch (_: Exception) {
        }
        recordingThread = null
        try {
            audioRecord?.stop()
        } catch (_: Exception) {
        }
        audioRecord?.release()
        audioRecord = null

        val pcmBytes = synchronized(pcmBuffer) { pcmBuffer.toByteArray() }
        if (pcmBytes.size < 1600) return null

        return try {
            val outFile = File(context.cacheDir, "voice_input.wav")
            writeWavFile(outFile, pcmBytes, 16000, 1, 16)
            outFile
        } catch (_: Exception) {
            null
        }
    }

    private fun writeWavFile(file: File, pcm: ByteArray, sampleRate: Int, channels: Int, bitsPerSample: Int) {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray())
        header.putInt(36 + pcm.size)
        header.put("WAVE".toByteArray())
        header.put("fmt ".toByteArray())
        header.putInt(16)
        header.putShort(1.toShort())
        header.putShort(channels.toShort())
        header.putInt(sampleRate)
        header.putInt(byteRate)
        header.putShort((channels * bitsPerSample / 8).toShort())
        header.putShort(bitsPerSample.toShort())
        header.put("data".toByteArray())
        header.putInt(pcm.size)

        FileOutputStream(file).use { fos ->
            fos.write(header.array())
            fos.write(pcm)
        }
    }

    fun startSystemSpeechRecognizer(
        languageTag: String = "uz-UZ",
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!hasRecordPermission()) {
            onError("Mikrofon ruxsati berilmagan")
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("Telefonda tizim ovoz xizmati topilmadi")
            return
        }
        speechRecognizer?.destroy()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    onError("Ovoz tanilmadi (kod: $error)")
                }
                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = matches?.firstOrNull()
                    if (!text.isNullOrBlank()) onResult(text)
                    else onError("Nutq aniqlanmadi")
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
        }
        speechRecognizer?.startListening(intent)
    }

    fun stopSystemSpeechRecognizer() {
        speechRecognizer?.stopListening()
        speechRecognizer?.destroy()
        speechRecognizer = null
    }
}

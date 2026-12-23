package com.example.jarvishud

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/** Runtime state of the mic / recognizer engine, observed by the HUD. */
object VoiceManager {
    var listening by mutableStateOf(false)
    var hearing by mutableStateOf(false)          // recognized partial speech
    var partialText by mutableStateOf("")
    var finalText by mutableStateOf("")
    var rms by mutableStateOf(0f)                 // 0..1 energy, drives mouth when needed
    var error by mutableStateOf<String?>(null)

    /** True while a foreground mic service holds the recorder. */
    var serviceActive by mutableStateOf(false)
}

/** Settings stored in SharedPreferences, mirrored as Compose state. */
object VoicePrefs {
    const val PREFS = "hud_prefs"
    const val K_BG_MIC = "bg_mic"
    const val K_NOTIF = "notif"
    const val K_VOICE = "voice_name"
    const val K_SPEED = "voice_speed"
    const val K_PITCH = "voice_pitch"
    const val K_LANG = "lang"
    const val K_QUIET = "quiet_hours"

    var backgroundMic by mutableStateOf(false)
        private set
    var notifications by mutableStateOf(true)
        private set
    var voiceName by mutableStateOf("")
        private set
    var speed by mutableStateOf(1.0f)
        private set
    var pitch by mutableStateOf(1.0f)
        private set
    var language by mutableStateOf("en")
        private set

    fun bind(context: Context) {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        backgroundMic = p.getBoolean(K_BG_MIC, false)
        notifications = p.getBoolean(K_NOTIF, true)
        voiceName = p.getString(K_VOICE, "") ?: ""
        speed = p.getFloat(K_SPEED, 1.0f)
        pitch = p.getFloat(K_PITCH, 1.0f)
        language = p.getString(K_LANG, "en") ?: "en"
        VoiceEngine.bind(context)
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun setBackgroundMic(context: Context, on: Boolean) {
        backgroundMic = on
        prefs(context).edit().putBoolean(K_BG_MIC, on).apply()
    }

    fun setNotifications(context: Context, on: Boolean) {
        notifications = on
        prefs(context).edit().putBoolean(K_NOTIF, on).apply()
    }

    fun setVoice(context: Context, name: String) {
        voiceName = name
        prefs(context).edit().putString(K_VOICE, name).apply()
        VoiceEngine.applyVoice(context)
    }

    fun setSpeed(context: Context, v: Float) {
        speed = v.coerceIn(0.5f, 2.0f)
        prefs(context).edit().putFloat(K_SPEED, speed).apply()
        VoiceEngine.applyVoice(context)
    }

    fun setPitch(context: Context, v: Float) {
        pitch = v.coerceIn(0.5f, 2.0f)
        prefs(context).edit().putFloat(K_PITCH, pitch).apply()
        VoiceEngine.applyVoice(context)
    }

    fun setLanguage(context: Context, lang: String) {
        language = lang
        prefs(context).edit().putString(K_LANG, lang).apply()
    }
}

/**
 * Single owner of the microphone.
 *
 * Exactly one consumer is active at a time: either the [SpeechRecognizer] or a raw
 * [AudioRecord] level meter. They are never started together. All calls marshal to the
 * main thread, so the HUD can drive it straight from Compose lambdas.
 */
object VoiceEngine {
    private val main = Handler(Looper.getMainLooper())

    private var appContext: Context? = null
    private var recognizer: SpeechRecognizer? = null
    private var recorder: AudioRecord? = null
    private var meterThread: Thread? = null

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var speaking = false
    private var speakQueue = ArrayDeque<String>()
    private var utteranceCounter = 0

    private var meterRunning = false
    private var languageTag = "en-IN"
    private var engineLevelEnabled = false

    var voices: List<VoiceInfo> by mutableStateOf(emptyList())
        private set
    var speakingNow by mutableStateOf(false)
        private set
    var mouth by mutableStateOf(0f)
        private set

    data class VoiceInfo(val name: String, val locale: String, val label: String)

    fun bind(context: Context) {
        appContext = context.applicationContext
        initTts()
    }

    private fun initTts() {
        if (tts != null || appContext == null) return
        val ctx = appContext!!
        tts = TextToSpeech(ctx) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.let { t ->
                    try {
                        t.setLanguage(localeFor(VoicePrefs.language))
                        t.setOnUtteranceProgressListener(progressListener)
                        t.setSpeechRate(VoicePrefs.speed)
                        t.setPitch(VoicePrefs.pitch)
                    } catch (_: Exception) {
                    }
                }
                refreshVoices()
                applyVoice(ctx)
            }
        }
    }

    private fun refreshVoices() {
        val t = tts ?: return
        val list = try {
            t.voices?.map { v ->
                val loc = v.locale?.toString() ?: "?"
                VoiceInfo(v.name, loc, "${prettyVoice(v)} · $loc")
            } ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
        // Male / boy voices first, then the rest alphabetically.
        voices = list.sortedWith(
            compareBy<VoiceInfo> {
                val n = it.name.lowercase(Locale.ROOT)
                when {
                    n.contains("male") && !n.contains("female") -> 0
                    n.contains("boy") -> 1
                    n.contains("man") -> 2
                    n.contains("female") || n.contains("woman") || n.contains("girl") -> 4
                    else -> 3
                }
            }.thenBy { it.name }
        )
    }

    private fun prettyVoice(v: Voice): String {
        val n = v.name
        val cut = n.substringAfterLast('#').ifEmpty { n }
        return cut.replace('_', ' ')
    }

    fun localeFor(lang: String): Locale = when (lang) {
        "hi" -> Locale("hi", "IN")
        "hi-en" -> Locale("hi", "IN")
        else -> Locale.UK
    }

    private fun engineTag(lang: String): String = when (lang) {
        "hi", "hi-en" -> "hi-IN"
        else -> "en-IN"
    }

    fun applyVoice(context: Context) {
        val t = tts ?: return
        if (!ttsReady) return
        try {
            t.setSpeechRate(VoicePrefs.speed)
            t.setPitch(VoicePrefs.pitch)
            if (VoicePrefs.voiceName.isNotBlank()) {
                t.voices?.firstOrNull { it.name == VoicePrefs.voiceName }?.let { v ->
                    t.voice = v
                }
            }
        } catch (_: Exception) {
        }
    }

    /** Pick the best installed voice for the reply language and use it. */
    fun useLanguageVoice(context: Context, lang: String) {
        VoicePrefs.setLanguage(context, lang)
        languageTag = engineTag(lang)
        val t = tts ?: return
        if (!ttsReady) return
        try {
            t.setLanguage(localeFor(lang))
            val wantedPrefix = if (lang == "en") "en" else "hi"
            val manual = VoicePrefs.voiceName
            val chosen = if (manual.isNotBlank()) voices.firstOrNull { it.name == manual }
            else {
                voices.filter { it.locale.startsWith(wantedPrefix, true) }
                    .minByOrNull { voiceRank(it.name) }
                    ?: voices.firstOrNull()
            }
            if (chosen != null) {
                t.voices?.firstOrNull { it.name == chosen.name }?.let { t.voice = it }
            }
            t.setSpeechRate(VoicePrefs.speed)
            t.setPitch(VoicePrefs.pitch)
        } catch (_: Exception) {
        }
    }

    private fun voiceRank(name: String): Int {
        val n = name.lowercase(Locale.ROOT)
        return when {
            n.contains("male") && !n.contains("female") -> 0
            n.contains("boy") -> 1
            n.contains("female") || n.contains("woman") -> 3
            else -> 2
        }
    }

    val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            main.post {
                speaking = true
                speakingNow = true
            }
        }

        override fun onDone(utteranceId: String?) {
            main.post {
                speaking = false
                speakingNow = speakQueue.isNotEmpty()
                if (speakQueue.isNotEmpty()) {
                    playNext()
                } else {
                    speakingNow = false
                    mouth = 0f
                }
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            onDone(utteranceId)
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            onDone(utteranceId)
        }

        override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
            main.post {
                if (speakingNow) {
                    // nudge the mouth while the engine reports progress
                    mouth = 0.45f + 0.35f * abs(start % 7 - 3) / 3f
                }
            }
        }
    }

    /** Speak a whole reply as queued sentences; never truncates. */
    fun speak(text: String, lang: String = VoicePrefs.language) {
        val ctx = appContext ?: return
        initTts()
        if (tts == null || !ttsReady) {
            main.post {
                speakQueue.addAll(splitSentences(text))
                if (!speakingNow) playNext()
            }
            return
        }
        main.post {
            useLanguageVoice(ctx, lang)
            speakQueue.addAll(splitSentences(text))
            if (!speaking && !speakingNow) {
                playNext()
            }
        }
    }

    private fun splitSentences(text: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        for (ch in text) {
            sb.append(ch)
            if (ch == '.' || ch == '!' || ch == '?' || ch == '\n' || ch == '।' || ch == '।') {
                val s = sb.toString().trim()
                if (s.isNotEmpty()) out.add(s)
                sb.setLength(0)
            }
        }
        val rest = sb.toString().trim()
        if (rest.isNotEmpty()) out.add(rest)
        if (out.isEmpty() && text.isNotBlank()) out.add(text.trim())
        return out
    }

    private fun playNext() {
        val t = tts ?: return
        val next = speakQueue.removeFirstOrNull()
        if (next == null) {
            speakingNow = false
            mouth = 0f
            return
        }
        val id = "utt_${utteranceCounter++}"
        speakingNow = true
        try {
            t.speak(next, TextToSpeech.QUEUE_ADD, Bundle(), id)
        } catch (_: Exception) {
            speakingNow = false
            mouth = 0f
        }
    }

    fun stopSpeaking() {
        main.post {
            speakQueue.clear()
            speakingNow = false
            mouth = 0f
            try {
                tts?.stop()
            } catch (_: Exception) {
            }
        }
    }

    fun shutdown() {
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        ttsReady = false
        stopListening()
    }

    // ---------------------------------------------------------------- listening

    fun canListen(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun startListening(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (!canListen(ctx)) {
            VoiceManager.error = "Microphone permission needed"
            return
        }
        main.post {
            if (!VoiceManager.listening) startRecognizer(ctx)
        }
    }

    fun toggleListening(context: Context) {
        if (VoiceManager.listening) stopListening() else startListening(context)
    }

    fun stopListening() {
        main.post {
            VoiceManager.listening = false
            VoiceManager.hearing = false
            try {
                recognizer?.stopListening()
                recognizer?.cancel()
                recognizer?.destroy()
            } catch (_: Exception) {
            }
            recognizer = null
            stopMeterInternal()
        }
    }

    private fun startRecognizer(context: Context) {
        stopMeterInternal()

        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            VoiceManager.error = "Speech recognition unavailable — using level meter"
            startMeterInternal(context)
            VoiceManager.listening = true
            return
        }

        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
        }

        val rec = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = rec
        VoiceManager.error = null
        VoiceManager.partialText = ""
        VoiceManager.finalText = ""
        VoiceManager.listening = true

        rec.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                VoiceManager.hearing = false
            }

            override fun onBeginningOfSpeech() {
                VoiceManager.hearing = true
            }

            override fun onRmsChanged(rmsdB: Float) {
                val v = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                VoiceManager.rms = v
            }

            override fun onBufferReceived(buffer: ByteArray?) {
            }

            override fun onEndOfSpeech() {
                VoiceManager.hearing = false
            }

            override fun onError(error: Int) {
                VoiceManager.listening = false
                VoiceManager.hearing = false
                VoiceManager.error = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "No speech matched"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission needed"
                    SpeechRecognizer.ERROR_NETWORK -> "Network error"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recognizer busy"
                    else -> "Recognition error $error"
                }
                try {
                    rec.destroy()
                } catch (_: Exception) {
                }
                if (recognizer === rec) recognizer = null
            }

            override fun onResults(results: Bundle?) {
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                VoiceManager.finalText = text
                VoiceManager.partialText = text
                VoiceManager.listening = false
                VoiceManager.hearing = false
                VoiceManager.rms = 0f
                try {
                    rec.destroy()
                } catch (_: Exception) {
                }
                if (recognizer === rec) recognizer = null
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                if (text.isNotBlank()) {
                    VoiceManager.partialText = text
                    VoiceManager.hearing = true
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {
            }
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }

        try {
            rec.startListening(intent)
        } catch (e: Exception) {
            VoiceManager.listening = false
            VoiceManager.error = "Could not start listening: ${e.message}"
            try {
                rec.destroy()
            } catch (_: Exception) {
            }
            if (recognizer === rec) recognizer = null
        }
    }

    // ---------------------------------------------------------- level meter fallback

    private fun startMeterInternal(context: Context) {
        if (meterRunning) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        try {
            val minBuf = AudioRecord.getMinBufferSize(
                16000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)
            val ar = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                16000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf
            )
            if (ar.state != AudioRecord.STATE_INITIALIZED) {
                ar.release()
                return
            }
            recorder = ar
            meterRunning = true
            ar.startRecording()

            meterThread = Thread {
                val buf = ShortArray(minBuf / 2)
                while (meterRunning) {
                    val n = try {
                        ar.read(buf, 0, buf.size)
                    } catch (_: Exception) {
                        -1
                    }
                    if (n <= 0) {
                        SystemClock.sleep(20)
                        continue
                    }
                    var sumSq = 0.0
                    for (i in 0 until n) {
                        val s = buf[i].toDouble()
                        sumSq += s * s
                    }
                    val rms = sqrt(sumSq / min(n, buf.size).coerceAtLeast(1)) / 32768.0
                    val level = (rms * 6.0).toFloat().coerceIn(0f, 1f)
                    main.post { VoiceManager.rms = level }
                    SystemClock.sleep(40)
                }
            }.apply {
                name = "hud-meter"
                start()
            }
        } catch (_: Exception) {
            meterRunning = false
        }
    }

    private fun stopMeterInternal() {
        meterRunning = false
        try {
            thread {
                meterThread?.join(200)
            }
        } catch (_: Exception) {
        }
        meterThread = null
        try {
            recorder?.stop()
            recorder?.release()
        } catch (_: Exception) {
        }
        recorder = null
        main.post { VoiceManager.rms = 0f }
    }

    /** Start/stop the foreground mic service according to the preference. */
    fun applyBackground(context: Context, on: Boolean) {
        VoicePrefs.setBackgroundMic(context, on)
        val intent = Intent(context, HudMicService::class.java)
        try {
            if (on) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } else {
                context.stopService(intent)
            }
        } catch (_: Exception) {
        }
    }
}

/** Foreground service that keeps the mic engine warm with a persistent notification. */
class HudMicService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var binding = false

    override fun onCreate() {
        super.onCreate()
        VoicePrefs.bind(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIF_ID, buildNotification())
        VoiceManager.serviceActive = true

        if (!binding) {
            binding = true
            VoicePrefs.bind(this)
        }
        VoiceEngine.bind(this)
        if (VoiceEngine.canListen(this)) {
            VoiceEngine.startListening(this)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        VoiceManager.serviceActive = false
        try {
            VoiceEngine.stopListening()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Jarvis listening",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps the assistant microphone ready"
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }

        val open = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            open,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            else PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stop = Intent(this, HudMicService::class.java).apply { action = ACTION_STOP }
        val piStop = PendingIntent.getService(
            this,
            1,
            stop,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            else PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Jarvis is listening")
            .setContentText("Background microphone ready")
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pi)
            .addAction(0, "Stop", piStop)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "hud_mic"
        const val NOTIF_ID = 4201
        const val ACTION_STOP = "com.example.jarvishud.STOP_MIC"
    }
}

package com.yuki.assistant

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Один голос синтеза речи: движок + имя голоса. */
class VoiceOption(
    val engine: String,
    val engineLabel: String,
    val name: String,
    val network: Boolean,
    val quality: Int,
) {
    val label: String
        get() {
            val q = when {
                quality >= 400 -> "★★★"
                quality >= 300 -> "★★"
                else -> "★"
            }
            val where = if (network) "онлайн" else "офлайн"
            return "$engineLabel · ${shortName()} · $where · $q"
        }

    private fun shortName(): String {
        // ru-ru-x-ruf-network → ruf; ru-RU-SMTf00 → SMTf00
        val parts = name.split('-')
        return when {
            name.contains("-x-") && parts.size >= 4 -> parts[3]
            parts.size >= 3 -> parts.drop(2).joinToString("-")
            else -> name
        }
    }
}

/** Собирает все русские голоса со всех установленных движков синтеза речи. */
object VoiceCatalog {
    private val main = Handler(Looper.getMainLooper())

    fun load(ctx: Context, done: (List<VoiceOption>) -> Unit) {
        val app = ctx.applicationContext
        val probe = TextToSpeech(app) { }
        val engines = try { probe.engines } catch (_: Exception) { emptyList() }
        try { probe.shutdown() } catch (_: Exception) {}
        val result = ArrayList<VoiceOption>()

        fun next(i: Int) {
            if (i >= engines.size) {
                done(result.sortedWith(compareByDescending<VoiceOption> { it.quality }.thenBy { it.engineLabel }.thenBy { it.name }))
                return
            }
            val e = engines[i]
            val holder = arrayOfNulls<TextToSpeech>(1)
            holder[0] = TextToSpeech(app, { status ->
                main.post {
                    val t = holder[0]
                    if (status == TextToSpeech.SUCCESS && t != null) {
                        try {
                            t.voices?.filter {
                                it.locale.language == "ru" &&
                                    !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
                            }?.forEach {
                                result.add(VoiceOption(e.name, e.label ?: e.name, it.name, it.isNetworkConnectionRequired, it.quality))
                            }
                        } catch (_: Exception) {}
                    }
                    try { t?.shutdown() } catch (_: Exception) {}
                    next(i + 1)
                }
            }, e.name)
        }
        next(0)
    }
}

/** Проигрывает пробную фразу выбранным голосом. */
class VoicePreview(ctx: Context) {
    private val app = ctx.applicationContext
    private val engines = HashMap<String, TextToSpeech>()
    private val ready = HashSet<String>()
    private val main = Handler(Looper.getMainLooper())

    fun play(opt: VoiceOption, pitch: Float, text: String = "…Привет. Я Ари. Буду рядом, если что.") {
        val existing = engines[opt.engine]
        if (existing != null && ready.contains(opt.engine)) {
            speak(existing, opt, pitch, text)
            return
        }
        if (existing != null) return   // ещё запускается
        val holder = arrayOfNulls<TextToSpeech>(1)
        holder[0] = TextToSpeech(app, { status ->
            main.post {
                val t = holder[0] ?: return@post
                if (status == TextToSpeech.SUCCESS) {
                    ready.add(opt.engine)
                    speak(t, opt, pitch, text)
                }
            }
        }, opt.engine)
        engines[opt.engine] = holder[0]!!
    }

    private fun speak(t: TextToSpeech, opt: VoiceOption, pitch: Float, text: String) {
        try {
            t.stop()
            t.language = Locale("ru", "RU")
            t.voices?.firstOrNull { it.name == opt.name }?.let { t.voice = it }
            t.setPitch(pitch)
            t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "preview")
        } catch (_: Exception) {}
    }

    fun shutdown() {
        for (t in engines.values) try { t.stop(); t.shutdown() } catch (_: Exception) {}
        engines.clear()
        ready.clear()
    }
}

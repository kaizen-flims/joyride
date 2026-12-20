package inc.`fun`.joyride

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.widget.ArrayAdapter
import android.widget.Toast
import java.util.Locale

private const val KEY = "replyVoice"
private fun Context.preferences() = getSharedPreferences("setup", Context.MODE_PRIVATE)

// A voice name is unique only within its engine. Never substitute another engine or a network voice.
private class ReplyVoice(context: Context, loaded: (List<Voice>) -> Unit) : AutoCloseable {
    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    private var engineName: String? = null

    init {
        engine = try {
            TextToSpeech(context.applicationContext) { status ->
                // Some engines report failure before the constructor returns.
                main.post {
                    val tts = engine ?: return@post
                    val voices = runCatching {
                        if (status != TextToSpeech.SUCCESS) return@runCatching emptyList<Voice>()
                        engineName = tts.defaultEngine ?: return@runCatching emptyList<Voice>()
                        tts.voices.orEmpty().filter {
                            !it.isNetworkConnectionRequired &&
                                TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
                        }
                    }.getOrDefault(emptyList())
                    loaded(voices)
                }
            }
        } catch (_: RuntimeException) {
            main.post { loaded(emptyList()) }
            null
        }
    }

    fun id(voice: Voice) = "$engineName/${voice.name}"

    fun speak(voice: Voice, text: String): Boolean {
        val tts = engine ?: return false
        return runCatching {
            if (tts.setVoice(voice) != TextToSpeech.SUCCESS) return false
            speechChunks(text, TextToSpeech.getMaxSpeechInputLength()).forEachIndexed { i, part ->
                val mode = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                if (tts.speak(part, mode, null, "reply-$i") != TextToSpeech.SUCCESS) return false
            }
            true
        }.getOrDefault(false)
    }

    fun stop() { runCatching { engine?.stop() } }

    override fun close() {
        main.removeCallbacksAndMessages(null)
        stop()
        runCatching { engine?.shutdown() }
        engine = null
    }
}

// Banner text can exceed the per-utterance limit. Prefer word boundaries and keep surrogate pairs intact.
internal fun speechChunks(text: String, limit: Int): List<String> = buildList {
    require(limit >= 2)
    var start = 0
    while (start < text.length) {
        var end = minOf(start + limit, text.length)
        if (end < text.length) {
            val space = text.lastIndexOf(' ', end - 1)
            if (space > start) end = space + 1
            else if (text[end - 1].isHighSurrogate()) end--
        }
        add(text.substring(start, end))
        start = end
    }
}

internal fun chooseReplyVoice(activity: Activity): AlertDialog {
    val settings = activity.preferences()
    val saved = settings.getString(KEY, null)
    val rows = ArrayAdapter<String>(activity, android.R.layout.simple_list_item_single_choice)
    rows.add(activity.getString(R.string.voice_off))
    var choices = emptyList<Voice>()
    var selected = saved
    lateinit var preview: ReplyVoice
    val dialog = AlertDialog.Builder(activity).setTitle(R.string.loading_voices)
        .setSingleChoiceItems(rows, if (saved == null) 0 else -1) { _, index ->
            preview.stop()
            val voice = choices.getOrNull(index - 1)
            selected = voice?.let(preview::id)
            if (voice != null && !preview.speak(voice, activity.getString(R.string.greeting))) {
                Toast.makeText(activity, R.string.voice_unavailable, Toast.LENGTH_SHORT).show()
            }
        }
        .setNegativeButton(android.R.string.cancel, null)
        .setPositiveButton(android.R.string.ok) { _, _ ->
            VoiceSettings(activity).remove()
            settings.edit().putString(KEY, selected).apply()
        }
        .setOnDismissListener { preview.close() }
        .show()
    preview = ReplyVoice(activity) { voices ->
        if (!dialog.isShowing) return@ReplyVoice
        val language = Locale.getDefault().language
        choices = voices.sortedWith(compareBy({ it.locale.language != language }, { it.locale.displayName }, { it.name }))
        rows.addAll(choices.map { "${it.locale.displayName} · ${it.name}" })
        dialog.setTitle(if (choices.isEmpty()) R.string.no_voices else R.string.reply_voice)
        val index = choices.indexOfFirst { preview.id(it) == selected } + 1
        dialog.listView.setItemChecked(index, true)
        dialog.listView.setSelection(index)
        if (index == 0) selected = null
    }
    return dialog
}

// The visible banner can change or disappear while the speech engine is starting.
internal class SpokenReplies(private val onExpire: () -> Unit = {}, private val stop: () -> Unit) {
    private var current: String? = null
    private var speak: ((String) -> Unit)? = null
    private var playing = false

    fun ready(play: (String) -> Unit) {
        speak = {
            playing = true
            play(it)
        }
        current?.let { speak?.invoke(it) }
    }

    fun show(value: String) {
        val text = value.trim()
        if (text == current || text.isEmpty()) return
        current = text
        speak?.invoke(text)
    }

    // Let an utterance finish after the banner times out, but never start it late.
    fun expire() {
        onExpire()
        current = null
    }

    fun clear() {
        if (playing) stop()
        playing = false
        current = null
    }
}

internal interface ReplyReader : AutoCloseable {
    val replies: SpokenReplies

    companion object {
        fun open(context: Context): ReplyReader? {
            val settings = VoiceSettings(context)
            settings.voice?.let { return OpenAiSpeech(context, it, settings::read) }
            return context.preferences().getString(KEY, null)?.let { DeviceReader(context, it) }
        }
    }
}

private class DeviceReader(context: Context, id: String) : ReplyReader {
    private val voice: ReplyVoice = ReplyVoice(context) { voices -> select(voices, id, context) }
    override val replies = SpokenReplies(stop = voice::stop)

    private fun select(voices: List<Voice>, id: String, context: Context) {
        val selected = voices.firstOrNull { voice.id(it) == id }
        if (selected == null) {
            Toast.makeText(context, R.string.voice_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        replies.ready { text ->
            if (!voice.speak(selected, text)) voice.stop()
        }
    }

    override fun close() = voice.close()
}

package inc.`fun`.joyride

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties.*
import android.text.InputType
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.*
import inc.`fun`.joyride.art.dp
import kotlinx.coroutines.*
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

/** The user supplies a personal key. Never use ChatGPT sign-in tokens for narration. */
internal class VoiceSettings(context: Context) {
    companion object {
        const val KEY = "speechKey"
        const val VOICE = "speechVoice"
        private const val ALIAS = "joyride.speech"
    }

    // Cleared on sign-out along with the rest of this account's preferences.
    private val account = context.getSharedPreferences("account", Context.MODE_PRIVATE)
    val voice get() = account.getString(VOICE, null)?.takeIf { account.contains(KEY) && it in SpeechRequest.voices }

    private fun wrappingKey(): java.security.Key {
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return keys.getKey(ALIAS, null) ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(ALIAS, PURPOSE_ENCRYPT or PURPOSE_DECRYPT)
                .setBlockModes(BLOCK_MODE_GCM).setEncryptionPaddings(ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    fun read(): String {
        val data = Base64.getDecoder().decode(requireNotNull(account.getString(KEY, null)))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, wrappingKey(), GCMParameterSpec(128, data.copyOf(12)))
        return String(cipher.doFinal(data, 12, data.size - 12), Charsets.UTF_8)
    }

    suspend fun save(name: String, replacement: String) {
        require(name in SpeechRequest.voices)
        val edit = account.edit()
        if (replacement.isNotEmpty()) {
            val encrypted = withContext(Dispatchers.IO) {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, wrappingKey())
                Base64.getEncoder().encodeToString(cipher.iv + cipher.doFinal(replacement.toByteArray()))
            }
            edit.putString(KEY, encrypted)
        } else check(account.contains(KEY))
        edit.putString(VOICE, name).apply()
    }

    fun remove() = account.edit().remove(KEY).remove(VOICE).apply()
}

internal fun voiceSettings(activity: Activity, first: Boolean, offline: () -> Unit): AlertDialog = with(activity) {
    val settings = VoiceSettings(this)
    val saved = settings.voice
    val panel = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(24), dp(12), dp(24), dp(4))
    }
    panel.addView(TextView(this).apply { setText(R.string.voice_notice) })
    val key = EditText(this).apply {
        hint = getString(if (saved == null) R.string.voice_key else R.string.voice_replace)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        isSingleLine = true
        isSaveEnabled = false
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_ACTION_DONE
    }
    panel.addView(key)
    val voices = SpeechRequest.voices
    val picker = Spinner(this).apply {
        contentDescription = getString(R.string.reply_voice)
        adapter = ArrayAdapter(this@with, android.R.layout.simple_spinner_dropdown_item,
            voices.map { it.replaceFirstChar(Char::uppercaseChar) })
        setSelection(voices.indexOf(saved).coerceAtLeast(0))
        minimumHeight = dp(48)
    }
    panel.addView(picker)
    val play = Button(this).apply { setText(R.string.voice_preview) }
    panel.addView(play)
    val device = Button(this).apply { setText(R.string.voice_device) }
    panel.addView(device)
    var preview: OpenAiSpeech? = null
    val scope = MainScope()
    val builder = AlertDialog.Builder(this).setTitle(R.string.reply_voice)
        .setView(ScrollView(this).apply { addView(panel) })
        .setNegativeButton(if (first) R.string.voice_skip else android.R.string.cancel, null)
        .setPositiveButton(if (saved == null) R.string.voice_enable else R.string.voice_save, null)
        .setOnDismissListener {
            scope.cancel()
            preview?.close()
            preview = null
            key.text.clear()
        }
    if (saved != null) builder.setNeutralButton(R.string.voice_remove) { _, _ -> settings.remove() }
    val dialog = builder.create()
    dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    dialog.show()
    device.setOnClickListener {
        dialog.dismiss()
        offline()
    }
    fun input(): String? {
        val value = key.text.toString().trim()
        if (value.isEmpty() && saved != null) return value
        if (!value.startsWith("sk-") || value.length <= 3 || value.any { it.code !in 33..126 }) {
            key.error = getString(R.string.voice_key_invalid)
            return null
        }
        return value
    }
    play.setOnClickListener {
        val value = input() ?: return@setOnClickListener
        preview?.close()
        preview = OpenAiSpeech(applicationContext, voices[picker.selectedItemPosition]) {
            value.ifEmpty { settings.read() }
        }.also { it.replies.show(getString(R.string.greeting)) }
    }
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { button ->
        val value = input() ?: return@setOnClickListener
        val name = voices[picker.selectedItemPosition]
        button.isEnabled = false
        scope.launch {
            try {
                settings.save(name, value)
                getSharedPreferences("setup", Context.MODE_PRIVATE).edit().remove("replyVoice").apply()
                dialog.dismiss()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                button.isEnabled = true
                key.error = getString(R.string.voice_store_error)
            }
        }
    }
    dialog
}

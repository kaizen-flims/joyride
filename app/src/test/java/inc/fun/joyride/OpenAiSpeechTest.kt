package inc.`fun`.joyride

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.URL
import java.security.cert.Certificate
import javax.net.ssl.HttpsURLConnection

class OpenAiSpeechTest {
    private fun reply(transcript: String, finish: String = "stop"): JSONObject {
        val audio = JSONObject().put("transcript", transcript).put("data", "AQID")
        val choice = JSONObject().put("finish_reason", finish).put("message", JSONObject().put("audio", audio))
        return JSONObject().put("choices", JSONArray().put(choice))
    }

    private class Fake(private val status: Int, private val result: String) :
        HttpsURLConnection(URL("https://example.invalid")) {
        val posted = ByteArrayOutputStream()
        override fun getOutputStream() = posted
        override fun getResponseCode() = status
        override fun getInputStream() = result.byteInputStream()
        override fun connect() = error("No network")
        override fun disconnect() {}
        override fun usingProxy() = false
        override fun getCipherSuite() = "test"
        override fun getLocalCertificates(): Array<Certificate>? = null
        override fun getServerCertificates(): Array<Certificate> = emptyArray()
    }

    @Test fun onlyTheCurrentBannerAndNarrationInstructionsArePosted() {
        val text = "Which one?\nTap \"Start\" 🎧"
        val http = Fake(200, reply(text).toString())
        val data = SpeechRequest.fetch(http, "test-only-secret", text, "marin")
        assertArrayEquals(byteArrayOf(1, 2, 3), data)
        assertFalse(http.instanceFollowRedirects)
        assertFalse(http.useCaches)
        assertEquals("POST", http.requestMethod)
        assertEquals("Bearer test-only-secret", http.getRequestProperty("Authorization"))
        val raw = http.posted.toString("UTF-8")
        assertFalse(raw.contains("test-only-secret"))
        val body = JSONObject(raw)
        assertEquals(setOf("messages", "model", "modalities", "audio", "store"), body.keys().asSequence().toSet())
        assertFalse(body.getBoolean("store"))
        assertEquals("marin", body.getJSONObject("audio").getString("voice"))
        val messages = body.getJSONArray("messages")
        assertEquals(2, messages.length())
        assertEquals("system", messages.getJSONObject(0).getString("role"))
        assertEquals(text, messages.getJSONObject(1).getString("content"))
    }

    @Test fun wrongWordsAndIncompleteAudioAreNeverPlayed() {
        val text = "Do not press this button"
        assertThrows(IllegalStateException::class.java) { SpeechRequest.audio(reply("Press this button"), text) }
        assertThrows(IllegalStateException::class.java) { SpeechRequest.audio(reply(text, "length"), text) }
        assertArrayEquals(byteArrayOf(1,2,3), SpeechRequest.audio(reply("Do not  press\nthis button"), text))
    }

    @Test fun redirectsAndErrorsDoNotFallThroughToAudioOrLogTheErrorBody() {
        for (code in listOf(302, 401, 403, 429, 500)) {
            val http = Fake(code, "private error detail")
            val failure = assertThrows(SpeechRequest.Rejected::class.java) {
                SpeechRequest.fetch(http, "example", "Hello", "cedar")
            }
            assertEquals(code, failure.status)
            assertNull(failure.message)
            assertFalse(http.instanceFollowRedirects)
        }
    }

    @Test fun invalidInputsAreRejectedBeforeSending() {
        for ((text, voice) in listOf(" " to "ash", "x".repeat(8193) to "ash", "Hello" to "unknown")) {
            val http = Fake(200, "")
            assertThrows(IllegalArgumentException::class.java) { SpeechRequest.fetch(http, "example", text, voice) }
            assertEquals(0, http.posted.size())
        }
    }

    @Test fun expiryCancelsPendingAudioWhileWindowChangesStopAllPlayback() {
        val events = mutableListOf<String>()
        val replies = SpokenReplies(onExpire = { events.add("drop pending") }, stop = { events.add("stop") })
        replies.ready { events.add(it) }
        replies.show("Hello")
        replies.expire()
        replies.clear()
        assertEquals(listOf("Hello", "drop pending", "stop"), events)
    }
}

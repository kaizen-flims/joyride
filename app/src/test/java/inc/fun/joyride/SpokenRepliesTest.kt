package inc.`fun`.joyride

import org.junit.Assert.*
import org.junit.Test

class SpokenRepliesTest {
    private val events = mutableListOf<String>()
    private val replies = SpokenReplies { events.add("stop") }

    @Test fun onlyTheLatestVisibleReplySurvivesStartup() {
        replies.show("First")
        replies.show("Second")
        replies.ready { events.add(it) }
        assertEquals(listOf("Second"), events)
    }

    @Test fun clearingBeforeStartupPreventsLatePlayback() {
        replies.show("Old window")
        replies.clear()
        replies.ready { events.add(it) }
        assertTrue(events.isEmpty())
        replies.show("New window")
        assertEquals(listOf("New window"), events)
    }

    @Test fun repeatingABannerDoesNotRestartItUntilDismissed() {
        replies.ready { events.add(it) }
        replies.show("  Which one? ")
        replies.show("Which one?")
        replies.show(" ")
        replies.clear()
        replies.clear()
        replies.show("Which one?")
        assertEquals(listOf("Which one?", "stop", "Which one?"), events)
    }

    @Test fun expiryDropsPendingSpeechButLetsLongRepliesFinishUntilWindowChanges() {
        replies.show("Expired")
        replies.expire()
        replies.ready { events.add(it) }
        replies.show("Long reply")
        replies.expire()
        assertEquals(listOf("Long reply"), events)
        replies.clear()
        assertEquals(listOf("Long reply", "stop"), events)
    }

    @Test fun longRepliesKeepWordsAndSurrogatePairsIntact() {
        assertEquals(listOf("Tap ", "here"), speechChunks("Tap here", 6))
        assertEquals(listOf("ab", "🎧c"), speechChunks("ab🎧c", 3))
        val text = "a".repeat(8192)
        val chunks = speechChunks(text, 4000)
        assertEquals(listOf(4000, 4000, 192), chunks.map { it.length })
        assertEquals(text, chunks.joinToString(""))
    }
}

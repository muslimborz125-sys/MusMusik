package com.musmusik.app

import android.app.Application
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class QueueMutationTest {
    private val engine = PlayerEngine
    private fun start() {
        val app = RuntimeEnvironment.getApplication()
        ReflectionHelpers.setStaticField(PlayerEngine::class.java, "appContext", app)
        if (engine.isShuffled()) engine.toggleShuffle()
        engine.setQueue(listOf("A","B","A","C"),listOf("first","second","third","last"),2)
        engine.toggleShuffle()
        assertEquals("third", engine.queueTitleAt(0))
    }

    @Test fun restoreCurrentOccurrence() {
        start()
        engine.toggleShuffle()
        assertEquals(2,engine.queuePos)
    }

    @Test fun insertAndAppendWhileShuffled() {
        start()
        engine.insertAfterCurrent("D","next")
        engine.addToQueueEnd("E","end")
        engine.toggleShuffle()
        assertEquals(listOf("A","B","A","D","C","E"),engine.queueSnapshot())
    }

    @Test fun removeDuplicateWhileShuffled() {
        start()
        engine.removeFromQueue((1..3).first { engine.queueTitleAt(it) == "first" })
        engine.toggleShuffle()
        assertEquals(listOf("B","A","C"),engine.queueSnapshot())
        assertEquals(1,engine.queuePos)
    }

    @Test fun rapidShufflePreservesIdsAcrossMutations() {
        start()
        val current = engine.occurrenceAt(0)
        val duplicate = (1..3).first { engine.queueTitleAt(it) == "first" }
        val removeId = engine.occurrenceAt(duplicate)
        repeat(13) {
            engine.toggleShuffle()
            assertEquals(current,engine.occurrenceAt(engine.queuePos))
        }
        engine.removeFromQueue(engine.indexOfOccurrence(removeId))
        assertEquals(-1,engine.indexOfOccurrence(removeId))
        assertEquals("third",engine.queueTitleAt(engine.queuePos))
        engine.setQueue(listOf("Z"),0)
        engine.toggleShuffle()
        engine.addToQueueEnd("B","second")
        engine.toggleShuffle()
        assertEquals(listOf("Z","B"),engine.queueSnapshot())
    }
}

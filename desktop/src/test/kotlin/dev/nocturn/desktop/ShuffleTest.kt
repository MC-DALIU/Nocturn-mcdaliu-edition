package dev.nocturn.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShuffleTest {
    private fun tracks(count: Int) = (1..count).map { Track("歌 $it", "歌手", id = it.toLong()) }

    @Test
    fun `shuffle bag does not repeat a track until the cycle is exhausted`() {
        val queue = tracks(6)
        val state = ShuffleState()
        var current = queue.first()
        val seen = linkedSetOf(current.key)
        state.remember(current)
        repeat(queue.size - 1) {
            val next = assertNotNull(state.next(queue, current))
            assertTrue(seen.add(next.key), "重复播放了 ${next.title}")
            current = next
            state.remember(current)
        }
        assertEquals(queue.size, seen.size)
    }

    @Test
    fun `previous follows the played history instead of drawing a random track`() {
        val queue = tracks(4)
        val state = ShuffleState()
        val a = queue[0]
        val b = queue[1]
        state.remember(a)
        state.remember(b)
        assertEquals(b, state.previous(queue))
        assertEquals(a, state.previous(queue))
        assertNull(state.previous(queue))
    }
}

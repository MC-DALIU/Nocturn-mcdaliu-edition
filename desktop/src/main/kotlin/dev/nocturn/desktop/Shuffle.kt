package dev.nocturn.desktop

/**
 * Shuffle navigation with a no-repeat bag and a back stack.
 * The bag is refilled only after every queued track has been used in the current cycle;
 * the back stack makes Previous return to the actually played track instead of drawing another random one.
 */
internal class ShuffleState {
    private val history = ArrayDeque<String>()
    private var remaining: List<Track> = emptyList()

    fun reset() {
        history.clear()
        remaining = emptyList()
    }

    fun remember(track: Track?) {
        val key = track?.key ?: return
        history.remove(key)
        history.addLast(key)
        if (history.size > 1000) history.removeFirst()
    }

    fun discard(track: Track?) {
        val key = track?.key ?: return
        remaining = remaining.filterNot { it.key == key }
    }

    fun next(queue: List<Track>, current: Track?): Track? {
        if (queue.isEmpty()) return null
        if (queue.size <= 1) return queue.firstOrNull()
        val available = queue.distinctBy { it.key }
        val keys = available.mapTo(HashSet()) { it.key }
        remaining = remaining.filter { it.key in keys && it.key != current?.key }
        if (remaining.isEmpty()) {
            val pool = available.filterNot { it.key == current?.key }
            if (pool.isEmpty()) return null
            val order = pool.shuffled()
            remaining = order.drop(1)
            return order.first()
        }
        val chosen = remaining.first()
        remaining = remaining.drop(1)
        return chosen
    }

    fun previous(queue: List<Track>): Track? {
        while (history.isNotEmpty()) {
            val key = history.removeLast()
            val track = queue.firstOrNull { it.key == key }
            if (track != null) return track
        }
        return null
    }
}

package com.zeal.app.domain

// The engine has only ever been run with one guest on a phone. The app starts one
// guest at a time and queues a second start until the first one stops.
// This class holds that decision so it can be tested without Android.
sealed interface StartDecision {
    data object Start : StartDecision
    data class Queued(val position: Int, val waitingForName: String?) : StartDecision
    data object AlreadyRunning : StartDecision
    data object AlreadyQueued : StartDecision
}

class StartQueue {
    private var activeId: String? = null
    private val waiting = ArrayDeque<String>()

    fun request(id: String, activeName: String? = null): StartDecision {
        if (activeId == id) return StartDecision.AlreadyRunning
        if (waiting.contains(id)) return StartDecision.AlreadyQueued
        if (activeId == null) {
            activeId = id
            return StartDecision.Start
        }
        waiting.addLast(id)
        return StartDecision.Queued(waiting.size, activeName)
    }

    // Frees the slot when this instance stops or fails. Returns the next queued id, if any.
    fun release(id: String): String? {
        if (activeId == id) {
            activeId = null
            return waiting.removeFirstOrNull()
        }
        waiting.remove(id)
        return null
    }

    // Removes an id that has not started yet. Returns true when it was queued.
    fun cancelQueued(id: String): Boolean = waiting.remove(id)

    // Pops the first waiting id without touching the active slot.
    fun takeNextWaiting(): String? = waiting.removeFirstOrNull()

    fun active(): String? = activeId

    fun queued(): List<String> = waiting.toList()

    fun isQueued(id: String): Boolean = waiting.contains(id)

    fun clear() {
        activeId = null
        waiting.clear()
    }

    companion object {
        const val ONE_AT_A_TIME = "The engine runs one guest at a time."

        // One plain sentence that tells the user the second guest is queued, not running.
        fun queuedNotice(name: String, activeName: String?): String {
            val who = activeName?.takeIf { it.isNotBlank() } ?: "the running guest"
            return "$ONE_AT_A_TIME $name is queued and will start when $who stops."
        }
    }
}

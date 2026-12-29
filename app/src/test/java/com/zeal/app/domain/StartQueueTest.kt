package com.zeal.app.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class StartQueueTest {

    @Test
    fun `first instance starts and a second one is queued with a plain notice`() {
        val q = StartQueue()
        assertThat(q.request("a", null)).isEqualTo(StartDecision.Start)
        assertThat(q.active()).isEqualTo("a")

        val second = q.request("b", "Guest A")
        assertThat(second).isEqualTo(StartDecision.Queued(position = 1, waitingForName = "Guest A"))
        assertThat(q.active()).isEqualTo("a")
        assertThat(q.queued()).containsExactly("b")
        assertThat(q.request("b", "Guest A")).isEqualTo(StartDecision.AlreadyQueued)
        assertThat(q.request("a", null)).isEqualTo(StartDecision.AlreadyRunning)

        val notice = StartQueue.queuedNotice("Guest B", "Guest A")
        assertThat(notice).isEqualTo("The engine runs one guest at a time. Guest B is queued and will start when Guest A stops.")
    }

    @Test
    fun `release hands over the slot to the next queued instance in order`() {
        val q = StartQueue()
        q.request("a", null)
        q.request("b", "A")
        q.request("c", "A")
        assertThat(q.queued()).containsExactly("b", "c").inOrder()

        assertThat(q.release("a")).isEqualTo("b")
        assertThat(q.active()).isNull()
        // b is no longer queued and can now take the slot
        assertThat(q.request("b", null)).isEqualTo(StartDecision.Start)
        assertThat(q.release("b")).isEqualTo("c")
        assertThat(q.request("c", null)).isEqualTo(StartDecision.Start)
        assertThat(q.release("c")).isNull()
    }

    @Test
    fun `stopping a queued instance removes it and does not disturb the active one`() {
        val q = StartQueue()
        q.request("a", null)
        q.request("b", "A")
        q.request("c", "A")
        assertThat(q.cancelQueued("b")).isTrue()
        assertThat(q.queued()).containsExactly("c")
        assertThat(q.active()).isEqualTo("a")
        // Releasing a queued id does not free the active slot
        assertThat(q.release("c")).isNull()
        assertThat(q.active()).isEqualTo("a")
        assertThat(q.takeNextWaiting()).isNull()
        assertThat(q.release("a")).isNull()
        assertThat(q.active()).isNull()
    }
}

package com.zeal.app.domain

import java.util.Locale

// State of the floating side control bar: collapsed or open, and where the tab sits
// on the screen edge (0 = top, 1 = bottom). Persisted as one plain string.
data class SideBarState(
    val expanded: Boolean = false,
    val positionFraction: Float = 0.5f,
) {
    fun normalized(): SideBarState = copy(positionFraction = positionFraction.coerceIn(0f, 1f))

    fun withExpanded(value: Boolean): SideBarState = copy(expanded = value).normalized()

    fun withPosition(fraction: Float): SideBarState = copy(positionFraction = fraction.coerceIn(0f, 1f))

    fun encode(): String = "${if (expanded) 1 else 0}:${String.format(Locale.ROOT, "%.4f", positionFraction.coerceIn(0f, 1f))}"

    companion object {
        const val DEFAULT = "0:0.5000"

        fun decode(text: String?): SideBarState {
            val parts = text?.trim()?.split(':')
            if (parts == null || parts.size != 2) return SideBarState()
            val expanded = when (parts[0]) {
                "1" -> true
                "0" -> false
                else -> return SideBarState()
            }
            val pos = parts[1].toFloatOrNull() ?: return SideBarState()
            return SideBarState(expanded = expanded, positionFraction = pos.coerceIn(0f, 1f))
        }
    }
}

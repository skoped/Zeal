package com.zeal.app.domain

import java.util.Locale

enum class SideBarEdge(val stored: String) {
    RIGHT("right"),
    LEFT("left");

    fun opposite(): SideBarEdge = if (this == RIGHT) LEFT else RIGHT

    companion object {
        fun fromStored(value: String?): SideBarEdge? =
            entries.firstOrNull { it.stored.equals(value?.trim(), ignoreCase = true) }
    }
}

// State of the floating side control bar: collapsed or open, which screen edge it sits
// on, and where the tab sits on that edge (0 = top, 1 = bottom). Persisted as one string.
data class SideBarState(
    val expanded: Boolean = false,
    val positionFraction: Float = 0.5f,
    val edge: SideBarEdge = SideBarEdge.RIGHT,
) {
    fun normalized(): SideBarState = copy(positionFraction = positionFraction.coerceIn(0f, 1f))

    fun withExpanded(value: Boolean): SideBarState = copy(expanded = value).normalized()

    fun withPosition(fraction: Float): SideBarState = copy(positionFraction = fraction.coerceIn(0f, 1f))

    fun withEdge(value: SideBarEdge): SideBarState = copy(edge = value)

    fun encode(): String =
        "${if (expanded) 1 else 0}:${String.format(Locale.ROOT, "%.4f", positionFraction.coerceIn(0f, 1f))}:${edge.stored}"

    companion object {
        const val DEFAULT = "0:0.5000:right"

        fun decode(text: String?): SideBarState {
            val parts = text?.trim()?.split(':')
            if (parts == null || parts.size !in 2..3) return SideBarState()
            val expanded = when (parts[0]) {
                "1" -> true
                "0" -> false
                else -> return SideBarState()
            }
            val pos = parts[1].toFloatOrNull() ?: return SideBarState()
            // Old two-part values had no edge; they stay on the right edge.
            val edge = if (parts.size == 3) {
                SideBarEdge.fromStored(parts[2]) ?: return SideBarState()
            } else {
                SideBarEdge.RIGHT
            }
            return SideBarState(
                expanded = expanded,
                positionFraction = pos.coerceIn(0f, 1f),
                edge = edge,
            )
        }
    }
}

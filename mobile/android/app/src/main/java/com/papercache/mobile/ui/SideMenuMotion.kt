package com.papercache.mobile.ui

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

internal enum class MenuEdge {
    LEFT, RIGHT;

    fun inward(deltaX: Float): Float = if (this == LEFT) deltaX else -deltaX
}

internal enum class SidePull { AWAIT, OPEN, REJECT }

internal fun classifySidePull(inward: Float, deltaY: Float, slop: Float, openAt: Float): SidePull {
    val vertical = abs(deltaY)
    return when {
        inward <= -slop -> SidePull.REJECT
        vertical > maxOf(slop * 2f, abs(inward) * 1.6f) -> SidePull.REJECT
        inward >= openAt && vertical <= maxOf(slop, inward * 0.9f) -> SidePull.OPEN
        else -> SidePull.AWAIT
    }
}

internal fun canScrubFrom(y: Float, top: Float, bottom: Float, above: Int, below: Int, step: Float): Boolean =
    y >= top + above * step && y <= bottom - below * step

/** A relative detent with hysteresis so a thumb paused at a boundary does not buzz. */
internal fun scrubbedIndex(
    deltaY: Float,
    aboveStep: Float,
    belowStep: Float,
    originIndex: Int,
    previous: Int,
    lastIndex: Int,
): Int {
    val step = if (deltaY < 0) aboveStep else belowStep
    val position = (originIndex + deltaY / step).coerceIn(0f, lastIndex.toFloat())
    return when {
        position >= previous + 0.64f -> floor(position + 0.36f).toInt()
        position <= previous - 0.64f -> ceil(position - 0.36f).toInt()
        else -> previous
    }.coerceIn(0, lastIndex)
}

package com.auto.ludu.engine

import com.auto.ludu.model.ClickPoint
import kotlin.math.abs

/**
 * Maps click coordinates safely across screen rotations and resolution changes.
 */
object CoordinateMapper {

    data class ResolvedPoint(val x: Float, val y: Float)

    fun resolve(point: ClickPoint, currentWidth: Int, currentHeight: Int): ResolvedPoint {
        val safeW = currentWidth.coerceAtLeast(1)
        val safeH = currentHeight.coerceAtLeast(1)
        val maxX = (safeW - 1).toFloat().coerceAtLeast(0f)
        val maxY = (safeH - 1).toFloat().coerceAtLeast(0f)

        val sameSize = abs(point.screenWidth - safeW) <= 1 && abs(point.screenHeight - safeH) <= 1
        val rawX = if (sameSize) point.x else point.normalizedX.coerceIn(0f, 1f) * maxX
        val rawY = if (sameSize) point.y else point.normalizedY.coerceIn(0f, 1f) * maxY

        return ResolvedPoint(
            x = rawX.coerceIn(0f, maxX),
            y = rawY.coerceIn(0f, maxY),
        )
    }

    fun normalize(x: Float, y: Float, screenWidth: Int, screenHeight: Int): Pair<Float, Float> {
        val maxX = (screenWidth.coerceAtLeast(1) - 1).toFloat().coerceAtLeast(1f)
        val maxY = (screenHeight.coerceAtLeast(1) - 1).toFloat().coerceAtLeast(1f)
        return Pair(
            (x / maxX).coerceIn(0f, 1f),
            (y / maxY).coerceIn(0f, 1f),
        )
    }

    fun clampPanelPosition(
        x: Int,
        y: Int,
        panelWidth: Int,
        panelHeight: Int,
        screenWidth: Int,
        screenHeight: Int,
    ): Pair<Int, Int> {
        val maxX = (screenWidth - panelWidth).coerceAtLeast(0)
        val maxY = (screenHeight - panelHeight).coerceAtLeast(0)
        return Pair(
            x.coerceIn(0, maxX),
            y.coerceIn(0, maxY),
        )
    }
}

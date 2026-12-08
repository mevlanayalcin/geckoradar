package com.geckoradar.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.geckoradar.ui.theme.DangerCoral
import com.geckoradar.ui.theme.SolanaEmerald

@Composable
fun SparklineCanvas(
    values: List<Double>,
    modifier: Modifier = Modifier,
    height: Dp = 84.dp,
) {
    val clean = values.filter { it.isFinite() && it > 0.0 }
    val isPositive = clean.size >= 2 && clean.last() >= clean.first()
    val strokeColor = if (isPositive) SolanaEmerald else DangerCoral

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        if (clean.size < 2) return@Canvas
        val minVal = clean.minOrNull() ?: return@Canvas
        val maxVal = clean.maxOrNull() ?: return@Canvas
        val span = (maxVal - minVal).takeIf { it > 0.0 } ?: (minVal * 0.02).coerceAtLeast(1e-9)

        val stepX = size.width / (clean.size - 1).coerceAtLeast(1)
        val padY = 8f
        val usableH = (size.height - padY * 2f).coerceAtLeast(1f)

        val linePath = Path()
        val fillPath = Path()

        clean.forEachIndexed { idx, v ->
            val x = idx * stepX
            val norm = ((v - minVal) / span).toFloat().coerceIn(0f, 1f)
            val y = size.height - padY - (norm * usableH)
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(size.width, size.height)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(strokeColor.copy(alpha = 0.28f), Color.Transparent),
            ),
        )
        drawPath(
            path = linePath,
            color = strokeColor,
            style = Stroke(width = 4f, cap = StrokeCap.Round),
        )

        // Highlight latest point
        val lastNorm = ((clean.last() - minVal) / span).toFloat().coerceIn(0f, 1f)
        val lastY = size.height - padY - (lastNorm * usableH)
        drawCircle(color = strokeColor, radius = 6f, center = Offset(size.width, lastY))
    }
}

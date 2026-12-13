package ru.layerpilot.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import ru.layerpilot.ui.locale.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.layerpilot.ui.theme.NdotFamily

/**
 * Полоса прогресса Material 3 Expressive: тонкий трек с точкой на конце и волнистая
 * активная часть. Толщина и амплитуда берутся из настроек оформления.
 */
@Composable
fun WavyProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 10.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    animated: Boolean = false,
) {
    val style = LocalWaveStyle.current
    ExpressiveLinearProgress(
        progress = progress,
        modifier = modifier,
        height = height,
        color = color,
        trackColor = trackColor,
        animated = animated && style.animated,
        thickness = style.thickness,
        amplitude = style.amplitude,
    )
}

/**
 * Круговой датчик Material 3 Expressive: тонкое кольцо-трек и волнистая активная дуга,
 * внутри — проценты и подпись.
 */
@Composable
fun WaveGauge(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 132.dp,
    animated: Boolean = true,
    accent: Color = MaterialTheme.colorScheme.primary,
    wavy: Boolean = true,
    amplitudeLevel: Int = 1,
    speedLevel: Int = 1,
    thicknessLevel: Int = 1,
) {
    val target = progress.coerceIn(0f, 1f)
    val stroke = (size.value / 30f).dp.coerceIn(3.4.dp, 5.5.dp)
    // Уровни 0..2 — как в MD3 Loader: низкая/средняя/высокая.
    val amplitudes = floatArrayOf(0.6f, 1.0f, 1.5f)
    val speeds = floatArrayOf(35f, 70f, 130f)
    val thickness = floatArrayOf(0.83f, 1.0f, 1.33f)
    val amp = amplitudes[amplitudeLevel.coerceIn(0, 2)]
    val speed = speeds[speedLevel.coerceIn(0, 2)]
    val thick = thickness[thicknessLevel.coerceIn(0, 2)]
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        ExpressiveCircularProgress(
            progress = target,
            modifier = Modifier.size(size),
            strokeWidth = stroke,
            color = accent,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            animated = animated,
            amplitudeScale = amp,
            wavy = wavy,
            waveSpeedDeg = speed,
            thicknessScale = thick,
        )
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = (target * 100).toInt().toString(),
                fontFamily = NdotFamily,
                fontSize = (size.value * 0.30f).sp,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Text(
                text = "%",
                fontSize = (size.value * 0.12f).sp,
                lineHeight = (size.value * 0.12f).sp,
                fontWeight = FontWeight.Bold,
                color = accent,
                modifier = Modifier.padding(bottom = (size.value * 0.045f).dp),
            )
        }
    }
}

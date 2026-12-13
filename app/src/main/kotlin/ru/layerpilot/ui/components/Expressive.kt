@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package ru.layerpilot.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// ---------------------------------------------------------------------------------------------
// Стандартные индикаторы загрузки. Никаких внешних MD3-плагинов и волн.
// ---------------------------------------------------------------------------------------------

/** Обычный стабильный круговой индикатор Material 3. */
@Composable
fun ExpressiveLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    contained: Boolean = false,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    indicatorColor: Color = if (contained) MaterialTheme.colorScheme.onPrimaryContainer
    else MaterialTheme.colorScheme.primary,
    animated: Boolean = true,
) {
    val tint = if (animated) indicatorColor else indicatorColor.copy(alpha = 0.72f)
    if (contained) {
        Box(modifier.size(size), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(containerColor, radius = this.size.minDimension / 2f)
            }
            CircularProgressIndicator(
                modifier = Modifier.size(size * 0.62f),
                color = tint,
                strokeWidth = 3.dp,
            )
        }
    } else {
        CircularProgressIndicator(
            modifier = modifier.size(size),
            color = tint,
            strokeWidth = 3.dp,
        )
    }
}

/** Детерминированный индикатор: показывает конкретный прогресс. */
@Composable
fun ExpressiveLoadingIndicator(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    contained: Boolean = false,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    indicatorColor: Color = if (contained) MaterialTheme.colorScheme.onPrimaryContainer
    else MaterialTheme.colorScheme.primary,
) {
    val value = progress.coerceIn(0f, 1f)
    if (contained) {
        Box(modifier.size(size), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(containerColor, radius = this.size.minDimension / 2f)
            }
            CircularProgressIndicator(
                progress = { value },
                modifier = Modifier.size(size * 0.62f),
                color = indicatorColor,
                strokeWidth = 3.dp,
            )
        }
    } else {
        CircularProgressIndicator(
            progress = { value },
            modifier = modifier.size(size),
            color = indicatorColor,
            strokeWidth = 3.dp,
        )
    }
}

/** Спокойное стандартное кольцо без пульсации и рывков. */
@Composable
fun CalmLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
) {
    CircularProgressIndicator(
        modifier = modifier.size(size),
        color = color,
        trackColor = trackColor.copy(alpha = 0.45f),
        strokeWidth = (size.value * 0.085f).coerceIn(2f, 5f).dp,
    )
}

/** Компактный стандартный спиннер для кнопок и строк состояния. */
@Composable
fun ExpressiveSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    CircularProgressIndicator(
        modifier = modifier.size(size),
        color = color,
        strokeWidth = 2.dp,
    )
}

// ---------------------------------------------------------------------------------------------
// Линейный прогресс: тонкий трек с точкой на конце + волнистая активная часть.
// ---------------------------------------------------------------------------------------------

/**
 * Линейный индикатор Material 3 Expressive.
 *
 * Высота контейнера 10 dp, активная линия 4 dp, волна 3 dp, длина волны 40 dp —
 * как в спецификации M3. Волна включается только между 10 % и 95 %: в начале и в конце
 * линия остаётся прямой, чтобы не «дёргалась» на краях.
 */
@Composable
fun ExpressiveLinearProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 10.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    animated: Boolean = true,
    thickness: Float = 1f,
    amplitude: Float = 1f,
    showStop: Boolean = true,
) {
    val target = progress.coerceIn(0f, 1f)
    // Читаем анимации внутри draw-фазы, а не в композиции: волна не должна
    // пересобирать компонент 60/120 раз в секунду.
    val shownState = animateFloatAsState(target, tween(600, easing = LinearEasing), label = "linear")
    val wavePhaseState = if (animated) {
        rememberInfiniteTransition(label = "linear-wave").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1000, easing = LinearEasing)),
            label = "linear-phase",
        )
    } else {
        null
    }
    val targetAmplitude = if (target <= 0.1f || target >= 0.95f) 0f else amplitude.coerceIn(0f, 1.8f)
    val ampState = animateFloatAsState(targetAmplitude, tween(500), label = "linear-amp")

    Canvas(modifier.fillMaxWidth().height(height)) {
        val shown = shownState.value
        val amp = ampState.value
        val phase = wavePhaseState?.value ?: 0f
        val w = size.width
        val h = size.height
        val cy = h / 2f
        val activeStroke = min(4.dp.toPx() * thickness, h * 0.55f).coerceAtLeast(1f)
        val trackStroke = min(4.dp.toPx() * thickness, h * 0.55f).coerceAtLeast(1f) * 0.8f
        val wavelength = 40.dp.toPx()
        val capInset = activeStroke / 2f
        val gap = 4.dp.toPx()

        val progressPx = shown * w
        val activeEnd = (progressPx - capInset).coerceIn(0f, w - capInset)
        val activeStart = capInset
        val hasActive = progressPx > 0.5f

        // Трек с точкой на конце.
        if (showStop && shown < 0.995f) {
            val stopSize = min(4.dp.toPx() * thickness, trackStroke)
            val stopX = w - stopSize / 2f
            val trackFrom = if (hasActive) {
                (activeEnd + capInset + gap).coerceAtLeast(activeStart)
            } else {
                activeStart
            }
            if (trackFrom < stopX - stopSize) {
                drawLine(
                    color = trackColor,
                    start = Offset(trackFrom, cy),
                    end = Offset(stopX - stopSize / 2f - 1f, cy),
                    strokeWidth = trackStroke,
                    cap = StrokeCap.Round,
                )
            }
            drawCircle(
                color = color.copy(alpha = 0.72f),
                radius = stopSize / 2f,
                center = Offset(stopX, cy),
            )
        } else if (shown < 0.005f) {
            drawLine(
                color = trackColor,
                start = Offset(activeStart, cy),
                end = Offset(w - capInset, cy),
                strokeWidth = trackStroke,
                cap = StrokeCap.Round,
            )
        }

        if (!hasActive) return@Canvas

        // Активная часть. Совсем маленький прогресс — аккуратная точка.
        if (activeEnd - activeStart <= activeStroke * 0.75f) {
            drawCircle(
                color = color,
                radius = activeStroke / 2f,
                center = Offset(activeStart, cy),
            )
            return@Canvas
        }

        val amplitudePx = ((h - activeStroke) / 2f) * amp
        val path = Path()
        val phasePx = phase * wavelength
        var x = activeStart
        var first = true
        while (x <= activeEnd) {
            val y = if (amplitudePx > 0.01f) {
                cy + sin((x - phasePx) / wavelength * 2f * PI.toFloat()) * amplitudePx
            } else {
                cy
            }
            if (first) {
                path.moveTo(x, y)
                first = false
            } else {
                path.lineTo(x, y)
            }
            x += 1.4f
        }
        if (amplitudePx <= 0.01f) path.lineTo(activeEnd, cy)
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = activeStroke, cap = StrokeCap.Round),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Круговой прогресс: тонкое кольцо + волнистая активная дуга.
// ---------------------------------------------------------------------------------------------

/**
 * Круговой индикатор Material 3 Expressive: активная дуга «дышит» волной, трек — тонкое
 * кольцо с разрывом у концов дуги. Подходит и для маленьких спиннеров, и для больших датчиков.
 */
@Composable
fun ExpressiveCircularProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    strokeWidth: Dp = 4.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    animated: Boolean = true,
    amplitudeScale: Float = 1f,
    startAngle: Float = -90f,
    wavy: Boolean = true,
    waveSpeedDeg: Float = 70f,
    thicknessScale: Float = 1f,
) {
    val target = progress.coerceIn(0f, 1f)
    val shownState = animateFloatAsState(
        target,
        tween(650, easing = FastOutSlowInEasing),
        label = "circle",
    )
    // Скорость волны задаётся в градусах в секунду, как в MD3 Loader.
    // 0.6 — спокойный темп: волна заметно плывёт, но не «строчит».
    val phaseState = if (animated && wavy) {
        val periodMs = (600_000f / waveSpeedDeg.coerceAtLeast(1f))
            .roundToInt().coerceAtLeast(400)
        rememberInfiniteTransition(label = "circle-wave").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(periodMs, easing = LinearEasing)),
            label = "circle-phase",
        )
    } else {
        null
    }

    Canvas(modifier.size(size)) {
        val d = this.size.minDimension
        if (d <= 0f) return@Canvas
        val shown = shownState.value
        val stroke = (strokeWidth.toPx() * thicknessScale.coerceIn(0.5f, 1.6f))
            .coerceAtMost(d * 0.14f)
        val radius = (d / 2f - stroke / 2f - 1f).coerceAtLeast(1f)
        val center = Offset(d / 2f, d / 2f)
        val sweep = shown * 360f
        val gapDeg = if (sweep > 0.5f && sweep < 359.5f) {
            (4.dp.toPx() / (2f * PI.toFloat() * radius)) * 360f
        } else {
            0f
        }

        // Полупрозрачная дорожка оставшейся части.
        if (sweep < 359.5f) {
            val trackSweep = 360f - sweep - gapDeg * 2f
            if (trackSweep > 1f) {
                drawArc(
                    color = trackColor.copy(alpha = 0.55f),
                    startAngle = startAngle + sweep + gapDeg,
                    sweepAngle = trackSweep,
                    useCenter = false,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = Size(radius * 2f, radius * 2f),
                    style = Stroke(width = stroke * 0.9f, cap = StrokeCap.Round),
                )
            }
        }

        if (sweep < 0.5f) return@Canvas

        // Крупная и спокойная волна: на этом размере 4–10 периодов,
        // а не мелкая «пила» из 18 зубцов.
        val waves = (2f * PI.toFloat() * radius / 20.dp.toPx())
            .roundToInt().coerceIn(4, 10)
        // Ближе к 100% волна плавно выравнивается в ровное кольцо.
        val flat = ((1f - target) / 0.06f).coerceIn(0f, 1f)
        val amplitude = 1.6.dp.toPx() * amplitudeScale.coerceIn(0f, 2f) * flat
        val phaseRad = (phaseState?.value ?: 0f) * 2f * PI.toFloat()
        val steps = max(120, (sweep * 2f).toInt())
        val path = Path()
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val angleDeg = startAngle + sweep * t
            val angleRad = Math.toRadians(angleDeg.toDouble()).toFloat()
            // Волна не «стоит»: фаза сдвигает весь узор по кругу,
            // поэтому гребни плавно плывут вдоль кольца.
            val wave = if (wavy && amplitude > 0.05f) {
                sin(waves * (angleRad - phaseRad)) * amplitude
            } else {
                0f
            }
            val r = radius + wave
            val px = center.x + r * cos(angleRad)
            val py = center.y + r * sin(angleRad)
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
}

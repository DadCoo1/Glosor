package se.dadcoo.glosor.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import se.dadcoo.glosor.data.Grade
import kotlin.math.abs
import kotlin.random.Random

private val CardShape = RoundedCornerShape(10.dp)

/** Ett linjerat registerkort: rött huvudstreck, blå linjer, lätt papperskorn och mjuk skugga. */
@Composable
fun PaperCard(
    modifier: Modifier = Modifier,
    seed: Int = 0,
    elevation: Dp = 10.dp,
    paper: Color = Palette.Paper,
    ruled: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val specks = remember(seed) {
        val r = Random(seed)
        List(140) { Triple(r.nextFloat(), r.nextFloat(), r.nextFloat()) }
    }
    Box(
        modifier
            .shadow(elevation, CardShape, ambientColor = Color(0xFF6B5A3A), spotColor = Color(0xFF6B5A3A))
            .drawBehind {
                drawRect(Brush.linearGradient(listOf(paper, paper, Palette.PaperShade.copy(alpha = 0.6f)),
                    start = Offset.Zero, end = Offset(size.width, size.height)))
                specks.forEach { (x, y, a) ->
                    drawCircle(Color(0xFF8A7A5A).copy(alpha = 0.05f + a * 0.06f), radius = 0.6f + a * 1.1f,
                        center = Offset(x * size.width, y * size.height))
                }
                if (ruled) {
                    val top = size.height * 0.2f
                    drawLine(Palette.Margin.copy(alpha = 0.8f), Offset(0f, top), Offset(size.width, top), strokeWidth = 2.2f)
                    val step = 30.dp.toPx()
                    var y = top + step
                    while (y < size.height - 6f) {
                        drawLine(Palette.Rule.copy(alpha = 0.55f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1.4f)
                        y += step
                    }
                }
            },
        content = content,
    )
}

/**
 * Gloskort som vänds med en 3D-animation när man trycker, och som kan svepas
 * åt höger (Kan) eller vänster (Kan inte) när det är vänt.
 */
@Composable
fun FlipCard(
    flipped: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    seed: Int = 0,
    swipeEnabled: Boolean = false,
    onSwipe: (Grade) -> Unit = {},
    front: @Composable BoxScope.() -> Unit,
    back: @Composable BoxScope.() -> Unit,
) {
    val rotation by animateFloatAsState(
        targetValue = if (flipped) 180f else 0f,
        animationSpec = tween(520, easing = FastOutSlowInEasing), label = "flip",
    )
    val density = LocalDensity.current.density
    val tilt = remember(seed) { Random(seed).nextFloat() * 3f - 1.5f }
    val dragX = remember(seed) { Animatable(0f) }
    val scope = rememberCoroutineScope()

    Box(
        modifier
            .graphicsLayer {
                translationX = dragX.value
                rotationZ = tilt + dragX.value / 45f
            }
            .pointerInput(swipeEnabled, seed) {
                if (!swipeEnabled) return@pointerInput
                detectDragGestures(
                    onDragEnd = {
                        val x = dragX.value
                        val threshold = size.width * 0.28f
                        scope.launch {
                            when {
                                x > threshold -> { dragX.animateTo(size.width * 1.4f, tween(220)); onSwipe(Grade.KAN) }
                                x < -threshold -> { dragX.animateTo(-size.width * 1.4f, tween(220)); onSwipe(Grade.KAN_INTE) }
                                else -> dragX.animateTo(0f, spring())
                            }
                        }
                    },
                    onDragCancel = { scope.launch { dragX.animateTo(0f, spring()) } },
                    onDrag = { change, amount ->
                        change.consume()
                        scope.launch { dragX.snapTo(dragX.value + amount.x) }
                    },
                )
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onTap() }
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationY = rotation
                    cameraDistance = 14f * density
                }
        ) {
            if (rotation <= 90f) {
                PaperCard(Modifier.fillMaxSize(), seed = seed, content = front)
            } else {
                PaperCard(Modifier.fillMaxSize().graphicsLayer { rotationY = 180f }, seed = seed + 7, content = back)
            }
        }
        // Färgad stämpel när man sveper
        val x = dragX.value
        if (abs(x) > 20f) {
            val kan = x > 0
            Text(
                if (kan) "KAN" else "KAN INTE",
                color = (if (kan) Palette.Kan else Palette.KanInte).copy(alpha = (abs(x) / 300f).coerceIn(0f, 0.9f)),
                fontFamily = Hand, fontSize = 34.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(if (kan) Alignment.TopStart else Alignment.TopEnd).padding(22.dp)
                    .rotate(if (kan) -14f else 14f),
            )
        }
    }
}

/** Kortbunten bakom det aktuella kortet. */
@Composable
fun CardStackBehind(remaining: Int, modifier: Modifier = Modifier) {
    Box(modifier) {
        val n = remaining.coerceIn(0, 3)
        for (i in n downTo 1) {
            PaperCard(
                Modifier.fillMaxSize()
                    .offset(x = (i * 3).dp, y = (i * 5).dp)
                    .rotate(if (i % 2 == 0) 2.2f else -1.6f),
                seed = 100 + i, elevation = 4.dp, paper = Color(0xFFF8F3E7), ruled = false,
            ) {}
        }
    }
}

/** En av de tre högarna: Kan inte / Osäker / Kan. Växer när kort läggs i den. */
@Composable
fun Pile(label: String, sub: String, color: Color, count: Int, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val fade = if (enabled) 1f else 0.45f
    Column(modifier.clickable(enabled = enabled, onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.width(92.dp).height(64.dp)) {
            val layers = count.coerceIn(0, 5)
            for (i in 0..layers) {
                PaperCard(
                    Modifier.align(Alignment.BottomCenter).width(84.dp).height(50.dp)
                        .offset(y = (-i * 3).dp, x = ((i % 3) - 1).dp)
                        .rotate(((i * 37) % 7 - 3).toFloat()),
                    seed = i + label.length * 13, elevation = 2.dp, ruled = false,
                    paper = if (i == layers) Palette.Paper else Color(0xFFF6F0E2),
                ) {
                    if (i == layers) {
                        Box(Modifier.fillMaxWidth().height(6.dp).align(Alignment.TopCenter)
                            .graphicsLayer { alpha = fade }.drawBehind { drawRect(color) })
                        Text(if (count > 0) "$count" else "", Modifier.align(Alignment.Center),
                            fontFamily = Hand, fontSize = 22.sp, color = Palette.Ink.copy(alpha = fade))
                    }
                }
            }
        }
        Text(label, fontWeight = FontWeight.SemiBold, color = color.copy(alpha = fade), fontSize = 15.sp,
            modifier = Modifier.padding(top = 6.dp))
        Text(sub, fontSize = 11.sp, color = Palette.Pencil.copy(alpha = fade))
    }
}

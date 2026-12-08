package se.dadcoo.glosor.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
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
import se.dadcoo.glosor.data.Direction
import se.dadcoo.glosor.data.Grade
import se.dadcoo.glosor.data.Word
import kotlin.math.abs
import kotlin.random.Random

private val CardShape = RoundedCornerShape(14.dp)

/** Gloskortets färg visar hur bra man kan kortet – som tre högar med kort. */
data class Tone(val paper: Color, val accent: Color, val label: String)

object Tones {
    val Ny = Tone(Palette.Paper, Palette.Margin, "Nytt")
    val Kan = Tone(Palette.KanPaper, Palette.Kan, "Kan")
    val Osaker = Tone(Palette.OsakerPaper, Palette.Osaker, "Osäker")
    val KanInte = Tone(Palette.KanIntePaper, Palette.KanInte, "Kan inte")
    val Kunskap = Tone(Palette.KanPaper, Palette.Kan, "⭐ Kan på riktigt")
}

/** Färgen för ett ord: senaste högen i den riktningen som tränas (eller den svagaste). */
fun toneFor(w: Word, dir: Direction? = null): Tone {
    if (w.isKnown()) return Tones.Kunskap
    val g = if (dir != null) w.review(dir).lastGrade
            else listOf(w.producera.lastGrade, w.forsta.lastGrade, w.hora.lastGrade).filter { it >= 0 }.minOrNull() ?: -1
    return when (g) {
        Grade.KAN_INTE.ordinal -> Tones.KanInte
        Grade.OSAKER.ordinal -> Tones.Osaker
        Grade.KAN.ordinal -> Tones.Kan
        else -> Tones.Ny
    }
}

/** Ett linjerat registerkort: rött huvudstreck, blå linjer, lätt papperskorn och mjuk skugga. */
@Composable
fun PaperCard(
    modifier: Modifier = Modifier,
    seed: Int = 0,
    elevation: Dp = 10.dp,
    paper: Color = Palette.Paper,
    ruled: Boolean = true,
    accent: Color = Palette.Margin,
    content: @Composable BoxScope.() -> Unit,
) {
    val specks = remember(seed) {
        val r = Random(seed)
        List(140) { Triple(r.nextFloat(), r.nextFloat(), r.nextFloat()) }
    }
    Box(
        modifier
            .shadow(elevation, CardShape, ambientColor = Color(0xFF1B4A6B), spotColor = Color(0xFF1B4A6B))
            .drawBehind {
                drawRect(Brush.linearGradient(listOf(paper, paper, Palette.PaperShade.copy(alpha = 0.6f)),
                    start = Offset.Zero, end = Offset(size.width, size.height)))
                specks.forEach { (x, y, a) ->
                    drawCircle(Color(0xFF8A7A5A).copy(alpha = 0.05f + a * 0.06f), radius = 0.6f + a * 1.1f,
                        center = Offset(x * size.width, y * size.height))
                }
                if (ruled) {
                    val top = size.height * 0.2f
                    drawLine(accent.copy(alpha = 0.85f), Offset(0f, top), Offset(size.width, top), strokeWidth = 2.6f)
                    val step = 30.dp.toPx()
                    var y = top + step
                    while (y < size.height - 6f) {
                        drawLine(Palette.Rule.copy(alpha = if (paper == Palette.Paper) 0.55f else 0.35f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1.4f)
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
    tone: Tone = Tones.Ny,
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
                PaperCard(Modifier.fillMaxSize(), seed = seed, paper = tone.paper, accent = tone.accent) {
                    front()
                    ToneBadge(tone)
                }
            } else {
                PaperCard(Modifier.fillMaxSize().graphicsLayer { rotationY = 180f }, seed = seed + 7, paper = tone.paper, accent = tone.accent) {
                    back()
                    ToneBadge(tone)
                }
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

/** Liten etikett uppe till höger på kortet: vilken hög kortet låg i senast. */
@Composable
fun BoxScope.ToneBadge(tone: Tone) {
    if (tone == Tones.Ny) return
    Text(tone.label, color = tone.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 14.dp))
}

/**
 * En av de tre högarna (Kan / Osäker / Kan inte), i samma färg som korten i högen.
 * Högen blir tjockare för varje kort som läggs i den.
 */
@Composable
fun Pile(tone: Tone, line1: String, line2: String, count: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.height(118.dp).clickable(onClick = onClick)) {
        val layers = count.coerceIn(0, 4)
        for (i in layers downTo 1) {
            PaperCard(
                Modifier.fillMaxSize().padding(top = 8.dp).offset(x = (i * 2).dp, y = (i * 2).dp).rotate(if (i % 2 == 0) 1.8f else -1.4f),
                seed = i + tone.label.length * 13, elevation = 2.dp, ruled = false, paper = tone.paper, accent = tone.accent,
            ) {}
        }
        PaperCard(Modifier.fillMaxSize().padding(top = 8.dp), seed = tone.label.length, elevation = 4.dp, ruled = false,
            paper = tone.paper, accent = tone.accent) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(tone.label, color = tone.accent, fontFamily = Hand, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text(line1, color = Palette.Ink, fontSize = 13.sp)
                Text(line2, color = Palette.Pencil, fontSize = 12.sp)
            }
            if (count > 0) Box(
                Modifier.align(Alignment.BottomEnd).padding(8.dp).size(26.dp).clip(CircleShape).background(tone.accent),
                contentAlignment = Alignment.Center,
            ) { Text("$count", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

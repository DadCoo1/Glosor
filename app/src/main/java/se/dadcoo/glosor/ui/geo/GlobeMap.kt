package se.dadcoo.glosor.ui.geo

import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import se.dadcoo.glosor.data.GeoArea2
import se.dadcoo.glosor.data.GeoCountry
import se.dadcoo.glosor.data.GeoData
import se.dadcoo.glosor.data.GeoRing
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** En uppsättning områden att rita och peka på (länder, landskap, delstater, hav …). */
class MapUnits(val units: List<GeoCountry>, val shapes: List<List<GeoRing>>, val colorIndex: IntArray, val water: Boolean = false)

/** Kartlager som kan slås på och av. */
data class MapLayers(
    val names: Boolean = true, val capitals: Boolean = true, val cities: Boolean = false, val flags: Boolean = false,
    val rivers: Boolean = false, val lakes: Boolean = false, val mountains: Boolean = false,
)

/** Hur kartan ska färgas och märkas. */
data class MapStyle(
    val layers: MapLayers = MapLayers(),
    /** Länder i fokus (vald världsdel/region). Övriga tonas ner. */
    val focus: (String) -> Boolean = { true },
    /** Extra färg för enskilda länder (vald, rätt, fel …) */
    val highlight: Map<String, Int> = emptyMap(),
    /** Blindkarta: inga namn alls */
    val blind: Boolean = false,
    /** Markera en stad (t.ex. huvudstaden man frågar om) */
    val marker: Pair<Double, Double>? = null,
    /** Flaggor som ska ritas på sina länder (t.ex. rätt placerade i dra-flaggor-övningen) */
    val flagsOn: Set<String> = emptySet(),
    /** Hela världen i fokus (då visas huvudstäder först när man zoomar in) */
    val focusAll: Boolean = false,
)

/**
 * Kartans läge: mittpunkt, skala och hur "platt" den är.
 * flat = 0 är en jordglob (ortografisk projektion), flat = 1 är en platt karta runt mittpunkten.
 */
@Stable
class GlobeState {
    var lon by mutableStateOf(15.0)
    var lat by mutableStateOf(30.0)
    /** Skala relativt glob som fyller vyn */
    var zoom by mutableStateOf(1f)
    var flat by mutableStateOf(0f)
    var width = 1f
    var height = 1f
    /** Vilket land ligger under en punkt i kartans koordinater (sätts av kartan) */
    var hit: ((Offset) -> String?)? = null
    private var job: Job? = null

    fun stop() { job?.cancel() }

    private fun zoomFor(area: GeoArea2): Float {
        if (area.spanDeg >= 300) return 1f
        val base = min(width, height) * 0.43f
        val spanRad = Math.toRadians(area.spanDeg).toFloat()
        val needed = width * 0.92f / (spanRad * cos(Math.toRadians(area.lat)).toFloat().coerceAtLeast(0.35f))
            .let { if (area.latSpan > 0) min(it, height * 0.86f / Math.toRadians(area.latSpan).toFloat()) else it }
        return (needed / base).coerceIn(1f, 40f)
    }

    /** Animerar till ett område: glob -> vrid -> zooma in och platta ut. */
    suspend fun animateTo(area: GeoArea2) = coroutineScope {
        stop()
        job = launch {
            val targetZoom = zoomFor(area)
            val targetFlat = if (area.spanDeg >= 300) 0f else 1f
            val startLon = lon; val startLat = lat
            var dLon = area.lon - startLon
            while (dLon > 180) dLon -= 360
            while (dLon < -180) dLon += 360
            // Från en platt världsdel till en annan: lyft upp till glob först
            if (flat > 0.5f && targetFlat > 0.5f && (abs(dLon) > 25 || abs(area.lat - startLat) > 20)) {
                val z0 = zoom; val f0 = flat
                Animatable(0f).animateTo(1f, tween(650, easing = FastOutSlowInEasing)) {
                    zoom = z0 + (1.15f - z0) * value; flat = f0 * (1 - value)
                }
            }
            val z1 = zoom; val f1 = flat; val lon1 = lon; val lat1 = lat
            var d = area.lon - lon1
            while (d > 180) d -= 360
            while (d < -180) d += 360
            Animatable(0f).animateTo(1f, tween(1300, easing = FastOutSlowInEasing)) {
                val v = value
                lon = lon1 + d * v
                lat = lat1 + (area.lat - lat1) * v
                // Zooma och platta ut under andra halvan, så man ser globen vrida sig först
                val late = ((v - 0.35f) / 0.65f).coerceIn(0f, 1f)
                zoom = z1 + (targetZoom - z1) * late
                flat = f1 + (targetFlat - f1) * late
            }
        }
        job?.join()
    }

    fun panBy(dx: Float, dy: Float) {
        stop()
        val r = radius()
        val c = cos(Math.toRadians(lat)).toFloat().coerceAtLeast(0.2f)
        lon -= Math.toDegrees((dx / r / c).toDouble())
        lat = (lat + Math.toDegrees((dy / r).toDouble())).coerceIn(-80.0, 80.0)
        while (lon > 180) lon -= 360
        while (lon < -180) lon += 360
    }

    fun zoomBy(f: Float) {
        stop()
        zoom = (zoom * f).coerceIn(0.8f, 60f)
        // Zoomar man ut blir kartan en glob igen, zoomar man in en platt karta
        val g = ((zoom - 1.2f) / 1.3f).coerceIn(0f, 1f)
        flat = if (f < 1f) min(flat, g) else max(flat, g)
    }

    fun radius() = min(width, height) * 0.43f * zoom
}

private class Paints(density: Float) {
    val land = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val border = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFFFFFFFF.toInt(); strokeWidth = 1.2f * density; strokeJoin = Paint.Join.ROUND }
    val coast = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0x66355C7D; strokeWidth = 0.7f * density }
    val ocean = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0x551E6FA8; strokeWidth = 2f * density }
    val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0x33FFFFFF; strokeWidth = 0.8f * density }
    val river = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFF2F86C8.toInt(); strokeWidth = 1.4f * density; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    val lake = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0xFF8CC6EE.toInt() }
    val range = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0x558D6E63 }
    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0B2E4A.toInt(); textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
    val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCFFFFFF.toInt(); textAlign = Paint.Align.CENTER; style = Paint.Style.STROKE; strokeWidth = 3f * density; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
    val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF243447.toInt(); textAlign = Paint.Align.LEFT }
    val smallHalo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCFFFFFF.toInt(); textAlign = Paint.Align.LEFT; style = Paint.Style.STROKE; strokeWidth = 3f * density }
    val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val dotRing = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFFFFFFFF.toInt(); strokeWidth = 1.5f * density }
    val emoji = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    val space = Paint(Paint.ANTI_ALIAS_FLAG)
    val star = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    val shade = Paint(Paint.ANTI_ALIAS_FLAG)
}

// Pastellfärger för länderna (grannländer får olika färg) och nedtonad färg utanför fokus
private val LAND = intArrayOf(0xFFF6E7B4.toInt(), 0xFFCDE8C4.toInt(), 0xFFF7CFAE.toInt(), 0xFFD9CDEB.toInt(), 0xFFF9D7E1.toInt())
private const val OCEAN = 0xFF9FD0F1.toInt()
private const val LAND_DIM2 = 0xFFEDEFE8.toInt()
private const val WATER_DIM = 0xFFB5DCF3.toInt()
private val WATER = intArrayOf(0xFF5DA9DD.toInt(), 0xFF7BBCE6.toInt(), 0xFF4E9AD3.toInt(), 0xFF8CC8EE.toInt(), 0xFF6AB2E2.toInt())
private const val LAND_DIM = 0xFFE4E9E4.toInt()

/**
 * Jordglob/karta ritad med egen projektion. Klarar ca 40 000 gränspunkter per bildruta.
 * [onTap] får landets ISO-kod (eller null för hav).
 */
@Composable
fun GlobeMap(
    state: GlobeState,
    data: GeoData,
    style: MapStyle,
    modifier: Modifier = Modifier,
    overlay: MapUnits? = null,
    onTap: (String?) -> Unit = {},
) {
    val density = LocalDensity.current.density
    val paints = remember { Paints(density) }
    // Stjärnor: x, y (0..1), storlek (dp), ljusstyrka – svaga, så att globen är i fokus
    val stars = remember {
        val rnd = java.util.Random(7)
        FloatArray(180 * 4) { i ->
            when (i % 4) {
                0, 1 -> rnd.nextFloat()
                2 -> 0.5f + rnd.nextFloat() * rnd.nextFloat() * 1.3f
                else -> 0.15f + rnd.nextFloat() * rnd.nextFloat() * 0.55f
            }
        }
    }
    val path = remember { Path() }
    val tap by androidx.compose.runtime.rememberUpdatedState(onTap)
    // Skärmrutor per land från senaste ritningen, för träff-test
    val base = remember(data) { MapUnits(data.countries, data.shapes, data.colorIndex) }
    val boxes = remember { Array(data.countries.size) { FloatArray(4) } }
    val visible = remember { BooleanArray(data.countries.size) }
    val oBoxes = remember(overlay) { Array(overlay?.units?.size ?: 0) { FloatArray(4) } }
    val oVisible = remember(overlay) { BooleanArray(overlay?.units?.size ?: 0) }
    // Det man pekar på: delområdena om sådana visas, annars länderna
    val top = overlay ?: base
    val topBoxes = if (overlay != null) oBoxes else boxes
    val topVisible = if (overlay != null) oVisible else visible
    state.hit = { pos ->
        (if (overlay != null) hitTest(overlay, oBoxes, oVisible, pos, 14f * density) else null)
            ?: hitTest(base, boxes, visible, pos, 14f * density)
    }

    Canvas(
        modifier
            .clipToBounds()
            .pointerInput(data) {
                detectTransformGestures { _, pan, zoomChange, _ ->
                    state.panBy(pan.x, pan.y)
                    if (zoomChange != 1f) state.zoomBy(zoomChange)
                }
            }
            .pointerInput(data) {
                detectTapGestures { pos -> tap(state.hit?.invoke(pos)) }
            }
    ) {
        state.width = size.width; state.height = size.height
        val lon0 = Math.toRadians(state.lon).toFloat()
        val lat0 = Math.toRadians(state.lat).toFloat()
        val sinLat0 = sin(lat0); val cosLat0 = cos(lat0)
        val t = state.flat
        val r = state.radius()
        val cx = size.width / 2; val cy = size.height / 2

        // Glob -> karta: projektionen r = sin(k·d)/k (d = vinkelavstånd från mitten).
        // k = 1 är en ortografisk glob, k -> 0 en platt (azimutal) karta. Globen "vecklas ut" utan veck eller hopp.
        val k = (1f - t).coerceIn(0f, 1f)
        val dMax = if (k <= 0.5f) PI.toFloat() else (PI / (2 * k)).toFloat()
        val rH = when {
            k < 1e-4f -> PI.toFloat()
            k <= 0.5f -> sin(k * PI.toFloat()) / k
            else -> 1f / k
        }
        /** Skalfaktor från ortografiska koordinater (xo, yo) till den utvecklade kartan. NaN = baksidan. */
        fun warp(sind: Float, cosc: Float): Float {
            val d = atan2(sind, cosc)
            val rr = if (d > dMax) return Float.NaN else if (k < 1e-4f) d else sin(k * d) / k
            return if (sind < 1e-6f) 1f else rr / sind
        }

        fun projectRing(ring: GeoRing): Boolean {
            // Returnerar true om något av ringen syns
            var any = false
            for (i in 0 until ring.size) {
                val dl = ring.lon[i] - lon0
                val cdl = cos(dl); val sdl = sin(dl)
                val cl = ring.cosLat[i]; val sl = ring.sinLat[i]
                val xo = cl * sdl
                val yo = cosLat0 * sl - sinLat0 * cl * cdl
                val cosc = sinLat0 * sl + cosLat0 * cl * cdl
                val sind = hypot(xo, yo)
                var f = warp(sind, cosc)
                if (f.isNaN()) {
                    // Baksidan av globen: lägg punkten på horisonten
                    f = if (sind < 1e-6f) 0f else rH / sind
                } else any = true
                ring.sx[i] = cx + xo * f * r
                ring.sy[i] = cy - yo * f * r
            }
            return any
        }

        fun ringPath(p: Path, ring: GeoRing, close: Boolean) {
            p.moveTo(ring.sx[0], ring.sy[0])
            for (i in 1 until ring.size) p.lineTo(ring.sx[i], ring.sy[i])
            if (close) p.close()
        }

        fun project(lonDeg: Double, latDeg: Double): Offset? {
            val dl = Math.toRadians(lonDeg).toFloat() - lon0
            val la = Math.toRadians(latDeg).toFloat()
            val sl = sin(la); val cl = cos(la)
            val cdl = cos(dl); val sdl = sin(dl)
            val cosc = sinLat0 * sl + cosLat0 * cl * cdl
            val xo = cl * sdl
            val yo = cosLat0 * sl - sinLat0 * cl * cdl
            val f = warp(hypot(xo, yo), cosc)
            if (f.isNaN()) return null
            return Offset(cx + xo * f * r, cy - yo * f * r)
        }

        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            val globeR = r * rH
            val space = (1f - t * 1.4f).coerceIn(0f, 1f)
            // Rymden bakom globen: svagt mörk med stjärnor (tonar bort när kartan plattas ut)
            if (space > 0f) {
                paints.space.shader = android.graphics.LinearGradient(0f, 0f, 0f, size.height,
                    0xFF1D2B47.toInt(), 0xFF111A2C.toInt(), Shader.TileMode.CLAMP)
                paints.space.alpha = (space * 255).toInt()
                nc.drawRect(0f, 0f, size.width, size.height, paints.space)
                for (i in stars.indices step 4) {
                    val sx = stars[i] * size.width; val sy = stars[i + 1] * size.height
                    if (hypot(sx - cx, sy - cy) < globeR) continue
                    paints.star.alpha = (stars[i + 3] * space * 255).toInt()
                    nc.drawCircle(sx, sy, stars[i + 2] * density, paints.star)
                }
                // Atmosfär: ett tunt ljust sken runt globen
                paints.glow.shader = RadialGradient(cx, cy, globeR * 1.10f,
                    intArrayOf(0x00A8DCFF, 0x00A8DCFF, 0x99A8DCFF.toInt(), 0x33A8DCFF, 0x00A8DCFF),
                    floatArrayOf(0f, 0.86f, 0.905f, 0.95f, 1f), Shader.TileMode.CLAMP)
                paints.glow.alpha = (space * 255).toInt()
                nc.drawCircle(cx, cy, globeR * 1.10f, paints.glow)
            } else nc.drawColor(OCEAN)
            // Hav: ljusare där solen lyser, mörkare mot kanten
            paints.ocean.shader = RadialGradient(cx - globeR * 0.3f, cy - globeR * 0.35f, max(globeR * 1.4f, 1f),
                intArrayOf(0xFFD6EFFC.toInt(), 0xFF9FD0F1.toInt(), 0xFF6FAAD8.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            nc.drawCircle(cx, cy, globeR, paints.ocean)

            // Gradnät på globen
            if (t < 0.6f) {
                paints.grid.alpha = ((1 - t / 0.6f) * 70).toInt()
                for (lonG in -180 until 180 step 30) {
                    path.rewind(); var started = false
                    for (latG in -90..90 step 5) {
                        val p = project(lonG.toDouble(), latG.toDouble())
                        if (p == null) { started = false; continue }
                        if (!started) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y); started = true
                    }
                    nc.drawPath(path, paints.grid)
                }
                for (latG in -60..60 step 30) {
                    path.rewind(); var started = false
                    for (lonG in -180..180 step 5) {
                        val p = project(lonG.toDouble(), latG.toDouble())
                        if (p == null) { started = false; continue }
                        if (!started) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y); started = true
                    }
                    nc.drawPath(path, paints.grid)
                }
            }

            // Länder (och ovanpå dem eventuella delområden)
            val w = size.width; val h = size.height
            fun drawUnits(u: MapUnits, bx: Array<FloatArray>, vis: BooleanArray, fill: (Int, String) -> Int) {
                for ((ci, rings) in u.shapes.withIndex()) {
                    val id = u.units[ci].iso
                    val box = bx[ci]
                    box[0] = Float.MAX_VALUE; box[1] = Float.MAX_VALUE; box[2] = -Float.MAX_VALUE; box[3] = -Float.MAX_VALUE
                    path.rewind()
                    var any = false
                    for (ring in rings) {
                        if (!projectRing(ring)) continue
                        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
                        for (i in 0 until ring.size) {
                            val x = ring.sx[i]; val y = ring.sy[i]
                            if (x < minX) minX = x; if (x > maxX) maxX = x; if (y < minY) minY = y; if (y > maxY) maxY = y
                        }
                        if (maxX < 0 || minX > w || maxY < 0 || minY > h) continue
                        box[0] = min(box[0], minX); box[1] = min(box[1], minY); box[2] = max(box[2], maxX); box[3] = max(box[3], maxY)
                        ringPath(path, ring, true); any = true
                    }
                    vis[ci] = any
                    if (!any) continue
                    paints.land.color = fill(ci, id)
                    nc.drawPath(path, paints.land)
                    nc.drawPath(path, paints.border)
                    nc.drawPath(path, paints.coast)
                }
            }
            drawUnits(base, boxes, visible) { ci, iso ->
                style.highlight[iso] ?: if (overlay == null && style.focus(iso)) LAND[data.colorIndex[ci].coerceIn(0, 4)]
                    else if (overlay != null && !overlay.water) LAND_DIM2 else LAND_DIM
            }
            if (overlay != null) drawUnits(overlay, oBoxes, oVisible) { ci, id ->
                style.highlight[id] ?: if (!style.focus(id)) (if (overlay.water) WATER_DIM else LAND_DIM)
                    else (if (overlay.water) WATER else LAND)[overlay.colorIndex[ci].coerceIn(0, 4)]
            }

            // Skuggning: globen blir rund – mörkare mot kanten och ett svagt ljus uppe till vänster
            if (space > 0f) {
                paints.shade.shader = RadialGradient(cx - globeR * 0.28f, cy - globeR * 0.32f, globeR * 1.38f,
                    intArrayOf(0x22FFFFFF, 0x00FFFFFF, 0x00000000, 0x2A0A2540, 0x660A1E36),
                    floatArrayOf(0f, 0.3f, 0.58f, 0.82f, 1f), Shader.TileMode.CLAMP)
                paints.shade.alpha = (space * 255).toInt()
                nc.drawCircle(cx, cy, globeR, paints.shade)
            }

            val layers = style.layers
            // Sjöar och bergskedjor
            if (layers.mountains) for ((area, rings) in data.rangeRings) {
                path.rewind()
                for (ring in rings) if (projectRing(ring)) ringPath(path, ring, true)
                nc.drawPath(path, paints.range)
            }
            if (layers.lakes) for ((_, rings) in data.lakeRings) {
                path.rewind()
                for (ring in rings) if (projectRing(ring)) ringPath(path, ring, true)
                nc.drawPath(path, paints.lake)
            }
            if (layers.rivers) for ((_, rings) in data.riverRings) {
                path.rewind()
                for (ring in rings) if (projectRing(ring)) ringPath(path, ring, false)
                nc.drawPath(path, paints.river)
            }

            // Mikrostater syns som ringar så att de går att hitta och trycka på
            if (!style.focusAll || state.zoom > 1.6f) for ((ci, c) in top.units.withIndex()) {
                if (!topVisible[ci]) continue
                val b = topBoxes[ci]
                if (b[2] - b[0] < 7 * density && b[3] - b[1] < 7 * density && style.focus(c.iso)) {
                    val p = project(c.lx, c.ly) ?: continue
                    paints.dot.color = style.highlight[c.iso] ?: 0xFFF6E7B4.toInt()
                    nc.drawCircle(p.x, p.y, 5 * density, paints.dot)
                    nc.drawCircle(p.x, p.y, 5 * density, paints.coast.apply { alpha = 200 })
                    paints.coast.alpha = 0x66
                }
            }

            fun label(text: String, p: Offset, size: Float, paint: Paint = paints.text, halo: Paint = paints.halo) {
                paint.textSize = size; halo.textSize = size
                nc.drawText(text, p.x, p.y, halo); nc.drawText(text, p.x, p.y, paint)
            }

            if (!style.blind) {
                if (layers.mountains && state.zoom > 1.8f) {
                    paints.small.color = 0xFF6D4C41.toInt()
                    for ((area, _) in data.rangeRings) project(area.lx, area.ly)?.let { label(area.name, it, 10f * density, paints.small, paints.smallHalo) }
                    for (pk in data.features.peaks) project(pk.lon, pk.lat)?.let {
                        label("▲ ${pk.name} ${pk.elev} m", it, 9.5f * density, paints.small, paints.smallHalo)
                    }
                    paints.small.color = 0xFF243447.toInt()
                }
                if (layers.lakes && state.zoom > 2.5f) {
                    paints.small.color = 0xFF1E6FA8.toInt()
                    for ((area, _) in data.lakeRings) if (area.name.isNotBlank()) project(area.lx, area.ly)?.let { label(area.name, it, 9.5f * density, paints.small, paints.smallHalo) }
                    paints.small.color = 0xFF243447.toInt()
                }
                if (layers.rivers && state.zoom > 2.5f) {
                    paints.small.color = 0xFF1E6FA8.toInt()
                    for ((name, rings) in data.riverRings) {
                        val ring = rings.maxByOrNull { it.size } ?: continue
                        val mid = ring.size / 2
                        if (ring.size == 0) continue
                        val p = Offset(ring.sx[mid], ring.sy[mid])
                        if (p.x in 0f..w && p.y in 0f..h) label(name, p, 9.5f * density, paints.small, paints.smallHalo)
                    }
                    paints.small.color = 0xFF243447.toInt()
                }
            }

            // Städer och huvudstäder
            for ((ci, c) in top.units.withIndex()) {
                if (!topVisible[ci] || !style.focus(c.iso)) continue
                if (layers.cities) for (city in c.cities) {
                    if (city.sv == c.capital?.sv) continue
                    val p = project(city.lon, city.lat) ?: continue
                    paints.dot.color = 0xFF587085.toInt()
                    nc.drawCircle(p.x, p.y, 2.8f * density, paints.dot)
                    if (!style.blind && state.zoom > 2f) label(city.sv, Offset(p.x + 5 * density, p.y + 3 * density), 9.5f * density, paints.small, paints.smallHalo)
                }
                if (layers.capitals && (state.zoom > 1.4f || style.focus(c.iso) && !style.focusAll)) c.capital?.let { cap ->
                    val p = project(cap.lon, cap.lat) ?: return@let
                    paints.dot.color = 0xFFC2185B.toInt()
                    nc.drawCircle(p.x, p.y, 3.6f * density, paints.dot)
                    nc.drawCircle(p.x, p.y, 3.6f * density, paints.dotRing)
                    if (!style.blind && state.zoom > 1.8f) label(cap.sv, Offset(p.x + 6 * density, p.y + 4 * density), 10.5f * density, paints.small, paints.smallHalo)
                }
            }

            // Namn och flaggor
            for ((ci, c) in top.units.withIndex()) {
                if (!topVisible[ci] || !style.focus(c.iso)) continue
                val p = project(c.lx, c.ly) ?: continue
                val b = topBoxes[ci]
                val bw = b[2] - b[0]
                if (layers.flags && overlay == null && (bw > 22 * density || state.zoom > 3f)) {
                    paints.emoji.textSize = (if (bw > 60 * density) 22f else 15f) * density
                    nc.drawText(c.flag, p.x, p.y - (if (layers.names && !style.blind) 10 * density else -6 * density), paints.emoji)
                }
                if (layers.names && !style.blind && (bw > 34 * density || state.zoom > 4f)) {
                    val sz = (if (bw > 160 * density) 14f else if (bw > 70 * density) 12f else 10f) * density
                    if (overlay?.water == true) {
                        paints.text.color = 0xFF0B4F7D.toInt()
                        label(c.sv, Offset(p.x, p.y + sz * 0.35f), sz * 0.92f)
                        paints.text.color = 0xFF0B2E4A.toInt()
                    } else label(c.sv, Offset(p.x, p.y + sz * 0.35f), sz)
                }
            }

            // Placerade flaggor
            for (iso in style.flagsOn) {
                val c = data.unit(iso) ?: continue
                val p = project(c.lx, c.ly) ?: continue
                paints.emoji.textSize = 26f * density
                nc.drawText(c.flag, p.x, p.y + 9 * density, paints.emoji)
            }

            // Markör (t.ex. huvudstaden man frågar om)
            style.marker?.let { (la, lo) ->
                project(lo, la)?.let {
                    paints.dot.color = 0xFFC2185B.toInt()
                    nc.drawCircle(it.x, it.y, 7 * density, paints.dot)
                    nc.drawCircle(it.x, it.y, 7 * density, paints.dotRing)
                }
            }

            if (space > 0f) { paints.rim.alpha = (space * 0x55).toInt(); nc.drawCircle(cx, cy, globeR, paints.rim) }
        }
    }
}

/** Vilket område trycktes det på? Små områden (mikrostater) prövas först, sedan polygoner i skärmkoordinater. */
private fun hitTest(u: MapUnits, boxes: Array<FloatArray>, visible: BooleanArray, pos: Offset, slop: Float): String? {
    // Närmaste lilla område (mikrostat, ö) – de är för små för att träffa exakt
    var best: String? = null; var bestD = Float.MAX_VALUE
    for ((ci, b) in boxes.withIndex()) {
        if (!visible[ci]) continue
        val bw = b[2] - b[0]; val bh = b[3] - b[1]
        if (bw > slop * 1.5f || bh > slop * 1.5f) continue
        val mx = (b[0] + b[2]) / 2; val my = (b[1] + b[3]) / 2
        val d = hypot(mx - pos.x, my - pos.y)
        if (d < bestD) { bestD = d; best = u.units[ci].iso }
    }
    // Precis på pricken: det lilla området vinner
    if (best != null && bestD < slop * 0.7f) return best
    // Annars det område fingret faktiskt är i
    for ((ci, rings) in u.shapes.withIndex()) {
        if (!visible[ci]) continue
        val b = boxes[ci]
        if (pos.x < b[0] || pos.x > b[2] || pos.y < b[1] || pos.y > b[3]) continue
        for (ring in rings) if (inside(ring, pos.x, pos.y)) return u.units[ci].iso
    }
    // I havet nära ett litet område: det lilla området
    return if (best != null && bestD < slop * 1.6f) best else null
}

private fun inside(r: GeoRing, x: Float, y: Float): Boolean {
    var c = false
    var j = r.size - 1
    for (i in 0 until r.size) {
        val xi = r.sx[i]; val yi = r.sy[i]; val xj = r.sx[j]; val yj = r.sy[j]
        if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) c = !c
        j = i
    }
    return c
}

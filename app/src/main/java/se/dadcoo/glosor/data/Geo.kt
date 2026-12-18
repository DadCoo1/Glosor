package se.dadcoo.glosor.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * Geografidata (Natural Earth, public domain + CLDR): länder, huvudstäder, städer, gränser,
 * älvar, sjöar och berg. Allt ligger i assets/geo – inget nätverk.
 */
@Serializable data class GeoCity(
    val sv: String, val local: String = "", val alts: List<String> = emptyList(),
    val lat: Double, val lon: Double, val pop: Long = 0,
)

@Serializable data class GeoCountry(
    val iso: String, val sv: String, val en: String = "", val local: String = "", val lang: String = "en",
    val langs: List<String> = emptyList(), val cur: String = "", val cont: String = "", val region: String = "",
    val sovereign: Boolean = true, val owner: String = "", val pop: Long = 0, val popYear: Int = 0, val area: Long = 0,
    val lx: Double = 0.0, val ly: Double = 0.0, val capital: GeoCity? = null, val capitalNote: String = "",
    val cities: List<GeoCity> = emptyList(), val neighbors: List<String> = emptyList(),
) {
    /** Flaggan som emoji (regionala indikatorbokstäver). */
    val flag: String get() =
        if (iso.length == 2 && iso.all { it in 'A'..'Z' }) iso.map { Character.toChars(0x1F1E6 + (it - 'A')).concatToString() }.joinToString("") else "🏳️"

    fun localeTag() = "$lang-$iso"
}

@Serializable data class GeoRiver(val name: String = "", val lines: List<List<List<Double>>>)
@Serializable data class GeoArea(val name: String = "", val rings: List<List<List<Double>>>, val lx: Double, val ly: Double)
@Serializable data class GeoPeak(val name: String = "", val elev: Int, val lon: Double, val lat: Double)
@Serializable data class GeoFeatures(
    val rivers: List<GeoRiver> = emptyList(), val lakes: List<GeoArea> = emptyList(),
    val ranges: List<GeoArea> = emptyList(), val peaks: List<GeoPeak> = emptyList(),
)

/**
 * En polygonring förberedd för snabb projektion: longitud (radianer), sin/cos av latitud.
 */
class GeoRing(val lon: FloatArray, val lat: FloatArray, val sinLat: FloatArray, val cosLat: FloatArray) {
    /** Projicerade skärmkoordinater (återanvänds varje bildruta) */
    val sx = FloatArray(lon.size)
    val sy = FloatArray(lon.size)
    val size get() = lon.size
    companion object {
        fun of(lonDeg: DoubleArray, latDeg: DoubleArray): GeoRing {
            val n = lonDeg.size
            val l = FloatArray(n); val la2 = FloatArray(n); val s = FloatArray(n); val c = FloatArray(n)
            for (i in 0 until n) {
                val la = Math.toRadians(latDeg[i])
                l[i] = Math.toRadians(lonDeg[i]).toFloat(); la2[i] = la.toFloat(); s[i] = sin(la).toFloat(); c[i] = cos(la).toFloat()
            }
            return GeoRing(l, la2, s, c)
        }
        fun of(coords: List<List<Double>>) = of(DoubleArray(coords.size) { coords[it][0] }, DoubleArray(coords.size) { coords[it][1] })
    }
}

/** Ett val på kartan: hela världen, en världsdel eller en region. */
data class GeoArea2(val key: String, val title: String, val lon: Double, val lat: Double, val spanDeg: Double, val members: (GeoCountry) -> Boolean)

class GeoData(
    val countries: List<GeoCountry>,
    val shapes: List<List<GeoRing>>,
    val features: GeoFeatures,
    val riverRings: List<Pair<String, List<GeoRing>>>,
    val lakeRings: List<Pair<GeoArea, List<GeoRing>>>,
    val rangeRings: List<Pair<GeoArea, List<GeoRing>>>,
    /** Färggrupp 0..4 så att grannländer får olika färg */
    val colorIndex: IntArray,
) {
    val byIso = countries.withIndex().associate { it.value.iso to it.index }
    fun country(iso: String) = byIso[iso]?.let { countries[it] }

    /** Världsdelar och regioner (Europa som i svenska skolböcker). */
    val areas: List<Pair<GeoArea2, List<GeoArea2>>> by lazy { buildAreas() }

    private fun buildAreas(): List<Pair<GeoArea2, List<GeoArea2>>> {
        fun regionArea(cont: String, region: String): GeoArea2 {
            val cs = countries.filter { it.cont == cont && it.region == region && it.sovereign }
            val lons = cs.map { it.lx }; val lats = cs.map { it.ly }
            val span = maxOf(14.0, (lons.maxOrNull() ?: 0.0) - (lons.minOrNull() ?: 0.0) + 10, ((lats.maxOrNull() ?: 0.0) - (lats.minOrNull() ?: 0.0) + 8) * 1.4)
            return GeoArea2("$cont/$region", region, ((lons.minOrNull() ?: 0.0) + (lons.maxOrNull() ?: 0.0)) / 2,
                ((lats.minOrNull() ?: 0.0) + (lats.maxOrNull() ?: 0.0)) / 2, span) { it.cont == cont && it.region == region }
        }
        val conts = listOf(
            GeoArea2("Europa", "Europa", 15.0, 53.0, 58.0) { it.cont == "Europa" },
            GeoArea2("Asien", "Asien", 90.0, 32.0, 110.0) { it.cont == "Asien" },
            GeoArea2("Afrika", "Afrika", 18.0, 2.0, 78.0) { it.cont == "Afrika" },
            GeoArea2("Nordamerika", "Nordamerika", -92.0, 38.0, 105.0) { it.cont == "Nordamerika" },
            GeoArea2("Sydamerika", "Sydamerika", -60.0, -22.0, 62.0) { it.cont == "Sydamerika" },
            GeoArea2("Oceanien", "Oceanien", 155.0, -18.0, 85.0) { it.cont == "Oceanien" },
        )
        val europeOrder = listOf("Norden", "Baltikum", "Brittiska öarna", "Västeuropa", "Centraleuropa", "Sydeuropa", "Balkan", "Östeuropa")
        return conts.map { c ->
            val regions = countries.filter { it.cont == c.key && it.sovereign }.map { it.region }.distinct()
                .sortedBy { r -> europeOrder.indexOf(r).let { if (it < 0) 99 else it } }
                .filter { it.isNotBlank() }
            c to regions.map { regionArea(c.key, it) }
        }
    }
}

object Geo {
    @Volatile private var data: GeoData? = null
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    val WORLD = GeoArea2("Världen", "Hela världen", 15.0, 25.0, 360.0) { true }

    fun load(ctx: Context): GeoData = data ?: synchronized(this) {
        data ?: run {
            val countries = json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(GeoCountry.serializer()),
                ctx.assets.open("geo/countries.json").bufferedReader().use { it.readText() })
            val buf = ByteBuffer.wrap(ctx.assets.open("geo/shapes.bin").use { it.readBytes() }).order(ByteOrder.LITTLE_ENDIAN)
            val n = buf.int
            val shapes = List(n) {
                val rings = buf.int
                List(rings) {
                    val pts = buf.int
                    val lon = DoubleArray(pts); val lat = DoubleArray(pts)
                    for (i in 0 until pts) { lon[i] = buf.short / 100.0; lat[i] = buf.short / 100.0 }
                    GeoRing.of(lon, lat)
                }
            }
            val features = json.decodeFromString(GeoFeatures.serializer(), ctx.assets.open("geo/features.json").bufferedReader().use { it.readText() })
            val colors = colorize(countries)
            GeoData(
                countries, shapes, features,
                features.rivers.map { r -> r.name to r.lines.map { GeoRing.of(it) } },
                features.lakes.map { it to it.rings.map { r -> GeoRing.of(r) } },
                features.ranges.map { it to it.rings.map { r -> GeoRing.of(r) } },
                colors,
            ).also { data = it }
        }
    }

    /** Girig färgläggning: grannländer får olika färg. */
    private fun colorize(cs: List<GeoCountry>): IntArray {
        val idx = cs.withIndex().associate { it.value.iso to it.index }
        val col = IntArray(cs.size) { -1 }
        val order = cs.indices.sortedByDescending { cs[it].neighbors.size }
        for (i in order) {
            val used = cs[i].neighbors.mapNotNull { idx[it] }.map { col[it] }.toSet()
            col[i] = (0..4).firstOrNull { it !in used } ?: (i % 5)
        }
        return col
    }

    fun languageName(code: String): String =
        Locale(code).getDisplayLanguage(Locale("sv", "SE")).takeIf { it.isNotBlank() && it != code } ?: code

    fun currencyName(code: String): String = try {
        java.util.Currency.getInstance(code).getDisplayName(Locale("sv", "SE"))
    } catch (e: Exception) { code }

    fun formatNumber(n: Long): String = java.text.NumberFormat.getIntegerInstance(Locale("sv", "SE")).format(n)
}

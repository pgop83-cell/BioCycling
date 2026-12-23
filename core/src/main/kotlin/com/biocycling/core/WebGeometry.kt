package com.biocycling.core

import kotlinx.serialization.Serializable

/** Lo que la app saca de una página web abierta: título, tablas y texto. */
@Serializable
data class PageContent(
    val url: String = "",
    val title: String = "",
    val tables: List<List<List<String>>> = emptyList(),
    val lines: List<String> = emptyList(),
)

@Serializable
data class PageLink(val url: String, val text: String)

data class WebGeometry(val sizes: List<BikeSize>, val url: String, val title: String) {
    val site: String get() = Regex("https?://(?:www\\.)?([^/]+)").find(url)?.groupValues?.get(1) ?: url
}

/** Lee la tabla de geometría de la página de un fabricante, venga por filas o por columnas. */
object WebGeometryReader {
    private enum class Field { SIZE, HEIGHT, INSEAM, SEAT_TUBE, STACK, REACH, TOP_TUBE, SEAT_ANGLE, HEAD_ANGLE, CRANK, STEM, BAR }

    private val sizeName = Regex("^(?:[2-5]?x{0,4}[sml]|[2-5]xs|[sm]/[ml]|m/?l|sm|md|lg|la|talla unica|unica|one size|uni|u|\\d{2}(?:[.,]5)?(?:\\s?cm)?)$")
    private val number = Regex("\\d+(?:[.,]\\d+)?")

    private fun fieldOf(label: String): Field? {
        val t = Catalog.plain(label).replace(Regex("[^a-z0-9ºo° ]"), " ").replace(Regex("\\s+"), " ").trim()
        if (t.length > 60) return null
        fun has(vararg w: String) = w.any { it in t }
        val angle = has("angle", "angulo", "°", "winkel")
        return when {
            has("standover", "stand over", "entrepierna libre") -> null
            has("stem", "potencia") && !has("reach", "stack", "angle", "angulo") -> Field.STEM
            has("handlebar", "bar width", "ancho manillar", "anchura manillar", "manillar") && !has("reach", "drop", "stack") -> Field.BAR
            has("crank", "biela") && !has("offset") -> Field.CRANK
            angle && has("seat", "sillin", "asiento", "sattel") -> Field.SEAT_ANGLE
            angle && has("head", "direccion", "frontal", "steer") -> Field.HEAD_ANGLE
            angle -> null
            has("stack", "altura del cuadro", "frame height") && !has("headset", "spacer", "saddle") -> Field.STACK
            (has("reach") && !has("lever", "bar", "spacer")) || has("largo del cuadro", "alcance del cuadro", "frame length") -> Field.REACH
            has("inseam", "entrepierna", "inside leg") -> Field.INSEAM
            has("rider height", "body height", "altura del ciclista", "altura ciclista", "altura recomendada", "estatura", "your height", "tu altura", "recommended height") || t == "altura" || t == "height" -> Field.HEIGHT
            (has("top tube", "tubo superior", "tubo horizontal")) && has("effective", "efectiv", "horizontal", "virtual") -> Field.TOP_TUBE
            has("seat tube", "tubo del sillin", "tubo de sillin", "tubo sillin", "tubo vertical") -> Field.SEAT_TUBE
            t in setOf("size", "sizes", "talla", "tallas", "frame size", "bike size", "talla del cuadro", "taille", "rahmengrosse") -> Field.SIZE
            else -> null
        }
    }

    fun read(page: PageContent): WebGeometry? {
        val fromTables = page.tables.flatMap { listOf(it, transpose(it)) }.mapNotNull(::byRows)
        val best = (fromTables + listOfNotNull(byLines(page.lines))).maxByOrNull { list -> list.count { it.hasGeometry } * 10 + list.sumOf(::known) } ?: return null
        // Las alturas suelen estar en otra tabla de la misma página.
        val heights = page.tables.flatMap { listOf(it, transpose(it)) }.firstNotNullOfOrNull(::heightRows).orEmpty()
        val merged = best.map { s -> if (s.hasHeights) s else heights[key(s.name)]?.let { s.copy(heightMin = it.first, heightMax = it.second) } ?: s }
        return WebGeometry(merged, page.url, page.title).takeIf { GeometryCheck.plausible(merged) }
    }

    private fun known(s: BikeSize) = listOfNotNull(s.seatTubeMm, s.seatAngle, s.headAngle, s.crankMm, s.stemMm, s.barMm, s.heightMin).size
    private fun key(name: String) = Catalog.plain(name).replace(Regex("[^a-z0-9/]|cm"), "")
    private fun transpose(t: List<List<String>>): List<List<String>> = List(t.maxOfOrNull { it.size } ?: 0) { c -> t.map { it.getOrElse(c) { "" } } }

    /** Tabla con una medida por fila y una talla por columna. */
    private fun byRows(t: List<List<String>>): List<BikeSize>? {
        val rows = t.filter { it.size >= 2 }.map { row -> (fieldOf(row[0]) ?: fieldOf(row.take(2).joinToString(" "))) to row }
        val stack = rows.firstOrNull { it.first == Field.STACK }?.second ?: return null
        val reach = rows.firstOrNull { it.first == Field.REACH }?.second ?: return null
        val width = maxOf(stack.size, reach.size)
        val header = rows.firstOrNull { it.first == Field.SIZE }?.second
            ?: t.firstOrNull { row -> row.count { sizeName.matches(Catalog.plain(it).trim()) } >= maxOf(1, (width - 1) / 2) }
        val fields = rows.filter { it.first != null }.groupBy({ it.first!! }, { it.second })
        val out = (1 until width).mapNotNull { c ->
            val cells = fields.mapValues { (_, r) -> r.firstNotNullOfOrNull { row -> row.getOrNull(c)?.takeIf { it.isNotBlank() } } }
            build(header?.getOrNull(c)?.trim().orEmpty().ifBlank { if (width == 2) "Única" else "" }, cells)
        }
        return out.takeIf { l -> l.isNotEmpty() && l.all { it.name.isNotBlank() } }
    }

    /** Páginas que pintan la tabla con cajas: la etiqueta y, a continuación, un número por talla. */
    private fun byLines(lines: List<String>): List<BikeSize>? {
        val cells = lines.flatMap { it.split('\t') }.map { it.trim() }.filter { it.isNotEmpty() }
        val found = mutableMapOf<Field, List<String>>()
        var i = 0
        while (i < cells.size) {
            val f = fieldOf(cells[i])
            if (f == null || f in found) { i++; continue }
            val isValue: (String) -> Boolean = { v -> if (f == Field.SIZE) sizeName.matches(Catalog.plain(v)) else v.length <= 14 && v.first().isDigit() }
            val from = if (i + 1 < cells.size && !isValue(cells[i + 1])) i + 2 else i + 1
            val values = cells.drop(from).take(14).takeWhile(isValue)
            if (values.isNotEmpty()) { found[f] = values; i = from + values.size } else i++
        }
        val n = found[Field.STACK]?.size ?: return null
        if (found[Field.REACH]?.size != n) return null
        val names = found[Field.SIZE]?.takeIf { it.size == n } ?: if (n == 1) listOf("Única") else return null
        return List(n) { c -> build(names[c], found.filterValues { it.size == n }.mapValues { it.value[c] }) ?: return null }
    }

    private fun heightRows(t: List<List<String>>): Map<String, Pair<Double?, Double?>>? {
        val rows = t.filter { it.size >= 2 }
        val h = rows.firstOrNull { fieldOf(it[0]) == Field.HEIGHT } ?: return null
        val s = rows.firstOrNull { fieldOf(it[0]) == Field.SIZE } ?: rows.first()
        return s.indices.drop(1).mapNotNull { c -> h.getOrNull(c)?.let(::range)?.let { key(s[c]) to it } }.toMap().takeIf { it.isNotEmpty() }
    }

    private fun num(s: String?): Double? = s?.let { number.find(it)?.value?.replace(',', '.')?.toDoubleOrNull() }

    /** Longitud en mm: algunas marcas dan la geometría en cm. */
    private fun mm(s: String?, limits: ClosedFloatingPointRange<Double>): Double? {
        val v = num(s) ?: return null
        return listOf(v, v * 10).firstOrNull { it in limits }
    }

    private fun range(s: String): Pair<Double?, Double?>? {
        if ('\'' in s || '"' in s || '″' in s) return null
        val v = number.findAll(s).map { it.value.replace(',', '.').toDouble() }.map { if (it < 3) it * 100 else it }.filter { it in 80.0..230.0 }.toList()
        return when {
            v.size >= 2 -> v[0] to v[1]
            v.isEmpty() -> null
            s.contains('<') || s.contains('≤') -> null to v[0]
            s.contains('>') || s.contains('≥') || s.contains('+') -> v[0] to null
            else -> null
        }
    }

    private fun build(name: String, c: Map<Field, String?>): BikeSize? {
        val stack = mm(c[Field.STACK], 300.0..720.0) ?: return null
        val reach = mm(c[Field.REACH], 220.0..560.0) ?: return null
        val h = c[Field.HEIGHT]?.let(::range)
        val s = BikeSize(
            name.take(14), h?.first, h?.second, null, mm(c[Field.SEAT_TUBE], 200.0..680.0), stack, reach,
            num(c[Field.SEAT_ANGLE])?.takeIf { it in 60.0..85.0 }, num(c[Field.HEAD_ANGLE])?.takeIf { it in 58.0..80.0 },
            mm(c[Field.CRANK], 85.0..185.0), mm(c[Field.STEM], 25.0..140.0), mm(c[Field.BAR], 280.0..850.0),
        )
        val ett = mm(c[Field.TOP_TUBE], 350.0..720.0)
        // Si el tubo superior no cuadra, la tabla está mal leída o es falsa.
        return s.takeIf { ett == null || GeometryCheck.topTubeMatches(s, ett) }
    }
}

/** Ordena los resultados de una búsqueda: primero la web de la marca y las páginas de geometría. */
object LinkRanker {
    /** Sitios que no dan medidas fiables o no son páginas de la bici. */
    private val skip = listOf("geometrygeeks", "youtube.", "facebook.", "instagram.", "wallapop.", "milanuncios.", "ebay.", "amazon.", "reddit.", "pinterest.", "tiktok.", "duckduckgo.")

    fun query(brand: String, model: String) = "$brand $model geometría stack reach tallas".trim()

    /** true si la página habla de esa bici: sirve para confirmar que existe. */
    fun mentions(text: String, brand: String, model: String): Boolean {
        val t = Catalog.plain(text)
        val words = Catalog.plain("$brand $model").split(Regex("[^a-z0-9]+")).filter { it.length > 1 || it.any(Char::isDigit) }
        return words.isNotEmpty() && words.count { it in t } * 3 >= words.size * 2 && words.first() in t
    }

    fun rank(links: List<PageLink>, brand: String, model: String): List<PageLink> {
        val b = Catalog.plain(brand).replace(Regex("[^a-z0-9]"), "")
        return links.filter { l -> l.url.startsWith("https://") && skip.none { it in l.url } && !l.url.endsWith(".pdf") }
            .distinctBy { it.url.substringBefore('#') }
            .mapIndexed { i, l ->
                val host = l.url.removePrefix("https://").substringBefore('/').replace("-", "")
                var s = -i * 0.3
                if (b.length > 1 && b in host) s += 5
                if (mentions(l.text + " " + l.url, brand, model)) s += 4
                if ("geometr" in Catalog.plain(l.text + l.url)) s += 1.5
                l to s
            }.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }
    }
}

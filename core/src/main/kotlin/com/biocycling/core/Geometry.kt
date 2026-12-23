package com.biocycling.core

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

@Serializable
data class Point(val x: Double, val y: Double) {
    operator fun plus(o: Point) = Point(x + o.x, y + o.y)
    operator fun minus(o: Point) = Point(x - o.x, y - o.y)
    operator fun times(k: Double) = Point(x * k, y * k)
    fun length() = hypot(x, y)

    fun rotate(deg: Double): Point {
        val a = deg * PI / 180
        return Point(x * cos(a) - y * sin(a), x * sin(a) + y * cos(a))
    }
}

object Geometry {
    /** Ángulo interior en el vértice b, en grados (0 a 180). */
    fun angle(a: Point, b: Point, c: Point): Double {
        val u = a - b
        val v = c - b
        val n = u.length() * v.length()
        if (n == 0.0) return Double.NaN
        return acos(((u.x * v.x + u.y * v.y) / n).coerceIn(-1.0, 1.0)) * 180 / PI
    }

    /** Inclinación del tronco sobre la horizontal con y hacia abajo (coordenadas de imagen). */
    fun trunkAngle(hip: Point, shoulder: Point, facing: Int): Double =
        atan2(hip.y - shoulder.y, (shoulder.x - hip.x) * facing) * 180 / PI
}

fun List<Double>.median(): Double {
    if (isEmpty()) return Double.NaN
    val s = sorted()
    val m = s.size / 2
    return if (s.size % 2 == 1) s[m] else (s[m - 1] + s[m]) / 2
}

fun List<Double>.percentile(p: Double): Double {
    if (isEmpty()) return Double.NaN
    val s = sorted()
    val i = p * (s.size - 1)
    val lo = i.toInt()
    val hi = minOf(lo + 1, s.size - 1)
    return s[lo] + (s[hi] - s[lo]) * (i - lo)
}

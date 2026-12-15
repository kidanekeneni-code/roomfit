package com.keneni.roomfit

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class Vec3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
}

object Geometry {
    fun distance(a: Vec3, b: Vec3): Double {
        val dx = (a.x - b.x).toDouble(); val dy = (a.y - b.y).toDouble(); val dz = (a.z - b.z).toDouble()
        return sqrt(dx * dx + dy * dy + dz * dz)
    }
    fun horizontalDistance(a: Vec3, b: Vec3): Double {
        val dx = (a.x - b.x).toDouble(); val dz = (a.z - b.z).toDouble()
        return sqrt(dx * dx + dz * dz)
    }
    fun polylineLength(points: List<Vec3>): Double =
        points.zipWithNext { a, b -> distance(a, b) }.sum()

    /** Corners of a floor rectangle. Length runs along local X, width along local Z. */
    fun floorRectangle(center: Vec3, lengthM: Double, widthM: Double, angleDeg: Double): List<Vec3> {
        val hl = lengthM / 2.0; val hw = widthM / 2.0
        val rad = Math.toRadians(angleDeg); val c = cos(rad); val s = sin(rad)
        return listOf(-hl to -hw, hl to -hw, hl to hw, -hl to hw).map { (lx, lz) ->
            Vec3(
                (center.x + lx * c - lz * s).toFloat(),
                center.y + 0.01f,
                (center.z + lx * s + lz * c).toFloat()
            )
        }
    }

    data class FitResult(
        val fits: Boolean,
        val fitsRotated: Boolean,
        val bestOrientation: String,
        val roomArea: Double,
        val itemArea: Double,
        val remainingArea: Double,
        val remainingLength: Double,
        val remainingWidth: Double,
        val widestWalkway: Double,
        val tight: Boolean
    )

    /**
     * Geometric fit only. A bed can fit on paper and still block a door or
     * leave no walking space, so [FitResult.tight] and the walkway number
     * must be shown to the user as well.
     */
    fun fit(roomL: Double, roomW: Double, itemL: Double, itemW: Double): FitResult {
        require(roomL > 0 && roomW > 0 && itemL > 0 && itemW > 0) { "Sizes must be above zero" }
        val normal = itemL <= roomL && itemW <= roomW
        val rotated = itemW <= roomL && itemL <= roomW
        // Keep the orientation the user entered when it fits; only turn the
        // item sideways when that is the only way it fits.
        val useRotated = !normal && rotated
        val il = if (useRotated) itemW else itemL
        val iw = if (useRotated) itemL else itemW
        val fits = normal || rotated
        val remL = roomL - il; val remW = roomW - iw
        val walk = if (fits) max(remL, remW) else 0.0
        return FitResult(
            fits = fits,
            fitsRotated = rotated && !normal,
            bestOrientation = when {
                !fits -> "Does not fit in either direction"
                useRotated -> "Turn it sideways"
                else -> "Straight, as entered"
            },
            roomArea = roomL * roomW,
            itemArea = itemL * itemW,
            remainingArea = max(0.0, roomL * roomW - itemL * itemW),
            remainingLength = remL,
            remainingWidth = remW,
            widestWalkway = walk,
            tight = fits && walk < 0.60
        )
    }

    fun format(metres: Double, unit: String): String = when (unit) {
        "cm" -> "%.0f cm".format(metres * 100.0)
        "ft" -> "%.2f ft".format(metres * 3.280839895)
        else -> "%.2f m".format(metres)
    }
    fun formatArea(m2: Double, unit: String): String = when (unit) {
        "ft" -> "%.1f ft²".format(m2 * 10.7639104)
        else -> "%.2f m²".format(m2)
    }
    /** Parse a size typed in the current display unit back to metres. */
    fun parseToMetres(text: String, unit: String): Double? {
        val v = text.trim().replace(',', '.').toDoubleOrNull() ?: return null
        if (v <= 0) return null
        return when (unit) {
            "cm" -> v / 100.0
            "ft" -> v / 3.280839895
            else -> v
        }
    }
    fun toDisplay(metres: Double, unit: String): String = when (unit) {
        "cm" -> "%.0f".format(metres * 100)
        "ft" -> "%.2f".format(metres * 3.280839895)
        else -> "%.2f".format(metres)
    }
    fun clamp(v: Double, lo: Double, hi: Double) = min(hi, max(lo, v))
    fun absDiff(a: Double, b: Double) = abs(a - b)
}

package com.pasa.lift.domain

object RpeTable {
    private val rpeRows = listOf(10.0, 9.5, 9.0, 8.5, 8.0, 7.5, 7.0, 6.5, 6.0)

    // Columns: 1..10 reps. Cell RPE 8.5 x 5 is 0.83, not the spreadsheet 0.72.
    private val fractions = arrayOf(
        doubleArrayOf(1.00, 0.96, 0.92, 0.89, 0.86, 0.84, 0.81, 0.79, 0.76, 0.74),
        doubleArrayOf(0.98, 0.94, 0.91, 0.88, 0.85, 0.82, 0.80, 0.77, 0.75, 0.72),
        doubleArrayOf(0.96, 0.92, 0.89, 0.86, 0.84, 0.81, 0.79, 0.76, 0.74, 0.71),
        doubleArrayOf(0.94, 0.91, 0.88, 0.85, 0.83, 0.80, 0.77, 0.75, 0.72, 0.69),
        doubleArrayOf(0.92, 0.89, 0.86, 0.84, 0.81, 0.79, 0.76, 0.74, 0.71, 0.68),
        doubleArrayOf(0.91, 0.88, 0.85, 0.82, 0.80, 0.77, 0.75, 0.72, 0.69, 0.67),
        doubleArrayOf(0.89, 0.86, 0.84, 0.81, 0.79, 0.76, 0.74, 0.71, 0.68, 0.65),
        doubleArrayOf(0.88, 0.85, 0.82, 0.80, 0.77, 0.75, 0.72, 0.69, 0.67, 0.64),
        doubleArrayOf(0.86, 0.84, 0.81, 0.79, 0.76, 0.74, 0.71, 0.68, 0.65, 0.62),
    )

    fun fraction(reps: Int, rpe: Double): Double? {
        if (reps !in 1..10) return null
        val row = rpeRows.indexOfFirst { kotlin.math.abs(it - rpe) < 1e-6 }
        if (row < 0) return null
        return fractions[row][reps - 1]
    }

    fun usableForWorkingWeight(reps: Int, rpe: Double): Boolean {
        return reps in 1..10 && rpe >= 6.0 && fraction(reps, rpe) != null
    }

    fun nearestReps(targetRpe: Double, actualFraction: Double): Int? {
        if (actualFraction <= 0.0) return null
        var bestReps: Int? = null
        var bestDelta = Double.MAX_VALUE
        for (reps in 1..10) {
            val table = fraction(reps, targetRpe) ?: continue
            val delta = kotlin.math.abs(table - actualFraction)
            if (delta < bestDelta) {
                bestDelta = delta
                bestReps = reps
            }
        }
        return bestReps
    }

    fun nearestRpe(reps: Int, actualFraction: Double): Double? {
        if (reps !in 1..10) return null
        var bestRpe = rpeRows.first()
        var bestDelta = Double.MAX_VALUE
        for (rpe in rpeRows) {
            val table = fraction(reps, rpe) ?: continue
            val delta = kotlin.math.abs(table - actualFraction)
            if (delta < bestDelta) {
                bestDelta = delta
                bestRpe = rpe
            }
        }
        return bestRpe
    }
}

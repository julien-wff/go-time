package com.julien_wff.gotime.domain

internal enum class WorkAccuracyCheck(val durationMillis: Long, val cooldownMillis: Long) {
    Outside(30_000, 120_000),
    Motion(25_000, 90_000),
}

internal class WorkExitChecks(radiusMeters: Int) {
    private val insideLimit = radiusMeters - minOf(25f, radiusMeters / 4f)
    private var comfortablyInsideAt: Long? = null
    private var lastMotionAt: Long? = null
    private var lastCheckAt: Long? = null

    fun recordLocation(elapsedMillis: Long, insideDistanceWithAccuracy: Float?) {
        comfortablyInsideAt = elapsedMillis.takeIf {
            insideDistanceWithAccuracy != null && insideDistanceWithAccuracy <= insideLimit
        }
    }

    fun isComfortablyInside(now: Long) = comfortablyInsideAt?.let { now - it in 0L..<45_000L } == true

    fun recordMotion(elapsedMillis: Long) {
        lastMotionAt = maxOf(lastMotionAt ?: elapsedMillis, elapsedMillis)
    }

    fun clearMotion() {
        lastMotionAt = null
    }

    fun startCheck(now: Long, outside: Boolean): WorkAccuracyCheck? {
        val sinceCheck = lastCheckAt?.let { now - it } ?: Long.MAX_VALUE
        val recentMotion = lastMotionAt?.let { now - it in 0L..90_000L } == true
        val check = when {
            outside && sinceCheck >= WorkAccuracyCheck.Outside.cooldownMillis -> WorkAccuracyCheck.Outside
            recentMotion && !isComfortablyInside(now) &&
                sinceCheck >= WorkAccuracyCheck.Motion.cooldownMillis -> WorkAccuracyCheck.Motion
            else -> null
        }
        if (check != null) lastCheckAt = now
        return check
    }
}

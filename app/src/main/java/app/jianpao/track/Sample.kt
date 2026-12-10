package app.jianpao.track

/**
 * One GPS sample. [speedMps] is the chip's reported speed when it has one.
 * Null means the fix did not include speed.
 */
data class Sample(
    val timeMillis: Long,
    val lat: Double,
    val lon: Double,
    val accuracyMeters: Float,
    val speedMps: Float?,
    val altitudeMeters: Double?,
)

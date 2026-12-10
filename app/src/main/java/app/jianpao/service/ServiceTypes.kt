package app.jianpao.service

/**
 * Foreground-service type bits. Values match android.content.pm.ServiceInfo.
 * One service carries location, the metronome, or both. Never a second service.
 */
object ServiceTypes {
    const val LOCATION = 8
    const val SPECIAL = 1 shl 30

    fun mask(tracking: Boolean, metronome: Boolean, sdkInt: Int): Int {
        if (sdkInt < 29) return 0
        var type = 0
        if (tracking) type = type or LOCATION
        if (sdkInt >= 34 && (metronome || type == 0)) type = type or SPECIAL
        return type
    }
}

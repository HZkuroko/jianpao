package app.jianpao.track

enum class ActivityKind(val code: String) {
    RUN("run"),
    BIKE("bike");

    companion object {
        fun from(code: String?): ActivityKind = if (code == BIKE.code) BIKE else RUN
    }
}

enum class SpeedUnit(val code: String) {
    PACE("pace"),
    KMH("kmh");

    companion object {
        fun from(code: String?): SpeedUnit = if (code == KMH.code) KMH else PACE

        /** Bicycle readouts stay in km/h. The setting applies only to running. */
        fun forActivity(activity: ActivityKind, setting: SpeedUnit): SpeedUnit =
            if (activity == ActivityKind.BIKE) KMH else setting
    }
}

package app.jianpao.session

enum class Phase {
    IDLE,
    RUNNING,
    PAUSED,
}

enum class GpsState {
    UNKNOWN,
    WAITING,
    FIX,
    WEAK,
    OFF,
}

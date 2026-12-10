package app.jianpao.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.jianpao.track.ActivityKind

@Entity(tableName = "runs")
data class RunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val endedAt: Long,
    val movingMs: Long,
    val distanceMeters: Double,
    val peakSpeedMps: Double? = null,
    val slowSpeedMps: Double? = null,
    val activity: String = ActivityKind.RUN.code,
)

@Entity(
    tableName = "points",
    foreignKeys = [
        ForeignKey(
            entity = RunEntity::class,
            parentColumns = ["id"],
            childColumns = ["runId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("runId")],
)
data class PointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val runId: Long,
    val timeMillis: Long,
    val lat: Double,
    val lon: Double,
    val altitudeMeters: Double?,
    val segment: Int,
)

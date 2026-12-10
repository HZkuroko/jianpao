package app.jianpao.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import app.jianpao.track.TrackPoint

@Dao
interface RunDao {
    @Insert
    fun insertRun(run: RunEntity): Long

    @Insert
    fun insertPoint(point: PointEntity)

    @Query("UPDATE runs SET distanceMeters = :distance, movingMs = :moving WHERE id = :id")
    fun updateOpen(id: Long, distance: Double, moving: Long)

    @Query(
        "UPDATE runs SET distanceMeters = :distance, movingMs = :moving, endedAt = :ended, " +
            "peakSpeedMps = :peak, slowSpeedMps = :slow WHERE id = :id",
    )
    fun finish(id: Long, distance: Double, moving: Long, ended: Long, peak: Double?, slow: Double?)

    @Query("DELETE FROM runs WHERE id = :id")
    fun deleteRun(id: Long)

    @Query("SELECT * FROM runs WHERE id = :id")
    fun get(id: Long): RunEntity?

    @Query("SELECT * FROM runs WHERE endedAt = 0 ORDER BY startedAt DESC LIMIT 1")
    fun openRun(): RunEntity?

    @Query("SELECT * FROM runs WHERE endedAt > 0 ORDER BY startedAt DESC, id DESC")
    fun history(): List<RunEntity>

    @Query(
        "SELECT * FROM runs WHERE endedAt > 0 AND activity = :activity " +
            "ORDER BY startedAt DESC, id DESC",
    )
    fun historyOf(activity: String): List<RunEntity>

    @Query(
        "SELECT * FROM runs WHERE endedAt > 0 AND activity = :activity " +
            "ORDER BY startedAt DESC, id DESC LIMIT :limit",
    )
    fun recent(activity: String, limit: Int): List<RunEntity>

    @Query("SELECT SUM(distanceMeters) FROM runs WHERE endedAt > 0")
    fun totalDistanceOrNull(): Double?

    @Query(
        "SELECT timeMillis, lat, lon, altitudeMeters, segment FROM points " +
            "WHERE runId = :runId ORDER BY timeMillis ASC, id ASC",
    )
    fun points(runId: Long): List<TrackPoint>

    @Query("SELECT MAX(segment) FROM points WHERE runId = :runId")
    fun maxSegment(runId: Long): Int?
}

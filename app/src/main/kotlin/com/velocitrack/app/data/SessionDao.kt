package com.velocitrack.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class Totals(val rides: Int, val km: Float)

@Dao
interface SessionDao {
    @Insert
    suspend fun insertSession(session: SessionEntity): Long

    @Insert
    suspend fun insertSamples(samples: List<TelemetrySampleEntity>)

    @Query("SELECT * FROM sessions ORDER BY startedAtMs DESC")
    fun observeSessions(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun getSession(id: Long): SessionEntity?

    @Query("SELECT * FROM telemetry_samples WHERE sessionId = :sessionId ORDER BY timestampMs")
    suspend fun getSamples(sessionId: Long): List<TelemetrySampleEntity>

    @Delete
    suspend fun deleteSession(session: SessionEntity)

    /** L'inizio è l'identità di una sessione nella cartella dei dati. */
    @Query("SELECT startedAtMs FROM sessions")
    suspend fun startTimes(): List<Long>

    @Query("SELECT * FROM sessions WHERE startedAtMs = :startedAtMs LIMIT 1")
    suspend fun getSessionByStart(startedAtMs: Long): SessionEntity?

    @Query("DELETE FROM sessions WHERE startedAtMs = :startedAtMs")
    suspend fun deleteByStart(startedAtMs: Long)

    @Query("SELECT * FROM sessions ORDER BY startedAtMs DESC LIMIT 1")
    suspend fun latestSession(): SessionEntity?

    @Query("SELECT COUNT(*) AS rides, COALESCE(SUM(distanceKm), 0) AS km FROM sessions")
    suspend fun totals(): Totals

    /** Summary and samples land together or not at all. */
    @Transaction
    suspend fun insertSessionWithSamples(session: SessionEntity, samples: List<TelemetrySampleEntity>): Long {
        val id = insertSession(session)
        insertSamples(samples.map { it.copy(sessionId = id) })
        return id
    }
}

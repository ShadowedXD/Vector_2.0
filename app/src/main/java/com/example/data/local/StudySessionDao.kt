package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface StudySessionDao {

    @Query("SELECT * FROM study_sessions ORDER BY date DESC")
    fun observeAllSessions(): Flow<List<StudySessionEntity>>

    @Query("SELECT * FROM study_sessions WHERE date >= :sinceEpochMillis ORDER BY date DESC")
    fun observeSessionsSince(sinceEpochMillis: Long): Flow<List<StudySessionEntity>>

    @Query("SELECT * FROM study_sessions ORDER BY date DESC")
    suspend fun getAllSessionsOnce(): List<StudySessionEntity>

    @Query("SELECT * FROM study_sessions WHERE cloudId = :cloudId LIMIT 1")
    suspend fun getByCloudId(cloudId: String): StudySessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: StudySessionEntity): Long

    @Query("UPDATE study_sessions SET cloudId = :cloudId WHERE id = :sessionId")
    suspend fun updateCloudId(sessionId: Long, cloudId: String)

    @Query("DELETE FROM study_sessions WHERE id = :sessionId")
    suspend fun deleteSessionById(sessionId: Long)

    @Query("DELETE FROM study_sessions WHERE cloudId = :cloudId")
    suspend fun deleteByCloudId(cloudId: String)
}

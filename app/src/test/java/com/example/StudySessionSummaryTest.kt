package com.example

import com.example.data.local.StudySessionDao
import com.example.data.local.StudySessionEntity
import com.example.data.repository.StudySessionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.TimeUnit

class StudySessionSummaryTest {

    private val fakeDao = object : StudySessionDao {
        override fun observeAllSessions(): Flow<List<StudySessionEntity>> = flowOf(emptyList())
        override fun observeSessionsSince(sinceEpochMillis: Long): Flow<List<StudySessionEntity>> = flowOf(emptyList())
        override suspend fun getAllSessionsOnce(): List<StudySessionEntity> = emptyList()
        override suspend fun getByCloudId(cloudId: String): StudySessionEntity? = null
        override suspend fun insertSession(session: StudySessionEntity): Long = 1L
        override suspend fun updateCloudId(sessionId: Long, cloudId: String) {}
        override suspend fun deleteSessionById(sessionId: Long) {}
        override suspend fun deleteByCloudId(cloudId: String) {}
    }

    private val repository = StudySessionRepository(fakeDao)

    @Test
    fun `empty sessions returns zero metrics and 7 day slots`() {
        val summary = repository.computeSummary(emptyList(), nowMillis = 1_700_000_000_000L)
        assertEquals(0, summary.currentStreakDays)
        assertEquals(0, summary.totalMinutes)
        assertEquals(0, summary.completedSessionsCount)
        assertEquals(7, summary.weeklyMetrics.size)
    }

    @Test
    fun `computes consecutive day streak and subject breakdown`() {
        val now = 1_700_000_000_000L
        val oneDayMs = TimeUnit.DAYS.toMillis(1)
        val sessions = listOf(
            StudySessionEntity(1, now, 25, "POMODORO", "Coding", true),
            StudySessionEntity(2, now - oneDayMs, 45, "STOPWATCH", "Math", true),
            StudySessionEntity(3, now - oneDayMs * 2, 20, "POMODORO", "Coding", true),
            // Gap at day -3 breaks streak before day -4
            StudySessionEntity(4, now - oneDayMs * 4, 30, "POMODORO", "Reading", true)
        )

        val summary = repository.computeSummary(sessions, nowMillis = now)
        assertEquals(3, summary.currentStreakDays)
        assertEquals(120, summary.totalMinutes)
        assertEquals(4, summary.completedSessionsCount)
        assertEquals(25, summary.todayMinutes)
        assertEquals("Coding", summary.subjectBreakdown.first().subject)
        assertEquals(45, summary.subjectBreakdown.first().minutes)
    }
}

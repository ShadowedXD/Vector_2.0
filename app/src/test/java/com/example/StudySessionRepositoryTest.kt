package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AnchorDatabase
import com.example.data.repository.StudySessionRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StudySessionRepositoryTest {

    private lateinit var database: AnchorDatabase
    private lateinit var repository: StudySessionRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AnchorDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = StudySessionRepository(database.studySessionDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `records session in Room and computes streak and totals`() = runTest {
        val now = 1_700_000_000_000L
        val oneDayMs = TimeUnit.DAYS.toMillis(1)

        repository.recordSession(25, "POMODORO", "Coding", completed = true, timestampMillis = now)
        repository.recordSession(30, "STOPWATCH", "Math", completed = true, timestampMillis = now - oneDayMs)

        val stored = repository.allSessions.first()
        assertEquals(2, stored.size)

        val summary = repository.computeSummary(stored, nowMillis = now)
        assertEquals(2, summary.currentStreakDays)
        assertEquals(55, summary.totalMinutes)
        assertEquals(2, summary.completedSessionsCount)
        assertEquals(25, summary.todayMinutes)
        assertEquals(7, summary.weeklyMetrics.size)
    }
}

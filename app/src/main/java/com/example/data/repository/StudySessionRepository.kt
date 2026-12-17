package com.example.data.repository

import com.example.data.local.StudySessionDao
import com.example.data.local.StudySessionEntity
import com.example.data.remote.CloudStudySessionDoc
import com.example.data.remote.CloudSyncRepository
import com.example.domain.model.AnalyticsSummary
import com.example.domain.model.DailyFocusMetric
import com.example.domain.model.SubjectBreakdown
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.flow.Flow
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StudySessionRepository private constructor(
    private val dao: StudySessionDao,
    private val cloudSyncRepository: CloudSyncRepository?,
    private val auth: FirebaseAuth?,
    @Suppress("UNUSED_PARAMETER") marker: Boolean
) {
    @Inject
    constructor(
        dao: StudySessionDao,
        cloudSyncRepository: CloudSyncRepository,
        auth: FirebaseAuth
    ) : this(dao, cloudSyncRepository, auth, false)

    constructor(dao: StudySessionDao) : this(dao, null, null, false)

    val allSessions: Flow<List<StudySessionEntity>> = dao.observeAllSessions()

    suspend fun recordSession(
        durationMinutes: Int,
        modeType: String,
        subjectTag: String,
        completed: Boolean,
        timestampMillis: Long = System.currentTimeMillis()
    ): Long {
        if (durationMinutes <= 0) return -1L
        val cloudId = "android_${timestampMillis}_${durationMinutes}"
        val rowId = dao.insertSession(
            StudySessionEntity(
                date = timestampMillis,
                durationMinutes = durationMinutes,
                modeType = modeType,
                subjectTag = subjectTag,
                completed = completed,
                cloudId = cloudId,
                platform = "ANDROID"
            )
        )
        val uid = auth?.currentUser?.uid
        if (!uid.isNullOrBlank()) {
            cloudSyncRepository?.upsertSession(
                userId = uid,
                docId = cloudId,
                dateMillis = timestampMillis,
                durationMinutes = durationMinutes,
                modeType = modeType,
                subjectTag = subjectTag,
                completed = completed,
                platform = "ANDROID"
            )
        }
        return rowId
    }

    suspend fun deleteSession(sessionId: Long) {
        val allLocal = dao.getAllSessionsOnce()
        val target = allLocal.firstOrNull { it.id == sessionId }
        dao.deleteSessionById(sessionId)
        val uid = auth?.currentUser?.uid
        if (!uid.isNullOrBlank() && target != null && target.cloudId.isNotBlank()) {
            cloudSyncRepository?.deleteSession(uid, target.cloudId)
        }
    }

    suspend fun syncUnsyncedLocalSessions(userId: String) {
        val localSessions = dao.getAllSessionsOnce()
        for (session in localSessions) {
            val docId = if (session.cloudId.isNotBlank()) {
                session.cloudId
            } else {
                val generated = "android_${session.date}_${session.durationMinutes}_${session.id}"
                dao.updateCloudId(session.id, generated)
                generated
            }
            cloudSyncRepository?.upsertSession(
                userId = userId,
                docId = docId,
                dateMillis = session.date,
                durationMinutes = session.durationMinutes,
                modeType = session.modeType,
                subjectTag = session.subjectTag,
                completed = session.completed,
                platform = session.platform
            )
        }
    }

    suspend fun mergeRemoteSessions(remoteDocs: List<CloudStudySessionDoc>) {
        if (remoteDocs.isEmpty()) return
        for (doc in remoteDocs) {
            if (doc.id.isBlank() || doc.durationMinutes <= 0L || doc.dateMillis <= 0L) continue
            val existing = dao.getByCloudId(doc.id)
            if (existing == null) {
                dao.insertSession(
                    StudySessionEntity(
                        date = doc.dateMillis,
                        durationMinutes = doc.durationMinutes.toInt().coerceIn(1, 1440),
                        modeType = if (doc.modeType == "STOPWATCH") "STOPWATCH" else "POMODORO",
                        subjectTag = doc.subjectTag.ifBlank { "Deep Work" },
                        completed = doc.completed,
                        cloudId = doc.id,
                        platform = if (doc.platform == "DESKTOP") "DESKTOP" else "ANDROID"
                    )
                )
            }
        }
    }

    fun computeSummary(sessions: List<StudySessionEntity>, nowMillis: Long = System.currentTimeMillis()): AnalyticsSummary {
        if (sessions.isEmpty()) {
            return AnalyticsSummary(weeklyMetrics = buildEmptyWeek(nowMillis))
        }

        val dayFormatter = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val dayLabelFormatter = SimpleDateFormat("EEE", Locale.US)

        val completedSessions = sessions.filter { it.completed }
        val totalMinutes = sessions.sumOf { it.durationMinutes }

        val minutesByDay = mutableMapOf<String, Int>()
        val completedDays = mutableSetOf<String>()
        sessions.forEach { session ->
            val key = dayFormatter.format(Date(session.date))
            minutesByDay[key] = (minutesByDay[key] ?: 0) + session.durationMinutes
            if (session.completed && session.durationMinutes > 0) {
                completedDays.add(key)
            }
        }

        val todayKey = dayFormatter.format(Date(nowMillis))
        val todayMinutes = minutesByDay[todayKey] ?: 0

        val streak = calculateStreak(completedDays, nowMillis, dayFormatter)

        val weeklyMetrics = (6 downTo 0).map { offset ->
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                add(Calendar.DAY_OF_YEAR, -offset)
            }
            val date = cal.time
            val key = dayFormatter.format(date)
            DailyFocusMetric(
                dayLabel = dayLabelFormatter.format(date),
                dateKey = key,
                minutes = minutesByDay[key] ?: 0,
                isToday = offset == 0
            )
        }

        val subjectTotals = sessions.groupBy { it.subjectTag }
            .mapValues { (_, list) -> list.sumOf { it.durationMinutes } }
            .entries
            .sortedByDescending { it.value }
            .map { (subject, mins) ->
                SubjectBreakdown(
                    subject = subject,
                    minutes = mins,
                    fraction = if (totalMinutes > 0) mins.toFloat() / totalMinutes.toFloat() else 0f
                )
            }

        return AnalyticsSummary(
            currentStreakDays = streak,
            totalMinutes = totalMinutes,
            completedSessionsCount = completedSessions.size,
            todayMinutes = todayMinutes,
            weeklyMetrics = weeklyMetrics,
            subjectBreakdown = subjectTotals
        )
    }

    private fun buildEmptyWeek(nowMillis: Long): List<DailyFocusMetric> {
        val dayFormatter = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val dayLabelFormatter = SimpleDateFormat("EEE", Locale.US)
        return (6 downTo 0).map { offset ->
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                add(Calendar.DAY_OF_YEAR, -offset)
            }
            val date = cal.time
            DailyFocusMetric(
                dayLabel = dayLabelFormatter.format(date),
                dateKey = dayFormatter.format(date),
                minutes = 0,
                isToday = offset == 0
            )
        }
    }

    private fun calculateStreak(
        completedDays: Set<String>,
        nowMillis: Long,
        formatter: SimpleDateFormat
    ): Int {
        if (completedDays.isEmpty()) return 0
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val todayKey = formatter.format(cal.time)
        if (!completedDays.contains(todayKey)) {
            cal.add(Calendar.DAY_OF_YEAR, -1)
            val yesterdayKey = formatter.format(cal.time)
            if (!completedDays.contains(yesterdayKey)) return 0
        }
        var streak = 0
        while (completedDays.contains(formatter.format(cal.time))) {
            streak++
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        return streak
    }
}

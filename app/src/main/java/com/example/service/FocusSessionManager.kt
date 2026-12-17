package com.example.service

import com.example.data.preferences.AnchorPreferencesRepository
import com.example.data.repository.StudySessionRepository
import com.example.domain.model.BlockedFeedAlert
import com.example.domain.model.FocusTimerSnapshot
import com.example.domain.model.PomodoroPhase
import com.example.domain.model.TimerMode
import com.example.domain.model.TimerRunState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FocusSessionManager @Inject constructor(
    private val studySessionRepository: StudySessionRepository,
    private val preferencesRepository: AnchorPreferencesRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _timerSnapshot = MutableStateFlow(FocusTimerSnapshot())
    val timerSnapshot: StateFlow<FocusTimerSnapshot> = _timerSnapshot.asStateFlow()

    private val _blockedFeedAlerts = MutableSharedFlow<BlockedFeedAlert>(extraBufferCapacity = 8)
    val blockedFeedAlerts: SharedFlow<BlockedFeedAlert> = _blockedFeedAlerts.asSharedFlow()

    private var lastOverlayLaunchedAtMillis: Long = 0L

    init {
        scope.launch {
            preferencesRepository.preferencesFlow.collect { prefs ->
                _timerSnapshot.update { current ->
                    if (current.runState == TimerRunState.IDLE) {
                        val phaseSeconds = phaseDurationSeconds(
                            phase = current.phase,
                            focusMin = prefs.pomodoroFocusMinutes,
                            shortBreakMin = prefs.pomodoroShortBreakMinutes,
                            longBreakMin = prefs.pomodoroLongBreakMinutes
                        )
                        current.copy(
                            remainingSeconds = if (current.mode == TimerMode.POMODORO) phaseSeconds else 0L,
                            totalPhaseSeconds = phaseSeconds,
                            subjectTag = prefs.selectedSubjectTag,
                            strictShieldEnabled = prefs.strictShieldEnabled
                        )
                    } else {
                        current.copy(
                            subjectTag = prefs.selectedSubjectTag,
                            strictShieldEnabled = prefs.strictShieldEnabled
                        )
                    }
                }
            }
        }
    }

    fun selectMode(mode: TimerMode) {
        val current = _timerSnapshot.value
        if (current.runState != TimerRunState.IDLE) return
        scope.launch {
            val prefs = preferencesRepository.preferencesFlow.first()
            val focusSeconds = prefs.pomodoroFocusMinutes * 60L
            _timerSnapshot.update {
                it.copy(
                    mode = mode,
                    phase = PomodoroPhase.FOCUS,
                    remainingSeconds = if (mode == TimerMode.POMODORO) focusSeconds else 0L,
                    totalPhaseSeconds = focusSeconds,
                    elapsedSeconds = 0L
                )
            }
        }
    }

    fun updateTimerState(transform: (FocusTimerSnapshot) -> FocusTimerSnapshot) {
        _timerSnapshot.update(transform)
    }

    suspend fun onPomodoroPhaseCompleted(): PomodoroPhase {
        val current = _timerSnapshot.value
        val prefs = preferencesRepository.preferencesFlow.first()

        var nextCompletedCount = current.completedPomodorosInCycle
        if (current.phase == PomodoroPhase.FOCUS) {
            val minutes = (current.totalPhaseSeconds / 60L).toInt().coerceAtLeast(1)
            studySessionRepository.recordSession(
                durationMinutes = minutes,
                modeType = TimerMode.POMODORO.dbValue,
                subjectTag = current.subjectTag,
                completed = true
            )
            nextCompletedCount += 1
        }

        val nextPhase = when (current.phase) {
            PomodoroPhase.FOCUS -> if (nextCompletedCount % 4 == 0) PomodoroPhase.LONG_BREAK else PomodoroPhase.SHORT_BREAK
            PomodoroPhase.SHORT_BREAK, PomodoroPhase.LONG_BREAK -> PomodoroPhase.FOCUS
        }

        val nextSeconds = phaseDurationSeconds(
            phase = nextPhase,
            focusMin = prefs.pomodoroFocusMinutes,
            shortBreakMin = prefs.pomodoroShortBreakMinutes,
            longBreakMin = prefs.pomodoroLongBreakMinutes
        )

        _timerSnapshot.update {
            it.copy(
                phase = nextPhase,
                runState = TimerRunState.IDLE,
                remainingSeconds = nextSeconds,
                totalPhaseSeconds = nextSeconds,
                elapsedSeconds = 0L,
                completedPomodorosInCycle = nextCompletedCount
            )
        }
        return nextPhase
    }

    suspend fun finishAndSaveCurrentSession(completed: Boolean): Int {
        val current = _timerSnapshot.value
        val prefs = preferencesRepository.preferencesFlow.first()

        val activeSeconds = when (current.mode) {
            TimerMode.STOPWATCH -> current.elapsedSeconds
            TimerMode.POMODORO -> {
                if (current.phase == PomodoroPhase.FOCUS) {
                    (current.totalPhaseSeconds - current.remainingSeconds).coerceAtLeast(0L)
                } else {
                    0L
                }
            }
        }
        val recordedMinutes = (activeSeconds / 60L).toInt()
        if (recordedMinutes >= 1) {
            studySessionRepository.recordSession(
                durationMinutes = recordedMinutes,
                modeType = current.mode.dbValue,
                subjectTag = current.subjectTag,
                completed = completed
            )
        }

        val resetSeconds = phaseDurationSeconds(
            phase = PomodoroPhase.FOCUS,
            focusMin = prefs.pomodoroFocusMinutes,
            shortBreakMin = prefs.pomodoroShortBreakMinutes,
            longBreakMin = prefs.pomodoroLongBreakMinutes
        )

        _timerSnapshot.update {
            it.copy(
                phase = PomodoroPhase.FOCUS,
                runState = TimerRunState.IDLE,
                remainingSeconds = if (it.mode == TimerMode.POMODORO) resetSeconds else 0L,
                totalPhaseSeconds = resetSeconds,
                elapsedSeconds = 0L,
                sessionStartedAtMillis = 0L,
                temporaryBypassUntilMillis = 0L
            )
        }
        return recordedMinutes
    }

    fun grantTemporaryBypass(durationMillis: Long = 120_000L) {
        _timerSnapshot.update {
            it.copy(temporaryBypassUntilMillis = System.currentTimeMillis() + durationMillis)
        }
    }

    fun emitBlockedFeedAlert(platformName: String, reason: String = "Off-topic feed") {
        _blockedFeedAlerts.tryEmit(BlockedFeedAlert(platformName = platformName, reason = reason))
        scope.launch {
            preferencesRepository.incrementShortsBlockedCount()
        }
    }

    fun canLaunchBlockOverlayNow(cooldownMillis: Long = 1_500L): Boolean {
        val now = System.currentTimeMillis()
        return if (now - lastOverlayLaunchedAtMillis >= cooldownMillis) {
            lastOverlayLaunchedAtMillis = now
            true
        } else {
            false
        }
    }

    private fun phaseDurationSeconds(
        phase: PomodoroPhase,
        focusMin: Int,
        shortBreakMin: Int,
        longBreakMin: Int
    ): Long = when (phase) {
        PomodoroPhase.FOCUS -> focusMin * 60L
        PomodoroPhase.SHORT_BREAK -> shortBreakMin * 60L
        PomodoroPhase.LONG_BREAK -> longBreakMin * 60L
    }
}

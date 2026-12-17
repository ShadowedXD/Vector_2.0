package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.FocusTimerSnapshot
import com.example.domain.model.PomodoroPhase
import com.example.domain.model.TimerMode
import com.example.domain.model.TimerRunState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.viewmodel.FocusViewModel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val DEFAULT_SUBJECTS = listOf("Deep Work", "Coding", "Math", "Reading", "Science", "Languages")

@Composable
fun FocusScreen(
    viewModel: FocusViewModel,
    onNavigateToPermissions: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val timer = uiState.timer
    val prefs = uiState.preferences

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshPermissions()
    }

    var showIntervalDialog by remember { mutableStateOf(false) }
    var showCustomTagDialog by remember { mutableStateOf(false) }

    val scrollState = rememberScrollState()

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Minimal Monochrome Header
            MinimalFocusHeader(
                shortsBlockedCount = prefs.shortsBlockedCount,
                permissionsComplete = uiState.permissions.allGranted,
                grantedCount = uiState.permissions.grantedCount,
                darkThemeEnabled = prefs.darkThemeEnabled,
                onToggleTheme = { viewModel.toggleDarkTheme(!prefs.darkThemeEnabled) },
                onSetupClick = onNavigateToPermissions
            )

            // Mode Segmented Switcher (Pomodoro / Stopwatch)
            ModeSelectorPill(
                selectedMode = timer.mode,
                enabled = timer.runState == TimerRunState.IDLE,
                onSelectMode = viewModel::selectMode
            )

            // Stark Monochrome Chronograph Dial
            ChronographDial(
                snapshot = timer,
                onCustomizeClick = { showIntervalDialog = true }
            )

            // Primary Controls
            TimerActionRow(
                snapshot = timer,
                onStart = viewModel::startFocus,
                onPause = viewModel::pauseFocus,
                onResume = viewModel::resumeFocus,
                onFinishAndSave = viewModel::finishAndSave,
                onReset = viewModel::resetTimer,
                onSkipBreak = viewModel::skipBreak
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Subject Tag Picker
            SubjectSelectorSection(
                selectedSubject = prefs.selectedSubjectTag,
                onSelectSubject = viewModel::selectSubject,
                onAddCustomClick = { showCustomTagDialog = true }
            )

            // Strict App Shield Toggle Card
            StrictShieldToggleCard(
                enabled = prefs.strictShieldEnabled,
                whitelistedCount = prefs.whitelistedPackages.size,
                isCurrentlyBlocking = timer.isBlockingEnforced,
                onToggle = viewModel::toggleStrictShield
            )

            Spacer(modifier = Modifier.height(10.dp))
        }
    }

    if (showIntervalDialog) {
        PomodoroIntervalsDialog(
            focusMinutes = prefs.pomodoroFocusMinutes,
            shortBreakMinutes = prefs.pomodoroShortBreakMinutes,
            longBreakMinutes = prefs.pomodoroLongBreakMinutes,
            onDismiss = { showIntervalDialog = false },
            onSave = { focus, shortBrk, longBrk ->
                viewModel.updatePomodoroDurations(focus, shortBrk, longBrk)
                showIntervalDialog = false
            }
        )
    }

    if (showCustomTagDialog) {
        CustomSubjectDialog(
            onDismiss = { showCustomTagDialog = false },
            onConfirm = { newTag ->
                viewModel.selectSubject(newTag)
                showCustomTagDialog = false
            }
        )
    }
}

@Composable
private fun MinimalFocusHeader(
    shortsBlockedCount: Int,
    permissionsComplete: Boolean,
    grantedCount: Int,
    darkThemeEnabled: Boolean,
    onToggleTheme: () -> Unit,
    onSetupClick: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainer, CircleShape)
                        .padding(7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.vector_launcher_fg),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Column {
                    Text(
                        text = stringResource(R.string.app_name).uppercase(),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = if (shortsBlockedCount > 0) {
                            "$shortsBlockedCount off-topic feeds filtered"
                        } else {
                            "Minimal focus • Zero noise"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(
                onClick = onToggleTheme,
                modifier = Modifier.testTag("theme_toggle_button")
            ) {
                Icon(
                    imageVector = if (darkThemeEnabled) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    contentDescription = "Toggle monochrome theme",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        AnimatedVisibility(visible = !permissionsComplete) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .clickable(onClick = onSetupClick)
                    .testTag("permissions_banner_cta"),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = MaterialTheme.shapes.small
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Permissions: $grantedCount/4 active",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Configure →",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ModeSelectorPill(
    selectedMode: TimerMode,
    enabled: Boolean,
    onSelectMode: (TimerMode) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TimerMode.entries.forEach { mode ->
                val isSelected = mode == selectedMode
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    label = "modePillBg"
                )
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    label = "modePillFg"
                )
                val testTag = if (mode == TimerMode.POMODORO) "mode_pomodoro_tab" else "mode_stopwatch_tab"

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(bgColor)
                        .clickable(enabled = enabled) { onSelectMode(mode) }
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                        .testTag(testTag),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (mode == TimerMode.POMODORO) Icons.Rounded.HourglassTop else Icons.Rounded.Timer,
                            contentDescription = null,
                            tint = textColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = mode.displayName,
                            style = MaterialTheme.typography.labelLarge,
                            color = textColor
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChronographDial(
    snapshot: FocusTimerSnapshot,
    onCustomizeClick: () -> Unit
) {
    val activeInk = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val tickColor = MaterialTheme.colorScheme.outline

    val animatedProgress by animateFloatAsState(
        targetValue = snapshot.progressFraction,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "timerArcProgress"
    )

    val displaySeconds = if (snapshot.mode == TimerMode.POMODORO) {
        snapshot.remainingSeconds
    } else {
        snapshot.elapsedSeconds
    }
    val formattedClock = formatClock(displaySeconds)

    Box(
        modifier = Modifier
            .size(260.dp)
            .semantics { contentDescription = "Timer display $formattedClock" },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 10.dp.toPx()
            val inset = strokeWidth / 2f + 12.dp.toPx()
            val diameter = size.minDimension - inset * 2f
            val topLeft = Offset(inset, inset)
            val arcSize = Size(diameter, diameter)

            // Crisp monochrome tick marks
            val tickRadiusOuter = size.minDimension / 2f - 2.dp.toPx()
            val tickRadiusInner = tickRadiusOuter - 4.dp.toPx()
            for (i in 0 until 60) {
                val angleRad = (i * 6.0 - 90.0) * PI / 180.0
                val isMajor = i % 5 == 0
                val rIn = if (isMajor) tickRadiusInner - 3.dp.toPx() else tickRadiusInner
                val start = Offset(
                    x = center.x + (rIn * cos(angleRad)).toFloat(),
                    y = center.y + (rIn * sin(angleRad)).toFloat()
                )
                val end = Offset(
                    x = center.x + (tickRadiusOuter * cos(angleRad)).toFloat(),
                    y = center.y + (tickRadiusOuter * sin(angleRad)).toFloat()
                )
                drawLine(
                    color = if (isMajor) activeInk.copy(alpha = 0.6f) else tickColor,
                    start = start,
                    end = end,
                    strokeWidth = if (isMajor) 1.5.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Track ring
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )

            // Crisp white progress arc
            if (animatedProgress > 0.002f) {
                drawArc(
                    color = activeInk,
                    startAngle = -90f,
                    sweepAngle = 360f * animatedProgress,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Text(
                    text = if (snapshot.mode == TimerMode.STOPWATCH) {
                        stringResource(R.string.phase_stopwatch).uppercase()
                    } else {
                        snapshot.phase.displayName.uppercase()
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }

            Text(
                text = formattedClock,
                style = MaterialTheme.typography.displayLarge.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.testTag("timer_clock_text")
            )

            if (snapshot.mode == TimerMode.POMODORO) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val cyclePos = snapshot.completedPomodorosInCycle % 4
                    repeat(4) { index ->
                        val filled = index < cyclePos
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (filled) activeInk else MaterialTheme.colorScheme.surfaceContainerHigh
                                )
                        )
                    }
                    if (snapshot.runState == TimerRunState.IDLE) {
                        Spacer(modifier = Modifier.width(4.dp))
                        IconButton(
                            onClick = onCustomizeClick,
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("customize_intervals_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Customize intervals",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = snapshot.subjectTag,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun TimerActionRow(
    snapshot: FocusTimerSnapshot,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onFinishAndSave: () -> Unit,
    onReset: () -> Unit,
    onSkipBreak: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        when (snapshot.runState) {
            TimerRunState.IDLE -> {
                Button(
                    onClick = onStart,
                    modifier = Modifier
                        .height(52.dp)
                        .widthIn(min = 188.dp)
                        .testTag("start_timer_button"),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (snapshot.mode == TimerMode.POMODORO && snapshot.phase != PomodoroPhase.FOCUS) {
                            "Start ${snapshot.phase.displayName}"
                        } else {
                            stringResource(R.string.action_start)
                        },
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                if (snapshot.mode == TimerMode.POMODORO && snapshot.phase != PomodoroPhase.FOCUS) {
                    OutlinedButton(
                        onClick = onSkipBreak,
                        modifier = Modifier
                            .height(52.dp)
                            .testTag("skip_break_button"),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_skip_break))
                    }
                }
            }

            TimerRunState.RUNNING -> {
                Button(
                    onClick = onPause,
                    modifier = Modifier
                        .height(52.dp)
                        .weight(1f)
                        .testTag("pause_timer_button"),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Rounded.Pause, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_pause))
                }

                OutlinedButton(
                    onClick = onFinishAndSave,
                    modifier = Modifier
                        .height(52.dp)
                        .weight(1f)
                        .testTag("finish_save_button"),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_stop_save))
                }
            }

            TimerRunState.PAUSED -> {
                Button(
                    onClick = onResume,
                    modifier = Modifier
                        .height(52.dp)
                        .weight(1f)
                        .testTag("resume_timer_button"),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_resume))
                }

                OutlinedButton(
                    onClick = onFinishAndSave,
                    modifier = Modifier
                        .height(52.dp)
                        .weight(1f)
                        .testTag("finish_save_paused_button"),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Save")
                }

                IconButton(
                    onClick = onReset,
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("reset_timer_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.action_reset)
                    )
                }
            }
        }
    }
}

@Composable
private fun SubjectSelectorSection(
    selectedSubject: String,
    onSelectSubject: (String) -> Unit,
    onAddCustomClick: () -> Unit
) {
    val subjects = remember(selectedSubject) {
        if (selectedSubject in DEFAULT_SUBJECTS) DEFAULT_SUBJECTS else listOf(selectedSubject) + DEFAULT_SUBJECTS
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(R.string.label_subject_tag),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(end = 8.dp)
        ) {
            items(subjects, key = { it }) { tag ->
                val selected = tag == selectedSubject
                FilterChip(
                    selected = selected,
                    onClick = { onSelectSubject(tag) },
                    label = { Text(tag) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = MaterialTheme.colorScheme.outline,
                        selectedBorderColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.testTag("subject_chip_${tag.lowercase().replace(" ", "_")}")
                )
            }
            item {
                FilterChip(
                    selected = false,
                    onClick = onAddCustomClick,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Custom subject",
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("Custom") },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = false,
                        borderColor = MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier.testTag("subject_chip_custom")
                )
            }
        }
    }
}

@Composable
private fun StrictShieldToggleCard(
    enabled: Boolean,
    whitelistedCount: Int,
    isCurrentlyBlocking: Boolean,
    onToggle: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(
            width = 1.dp,
            color = if (isCurrentlyBlocking) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = null,
                tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.label_strict_shield),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (enabled) {
                        "$whitelistedCount study apps allowed"
                    } else {
                        "Inactive during focus"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.testTag("strict_shield_switch")
            )
        }
    }
}

@Composable
private fun PomodoroIntervalsDialog(
    focusMinutes: Int,
    shortBreakMinutes: Int,
    longBreakMinutes: Int,
    onDismiss: () -> Unit,
    onSave: (Int, Int, Int) -> Unit
) {
    var focusSlider by remember { mutableFloatStateOf(focusMinutes.toFloat()) }
    var shortSlider by remember { mutableFloatStateOf(shortBreakMinutes.toFloat()) }
    var longSlider by remember { mutableFloatStateOf(longBreakMinutes.toFloat()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = { Text("Pomodoro Intervals") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                IntervalSliderItem(
                    label = "Focus",
                    valueMinutes = focusSlider.roundToInt(),
                    valueRange = 5f..90f,
                    value = focusSlider,
                    onValueChange = { focusSlider = it }
                )
                IntervalSliderItem(
                    label = "Short Break",
                    valueMinutes = shortSlider.roundToInt(),
                    valueRange = 1f..20f,
                    value = shortSlider,
                    onValueChange = { shortSlider = it }
                )
                IntervalSliderItem(
                    label = "Long Break (every 4)",
                    valueMinutes = longSlider.roundToInt(),
                    valueRange = 5f..45f,
                    value = longSlider,
                    onValueChange = { longSlider = it }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        focusSlider.roundToInt(),
                        shortSlider.roundToInt(),
                        longSlider.roundToInt()
                    )
                },
                modifier = Modifier.testTag("save_intervals_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun IntervalSliderItem(
    label: String,
    valueMinutes: Int,
    valueRange: ClosedFloatingPointRange<Float>,
    value: Float,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(
                "$valueMinutes min",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary
            )
        )
    }
}

@Composable
private fun CustomSubjectDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var input by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = { Text("Custom Study Tag") },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { if (it.length <= 24) input = it },
                singleLine = true,
                placeholder = { Text("e.g., Linear Algebra") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("custom_subject_input")
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = input.trim()
                    if (trimmed.isNotEmpty()) onConfirm(trimmed)
                },
                enabled = input.isNotBlank(),
                modifier = Modifier.testTag("confirm_custom_subject_button")
            ) {
                Text("Set Tag")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

fun formatClock(totalSeconds: Long): String {
    val hours = totalSeconds / 3600L
    val mins = (totalSeconds % 3600L) / 60L
    val secs = totalSeconds % 60L
    return if (hours > 0L) {
        String.format("%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format("%02d:%02d", mins, secs)
    }
}

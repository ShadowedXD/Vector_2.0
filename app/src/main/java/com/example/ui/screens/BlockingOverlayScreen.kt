package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.FocusTimerSnapshot
import com.example.domain.model.TimerMode
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.delay

private val STUDY_QUOTES = listOf(
    "You do not rise to the level of your goals. You fall to the level of your systems.",
    "Starve your distractions, feed your focus.",
    "One uninterrupted hour beats four fragmented ones.",
    "Every time you resist an impulse, your attention grows stronger."
)

@Composable
fun BlockingOverlayScreen(
    blockedAppName: String,
    snapshot: FocusTimerSnapshot,
    onReturnToStudy: () -> Unit,
    onGrantTemporaryPass: () -> Unit,
    onEndSessionEarly: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler {
        onReturnToStudy()
    }

    val quote = remember(blockedAppName) {
        STUDY_QUOTES[kotlin.math.abs(blockedAppName.hashCode()) % STUDY_QUOTES.size]
    }
    val requiredPhrase = stringResource(R.string.overlay_friction_phrase)

    var showFrictionPanel by remember { mutableStateOf(false) }
    var countdownSeconds by remember { mutableIntStateOf(10) }
    var typedPhrase by remember { mutableStateOf("") }

    LaunchedEffect(showFrictionPanel) {
        if (showFrictionPanel) {
            countdownSeconds = 10
            while (countdownSeconds > 0) {
                delay(1_000L)
                countdownSeconds--
            }
        }
    }

    val isFrictionCleared = countdownSeconds == 0 ||
        typedPhrase.trim().equals(requiredPhrase, ignoreCase = true)

    val displaySeconds = if (snapshot.mode == TimerMode.POMODORO) {
        snapshot.remainingSeconds
    } else {
        snapshot.elapsedSeconds
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            MonochromeShieldEmblem(modifier = Modifier.size(88.dp))

            Spacer(modifier = Modifier.height(22.dp))

            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Text(
                    text = "$blockedAppName is paused",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = stringResource(R.string.overlay_blocked_title),
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = if (snapshot.mode == TimerMode.POMODORO) {
                    "${formatClock(displaySeconds)} left • ${snapshot.subjectTag}"
                } else {
                    "${formatClock(displaySeconds)} elapsed • ${snapshot.subjectTag}"
                },
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("overlay_remaining_time")
            )

            Spacer(modifier = Modifier.height(20.dp))

            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Text(
                    text = "“$quote”",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(18.dp)
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            Button(
                onClick = onReturnToStudy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("overlay_return_study_button"),
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(Icons.Rounded.ArrowBack, contentDescription = null)
                Spacer(modifier = Modifier.size(8.dp))
                Text(stringResource(R.string.overlay_return_study))
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (!showFrictionPanel) {
                TextButton(
                    onClick = { showFrictionPanel = true },
                    modifier = Modifier.testTag("overlay_emergency_exit_button")
                ) {
                    Text(
                        text = stringResource(R.string.overlay_emergency_exit),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            AnimatedVisibility(visible = showFrictionPanel) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.overlay_friction_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.HourglassEmpty,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (countdownSeconds > 0) {
                                    "Wait $countdownSeconds seconds, or type the phrase below:"
                                } else {
                                    "Mindful cooldown complete. Choose intentionally."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Text(
                            text = requiredPhrase,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )

                        OutlinedTextField(
                            value = typedPhrase,
                            onValueChange = { typedPhrase = it },
                            singleLine = true,
                            placeholder = { Text("Type phrase to unlock immediately") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("overlay_friction_input")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onGrantTemporaryPass,
                                enabled = isFrictionCleared,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("overlay_2min_pass_button"),
                                shape = RoundedCornerShape(50)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LockOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text("2-Min Pass")
                            }

                            Button(
                                onClick = onEndSessionEarly,
                                enabled = isFrictionCleared,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("overlay_end_session_button"),
                                shape = RoundedCornerShape(50)
                            ) {
                                Text("End Session")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonochromeShieldEmblem(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .border(
                width = 1.5.dp,
                color = MaterialTheme.colorScheme.outline,
                shape = CircleShape
            )
            .background(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = CircleShape
            )
            .padding(18.dp),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.vector_launcher_fg),
            contentDescription = "Vector logo",
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary),
            modifier = Modifier.fillMaxSize()
        )
    }
}

package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ui.navigation.AnchorAppShell
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.signOutUser
import com.example.ui.theme.AnchorTheme
import com.example.ui.viewmodel.CloudSyncEntryPoint
import com.example.ui.viewmodel.CloudSyncViewModel
import com.example.ui.viewmodel.FocusViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        trySend(firebaseAuth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            AnchorAppRoot()
        }
    }
}

@Composable
private fun AnchorAppRoot(auth: FirebaseAuth = Firebase.auth) {
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AnchorTheme(darkTheme = true) {
            AuthScreen(onAuthSuccess = {})
        }
    } else {
        val uid = user.uid
        key(uid) {
            AuthenticatedAnchorContent(
                currentUserId = uid,
                userEmail = user.email
            )
        }
    }
}

@Composable
private fun AuthenticatedAnchorContent(
    currentUserId: String,
    userEmail: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val cloudSyncViewModel: CloudSyncViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val entryPoint = EntryPointAccessors.fromApplication(app, CloudSyncEntryPoint::class.java)
                CloudSyncViewModel(
                    currentUserId = currentUserId,
                    cloudSyncRepository = entryPoint.cloudSyncRepository(),
                    preferencesRepository = entryPoint.preferencesRepository(),
                    studySessionRepository = entryPoint.studySessionRepository(),
                    focusSessionManager = entryPoint.focusSessionManager()
                )
            }
        }
    )

    val focusViewModel: FocusViewModel = hiltViewModel()
    val focusUiState by focusViewModel.uiState.collectAsStateWithLifecycle()
    val syncState by cloudSyncViewModel.syncState.collectAsStateWithLifecycle()

    AnchorTheme(darkTheme = focusUiState.preferences.darkThemeEnabled) {
        AnchorAppShell(
            focusViewModel = focusViewModel,
            cloudSyncState = syncState,
            userEmail = userEmail,
            onSignOut = {
                signOutUser(
                    credentialManager = credentialManager,
                    scope = scope
                )
            }
        )
    }
}

package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ChildRepository
import com.example.data.ShareRepository
import com.example.data.UserRepository
import com.example.security.AuthManager
import com.example.ui.auth.EmailVerificationStatusScreen
import com.example.ui.auth.UnauthenticatedAuthScreen
import com.example.ui.navigation.MainScaffold
import com.example.ui.theme.PediVaultTheme
import com.example.data.PlaceholderAiRepository
import com.example.viewmodel.AiAssistantViewModel
import com.example.viewmodel.AuthViewModel
import com.example.viewmodel.ChildrenViewModel
import com.example.viewmodel.ShareViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    private var isSessionCheckComplete by mutableStateOf(false)
    private var initialAuthListener: FirebaseAuth.AuthStateListener? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)

        // Hold splash screen until Firebase Authentication completes its initial session check.
        splashScreen.setKeepOnScreenCondition { !isSessionCheckComplete }

        val auth = Firebase.auth
        val listener = FirebaseAuth.AuthStateListener {
            if (!isSessionCheckComplete) {
                isSessionCheckComplete = true
                initialAuthListener?.let { auth.removeAuthStateListener(it) }
                initialAuthListener = null
            }
        }
        initialAuthListener = listener
        auth.addAuthStateListener(listener)

        enableEdgeToEdge()
        setContent {
            PediVaultTheme {
                if (isSessionCheckComplete) {
                    PediVaultAppRoot()
                }
            }
        }
    }

    override fun onDestroy() {
        initialAuthListener?.let { Firebase.auth.removeAuthStateListener(it) }
        initialAuthListener = null
        super.onDestroy()
    }
}

@Composable
fun PediVaultAppRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val authViewModel: AuthViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                AuthViewModel(userRepository = UserRepository(db))
            }
        }
    )

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            val user = auth.currentUser
            currentUser = user
            if (user != null) {
                authViewModel.onSignedIn()
            } else {
                authViewModel.onSignedOut()
            }
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    // Attempt silent Credential Manager auto sign-in once on cold start if signed out.
    LaunchedEffect(Unit) {
        if (Firebase.auth.currentUser == null) {
            AuthManager.attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                scope = scope,
                onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                onUnauthenticated = {},
            )
        }
    }

    val authUiState by authViewModel.uiState.collectAsStateWithLifecycle()
    val activeUser = currentUser

    if (activeUser == null) {
        UnauthenticatedAuthScreen(
            uiState = authUiState,
            onSelectMode = authViewModel::selectMode,
            onSelectRole = authViewModel::selectRole,
            onSetBusy = authViewModel::setBusy,
            onAuthSuccess = {
                currentUser = Firebase.auth.currentUser
                authViewModel.onSignedIn()
            },
            onAuthError = authViewModel::showError,
        )
    } else {
        val uid = activeUser.uid
        if (!authUiState.hasPassedVerificationGate) {
            EmailVerificationStatusScreen(
                uiState = authUiState,
                onRefreshStatus = authViewModel::refreshEmailVerificationStatus,
                onResendEmail = authViewModel::sendVerificationEmail,
                onContinue = authViewModel::continueFromVerification,
                onSecureLogout = {
                    AuthManager.signOut(
                        credentialManager = credentialManager,
                        scope = scope,
                        onSignOutComplete = { authViewModel.onSignedOut() },
                    )
                },
            )
        } else {
            // Key composition and ViewModel strictly by UID so switching accounts tears down listeners cleanly.
            key(uid) {
                val childrenViewModel: ChildrenViewModel = viewModel(
                    key = uid,
                    factory = viewModelFactory {
                        initializer {
                            val app = checkNotNull(this[APPLICATION_KEY]) {
                                "APPLICATION_KEY missing from CreationExtras"
                            }
                            val databaseId = app.getString(R.string.firestore_database_id)
                            val db = FirebaseFirestore.getInstance(databaseId)
                            ChildrenViewModel(
                                childRepository = ChildRepository(db),
                                userRepository = UserRepository(db),
                                currentUserId = uid,
                            )
                        }
                    }
                )
                val shareViewModel: ShareViewModel = viewModel(
                    key = "${uid}_share",
                    factory = viewModelFactory {
                        initializer {
                            val app = checkNotNull(this[APPLICATION_KEY]) {
                                "APPLICATION_KEY missing from CreationExtras"
                            }
                            val databaseId = app.getString(R.string.firestore_database_id)
                            val db = FirebaseFirestore.getInstance(databaseId)
                            ShareViewModel(shareRepository = ShareRepository(db))
                        }
                    }
                )
                val aiAssistantViewModel: AiAssistantViewModel = viewModel(
                    key = "${uid}_ai",
                    factory = viewModelFactory {
                        initializer {
                            AiAssistantViewModel(aiRepository = PlaceholderAiRepository())
                        }
                    }
                )
                MainScaffold(
                    currentUserId = uid,
                    childrenViewModel = childrenViewModel,
                    shareViewModel = shareViewModel,
                    aiAssistantViewModel = aiAssistantViewModel,
                    fallbackRole = authUiState.selectedRole,
                    isEmailVerified = authUiState.isEmailVerified,
                    onOpenVerificationStatus = authViewModel::openVerificationStatusScreen,
                    onSecureLogout = {
                        AuthManager.signOut(
                            credentialManager = credentialManager,
                            scope = scope,
                            onSignOutComplete = { authViewModel.onSignedOut() },
                        )
                    },
                )
            }
        }
    }
}

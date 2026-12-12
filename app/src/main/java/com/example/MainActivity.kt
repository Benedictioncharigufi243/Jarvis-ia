package com.example

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ai.JarvisAiRepository
import com.example.data.firebase.JarvisFirestoreRepository
import com.example.data.firebase.authStateFlow
import com.example.data.prefs.JarvisPreferences
import com.example.security.configureAppCheck
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.JarvisAppShell
import com.example.ui.theme.JarvisTheme
import com.example.ui.viewmodel.JarvisViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)

        setContent {
            JarvisTheme {
                AppRoot()
            }
        }
    }
}

@Composable
private fun AppRoot() {
    val context = LocalContext.current
    val user by Firebase.auth.authStateFlow().collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)
    var isGuestSession by remember { mutableStateOf(false) }

    val currentUser = user
    when {
        currentUser != null -> {
            key(currentUser.uid) {
                val app = context.applicationContext as Application
                val jarvisViewModel: JarvisViewModel = viewModel(
                    key = currentUser.uid,
                    factory = viewModelFactory {
                        initializer {
                            val dbId = app.getString(R.string.firestore_database_id)
                            val firestore = FirebaseFirestore.getInstance(dbId)
                            JarvisViewModel(
                                currentUserId = currentUser.uid,
                                firebaseUser = currentUser,
                                firestoreRepository = JarvisFirestoreRepository(db = firestore),
                                aiRepository = JarvisAiRepository(),
                                preferences = JarvisPreferences(app),
                                appContext = app,
                            )
                        }
                    },
                )
                JarvisAppShell(
                    user = currentUser,
                    viewModel = jarvisViewModel,
                    onExitGuestMode = {},
                )
            }
        }
        isGuestSession -> {
            key("guest_session") {
                val app = context.applicationContext as Application
                val guestViewModel: JarvisViewModel = viewModel(
                    key = "guest_session",
                    factory = viewModelFactory {
                        initializer {
                            JarvisViewModel(
                                currentUserId = null,
                                firebaseUser = null,
                                firestoreRepository = null,
                                aiRepository = JarvisAiRepository(),
                                preferences = JarvisPreferences(app),
                                appContext = app,
                            )
                        }
                    },
                )
                JarvisAppShell(
                    user = null,
                    viewModel = guestViewModel,
                    onExitGuestMode = { isGuestSession = false },
                )
            }
        }
        else -> {
            AuthScreen(
                onAuthSuccess = { isGuestSession = false },
                onGuestContinue = { isGuestSession = true },
            )
        }
    }
}

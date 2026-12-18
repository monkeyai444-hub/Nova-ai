package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.ThemePreferences
import com.example.core.configureAppCheck
import com.example.data.repository.AiRepository
import com.example.data.repository.ChatRepository
import com.example.data.repository.authStateFlow
import com.example.data.repository.signOut
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatViewModel
import com.example.ui.screens.MainChatApp
import com.example.ui.theme.NovaChatTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI, ViewModels, or Firebase ops
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            NovaChatRoot()
        }
    }
}

@Composable
private fun NovaChatRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val themePreferences = remember(context) { ThemePreferences(context.applicationContext) }
    val isDarkTheme by themePreferences.darkModeFlow.collectAsStateWithLifecycle(initialValue = true)
    val currentUser by remember { Firebase.auth.authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    NovaChatTheme(darkTheme = isDarkTheme) {
        val user = currentUser
        if (user == null) {
            AuthScreen(
                isDarkTheme = isDarkTheme,
                onToggleTheme = {
                    scope.launch { themePreferences.setDarkMode(!isDarkTheme) }
                },
                onAuthSuccess = {}
            )
        } else {
            val uid = user.uid
            val email = user.email.orEmpty()
            val initials = remember(user.displayName, email) {
                val source = user.displayName?.takeIf { it.isNotBlank() } ?: email.substringBefore("@")
                val parts = source.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
                when {
                    parts.size >= 2 -> "${parts[0].first().uppercaseChar()}${parts[1].first().uppercaseChar()}"
                    parts.isNotEmpty() -> parts[0].take(2).uppercase()
                    else -> "NC"
                }
            }
            val credentialManager = remember(context) { CredentialManager.create(context) }

            key(uid) {
                val chatViewModel: ChatViewModel = viewModel(
                    key = uid,
                    factory = viewModelFactory {
                        initializer {
                            val app = checkNotNull(this[APPLICATION_KEY]) {
                                "APPLICATION_KEY missing from CreationExtras"
                            }
                            val databaseId = app.getString(R.string.firestore_database_id)
                            val db = FirebaseFirestore.getInstance(databaseId)
                            ChatViewModel(
                                chatRepository = ChatRepository(db),
                                aiRepository = AiRepository(),
                                themePreferences = ThemePreferences(app),
                                currentUserId = uid,
                                currentUser = Firebase.auth.currentUser
                            )
                        }
                    }
                )

                MainChatApp(
                    viewModel = chatViewModel,
                    userEmail = email,
                    userInitials = initials,
                    isDarkTheme = isDarkTheme,
                    onSignOut = {
                        signOut(
                            credentialManager = credentialManager,
                            scope = scope
                        )
                    }
                )
            }
        }
    }
}

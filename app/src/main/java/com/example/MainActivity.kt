package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.outlined.DashboardCustomize
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.appcheck.configureAppCheck
import com.example.core.auth.authStateFlow
import com.example.data.repository.AetherRepository
import com.example.service.SamBackgroundWakeService
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ControlCenterScreen
import com.example.ui.screens.ProfileSettingsScreen
import com.example.ui.screens.VisionStudioScreen
import com.example.ui.screens.VoiceHubScreen
import com.example.ui.theme.AetherTheme
import com.example.ui.viewmodel.AetherViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    private val autoListenTrigger = MutableStateFlow(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or Firebase calls
        configureAppCheck(this, intent)

        applyLockScreenFlags(enabled = true)
        handleIncomingAssistIntent(intent)

        enableEdgeToEdge()

        setContent {
            val triggerCount by autoListenTrigger.collectAsStateWithLifecycle()
            AetherRootApp(
                autoListenTrigger = triggerCount,
                onLockScreenPreferenceChanged = { enabled -> applyLockScreenFlags(enabled) }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingAssistIntent(intent)
    }

    private fun handleIncomingAssistIntent(incoming: Intent?) {
        if (incoming == null) return
        val shouldListen = incoming.getBooleanExtra(SamBackgroundWakeService.EXTRA_AUTO_LISTEN, false) ||
            incoming.action == Intent.ACTION_ASSIST ||
            incoming.action == Intent.ACTION_VOICE_COMMAND
        if (shouldListen) {
            autoListenTrigger.value += 1
            incoming.removeExtra(SamBackgroundWakeService.EXTRA_AUTO_LISTEN)
        }
    }

    private fun applyLockScreenFlags(enabled: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(enabled)
            setTurnScreenOn(enabled)
        } else {
            @Suppress("DEPRECATION")
            val flags = WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            if (enabled) {
                window.addFlags(flags)
            } else {
                window.clearFlags(flags)
            }
        }
    }
}

private data class NavDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val AetherDestinations = listOf(
    NavDestination("voice_hub", "Sam", Icons.Filled.GraphicEq, Icons.Outlined.GraphicEq),
    NavDestination("control_center", "Controls", Icons.Filled.DashboardCustomize, Icons.Outlined.DashboardCustomize),
    NavDestination("vision_studio", "Vision", Icons.Filled.Visibility, Icons.Outlined.Visibility),
    NavDestination("profile_settings", "Profile", Icons.Filled.Person, Icons.Outlined.Person)
)

@Composable
private fun AetherRootApp(
    autoListenTrigger: Int,
    onLockScreenPreferenceChanged: (Boolean) -> Unit
) {
    val auth = Firebase.auth
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)

    val user = currentUser
    if (user == null) {
        AetherTheme(darkThemeMode = "dark") {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                AuthScreen(onAuthSuccess = {})
            }
        }
    } else {
        key(user.uid) {
            AuthenticatedAetherShell(
                currentUserId = user.uid,
                autoListenTrigger = autoListenTrigger,
                onLockScreenPreferenceChanged = onLockScreenPreferenceChanged
            )
        }
    }
}

@Composable
private fun AuthenticatedAetherShell(
    currentUserId: String,
    autoListenTrigger: Int,
    onLockScreenPreferenceChanged: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val viewModel: AetherViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                AetherViewModel(
                    appContext = app,
                    repository = AetherRepository(db),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val lockScreenEnabled by viewModel.lockScreenEnabled.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(lockScreenEnabled) {
        onLockScreenPreferenceChanged(lockScreenEnabled)
    }

    LaunchedEffect(autoListenTrigger) {
        if (autoListenTrigger > 0) {
            selectedTab = 0
            val hasMic = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasMic) {
                viewModel.startVoiceListening()
            }
        }
    }

    // Return to primary Voice Hub on system Back press from secondary tabs
    BackHandler(enabled = selectedTab != 0) {
        selectedTab = 0
    }

    AetherTheme(darkThemeMode = profile.darkThemeMode) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavigationRail = maxWidth >= 700.dp

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    if (!useNavigationRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            AetherDestinations.forEachIndexed { index, dest ->
                                val selected = selectedTab == index
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { selectedTab = index },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label
                                        )
                                    },
                                    label = { Text(dest.label) },
                                    modifier = Modifier.testTag("nav_${dest.route}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useNavigationRail) {
                        NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                            AetherDestinations.forEachIndexed { index, dest ->
                                val selected = selectedTab == index
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { selectedTab = index },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label
                                        )
                                    },
                                    label = { Text(dest.label) },
                                    modifier = Modifier.testTag("nav_${dest.route}")
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        when (selectedTab) {
                            0 -> VoiceHubScreen(viewModel)
                            1 -> ControlCenterScreen(viewModel)
                            2 -> VisionStudioScreen(viewModel)
                            else -> ProfileSettingsScreen(viewModel)
                        }
                    }
                }
            }
        }
    }
}

package com.example.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.security.AppSecurityManager
import com.example.ui.screens.CameraScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VaultScreen
import com.example.ui.screens.onboarding.OnboardingScreen
import com.example.ui.viewmodel.CameraViewModel
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.viewmodel.SettingsViewModel
import com.example.ui.viewmodel.VaultViewModel

enum class ScreenDestination(@StringRes val labelRes: Int, val icon: ImageVector) {
    DASHBOARD(R.string.dash_nav_home, Icons.Filled.Home),
    CAMERA(R.string.dash_nav_camera, Icons.Filled.Videocam),
    VAULT(R.string.dash_nav_vault, Icons.Filled.Lock),
    SETTINGS(R.string.dash_nav_settings, Icons.Filled.Settings)
}

@Composable
fun AppNavigation(
    mainViewModel: MainViewModel,
    cameraViewModel: CameraViewModel,
    vaultViewModel: VaultViewModel,
    settingsViewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val currentScreen by mainViewModel.currentScreen.collectAsStateWithLifecycle()
    val onboardingStep by mainViewModel.onboardingStep.collectAsStateWithLifecycle()
    val isDecoyMode by AppSecurityManager.isDecoyMode.collectAsStateWithLifecycle()

    // Belt and braces: also reset the vault session when this host lifecycle stops.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                AppSecurityManager.onAppBackgrounded()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // The setup wizard never appears in a decoy session: it would expose and change protection settings.
    val step = onboardingStep
    if (step != null && !isDecoyMode) {
        OnboardingScreen(
            step = step,
            mainViewModel = mainViewModel,
            settingsViewModel = settingsViewModel,
            modifier = modifier
        )
        return
    }

    // If not on Dashboard, intercept back button to return to Dashboard
    if (currentScreen != ScreenDestination.DASHBOARD) {
        BackHandler {
            mainViewModel.selectScreen(ScreenDestination.DASHBOARD)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp
            ) {
                ScreenDestination.entries.forEach { screen ->
                    val isSelected = currentScreen == screen
                    var isFocused by remember { mutableStateOf(false) }
                    NavigationBarItem(
                        selected = isSelected,
                        onClick = {
                            if (screen != ScreenDestination.VAULT && currentScreen == ScreenDestination.VAULT) {
                                AppSecurityManager.setVaultSessionUnlocked(false)
                            }
                            mainViewModel.selectScreen(screen)
                        },
                        // Decorative: the label below already names the item.
                        icon = { Icon(imageVector = screen.icon, contentDescription = null) },
                        label = {
                            Text(
                                text = stringResource(screen.labelRes),
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primary,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier
                            .onFocusChanged { isFocused = it.hasFocus }
                            .border(
                                width = 2.dp,
                                color = if (isFocused) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                shape = MaterialTheme.shapes.small
                            )
                            .testTag("nav_item_${screen.name.lowercase()}")
                    )
                }
            }
        }
    ) { innerPadding ->
        when (currentScreen) {
            ScreenDestination.DASHBOARD -> DashboardScreen(
                viewModel = mainViewModel,
                onNavigateToCamera = { mainViewModel.selectScreen(ScreenDestination.CAMERA) },
                onNavigateToVault = { mainViewModel.selectScreen(ScreenDestination.VAULT) },
                modifier = Modifier.padding(innerPadding)
            )
            ScreenDestination.CAMERA -> CameraScreen(
                viewModel = cameraViewModel,
                modifier = Modifier.padding(innerPadding)
            )
            ScreenDestination.VAULT -> {
                val settings by mainViewModel.userSettings.collectAsStateWithLifecycle()
                // S6: the vault-only unlock lives in AppSecurityManager so it is reset whenever the app
                // goes to the background (MainActivity.onStop -> AppSecurityManager.onAppBackgrounded()).
                val isVaultUnlockedSession by AppSecurityManager.isVaultSessionUnlocked.collectAsStateWithLifecycle()
                if (settings.appLockEnabled && settings.lockVaultOnly && (settings.pinCodeHash.isNotBlank() || settings.biometricUnlockEnabled) && !isVaultUnlockedSession) {
                    com.example.ui.screens.AppLockScreen(
                        userSettings = settings,
                        onUnlockSuccess = { AppSecurityManager.setVaultSessionUnlocked(true) },
                        modifier = Modifier.padding(innerPadding)
                    )
                } else {
                    VaultScreen(
                        viewModel = vaultViewModel,
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
            ScreenDestination.SETTINGS -> SettingsScreen(
                viewModel = settingsViewModel,
                modifier = Modifier.padding(innerPadding),
                onRunSetupAgain = { mainViewModel.showOnboardingStep(0) }
            )
        }
    }
}

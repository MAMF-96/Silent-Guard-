package com.example.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.security.AppSecurityManager
import com.example.ui.screens.CameraScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VaultScreen
import com.example.ui.theme.LocalCustomTheme
import com.example.ui.viewmodel.CameraViewModel
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.viewmodel.SettingsViewModel
import com.example.ui.viewmodel.VaultViewModel

enum class ScreenDestination(val label: String, val icon: ImageVector) {
    DASHBOARD("Guard", Icons.Filled.Shield),
    CAMERA("Lens", Icons.Filled.Videocam),
    VAULT("Vault", Icons.Filled.Lock),
    SETTINGS("Config", Icons.Filled.Settings)
}

@Composable
fun AppNavigation(
    mainViewModel: MainViewModel,
    cameraViewModel: CameraViewModel,
    vaultViewModel: VaultViewModel,
    settingsViewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val theme = LocalCustomTheme.current
    val currentScreen by mainViewModel.currentScreen.collectAsState()

    // If not on Dashboard, intercept back button to return to Dashboard
    if (currentScreen != ScreenDestination.DASHBOARD) {
        BackHandler {
            mainViewModel.selectScreen(ScreenDestination.DASHBOARD)
        }
    }

    val settings by mainViewModel.userSettings.collectAsState()
    // S6: the vault-only unlock lives in AppSecurityManager so it is reset whenever the app goes to
    // the background (MainActivity.onStop -> AppSecurityManager.onAppBackgrounded()).
    val isVaultUnlockedSession by AppSecurityManager.isVaultSessionUnlocked.collectAsState()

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

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = theme.background,
        bottomBar = {
            NavigationBar(
                containerColor = theme.surface,
                modifier = Modifier.border(0.5.dp, theme.border),
                tonalElevation = 0.dp
            ) {
                ScreenDestination.entries.forEach { screen ->
                    val isSelected = currentScreen == screen
                    NavigationBarItem(
                        selected = isSelected,
                        onClick = {
                            if (screen != ScreenDestination.VAULT && currentScreen == ScreenDestination.VAULT) {
                                AppSecurityManager.setVaultSessionUnlocked(false)
                            }
                            mainViewModel.selectScreen(screen)
                        },
                        icon = {
                            Icon(
                                imageVector = screen.icon,
                                contentDescription = screen.label,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        label = {
                            Text(
                                text = screen.label,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = if (theme.isDark) Color(0xFF0A0E17) else Color.White,
                            selectedTextColor = theme.primary,
                            indicatorColor = theme.primary,
                            unselectedIconColor = theme.textMuted,
                            unselectedTextColor = theme.textMuted
                        ),
                        modifier = Modifier.testTag("nav_item_${screen.name.lowercase()}")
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
                modifier = Modifier.padding(innerPadding)
            )
        }
    }
}

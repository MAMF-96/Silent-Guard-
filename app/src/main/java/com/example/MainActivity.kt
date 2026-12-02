package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.data.datastore.PreferencesRepository
import com.example.domain.usecase.DeleteRecordingUseCase
import com.example.domain.usecase.GetRecordingsUseCase
import com.example.domain.usecase.StartRecordingUseCase
import com.example.domain.usecase.StopRecordingUseCase
import com.example.domain.usecase.SwitchLauncherAliasUseCase
import com.example.stealth.IconSwitchManager
import com.example.storage.StorageRepository
import com.example.ui.navigation.AppNavigation
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.CameraViewModel
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.viewmodel.SettingsViewModel
import com.example.ui.viewmodel.VaultViewModel

class MainActivity : ComponentActivity() {

    private lateinit var preferencesRepository: PreferencesRepository
    private lateinit var storageRepository: StorageRepository
    private lateinit var iconSwitchManager: IconSwitchManager

    private lateinit var startRecordingUseCase: StartRecordingUseCase
    private lateinit var stopRecordingUseCase: StopRecordingUseCase
    private lateinit var getRecordingsUseCase: GetRecordingsUseCase
    private lateinit var deleteRecordingUseCase: DeleteRecordingUseCase
    private lateinit var switchLauncherAliasUseCase: SwitchLauncherAliasUseCase

    // ViewModels are owned by the ViewModelStore (cleared properly, survive rotation).
    // The factories run lazily on first access, which happens after onCreate built the dependencies.
    private val mainViewModel: MainViewModel by viewModels {
        factoryOf {
            MainViewModel(
                context = applicationContext,
                preferencesRepository = preferencesRepository,
                storageRepository = storageRepository,
                startRecordingUseCase = startRecordingUseCase,
                stopRecordingUseCase = stopRecordingUseCase
            )
        }
    }
    private val cameraViewModel: CameraViewModel by viewModels {
        factoryOf {
            CameraViewModel(
                context = applicationContext,
                preferencesRepository = preferencesRepository,
                startRecordingUseCase = startRecordingUseCase,
                stopRecordingUseCase = stopRecordingUseCase
            )
        }
    }
    private val vaultViewModel: VaultViewModel by viewModels {
        factoryOf {
            VaultViewModel(
                storageRepository = storageRepository,
                getRecordingsUseCase = getRecordingsUseCase,
                deleteRecordingUseCase = deleteRecordingUseCase
            )
        }
    }
    private val settingsViewModel: SettingsViewModel by viewModels {
        factoryOf {
            SettingsViewModel(
                preferencesRepository = preferencesRepository,
                switchLauncherAliasUseCase = switchLauncherAliasUseCase
            )
        }
    }

    private fun factoryOf(builder: () -> ViewModel): ViewModelProvider.Factory =
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = builder() as T
        }

    // Reset in onStop so the calculator disguise returns after the app was backgrounded.
    private var calculatorDisguiseSession by mutableStateOf(true)

    private var wasInBackground = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        cameraViewModel.detectHardware()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Block screenshots, screen recording and the recents thumbnail.
        window.setFlags(
            android.view.WindowManager.LayoutParams.FLAG_SECURE,
            android.view.WindowManager.LayoutParams.FLAG_SECURE
        )
        enableEdgeToEdge()

        // Initialize core dependencies
        preferencesRepository = PreferencesRepository(applicationContext)
        storageRepository = StorageRepository(applicationContext, preferencesRepository)
        iconSwitchManager = IconSwitchManager(applicationContext, preferencesRepository)

        // Initialize Use Cases
        startRecordingUseCase = StartRecordingUseCase(applicationContext, storageRepository)
        stopRecordingUseCase = StopRecordingUseCase(applicationContext)
        getRecordingsUseCase = GetRecordingsUseCase(storageRepository)
        deleteRecordingUseCase = DeleteRecordingUseCase(storageRepository)
        switchLauncherAliasUseCase = SwitchLauncherAliasUseCase(iconSwitchManager)

        // Initialize App Security Lock
        try {
            com.example.security.AppSecurityManager.checkBiometricAvailability(this)
            com.example.security.AppSecurityManager.initLockState(applicationContext, preferencesRepository)
        } catch (e: Exception) {
            android.util.Log.w("MainActivity", "Failed to check biometric availability", e)
        }

        // Start the trigger service if enabled, then request runtime permissions
        lifecycleScope.launch {
            val settings = try {
                preferencesRepository.userSettingsFlow.first()
            } catch (e: Exception) {
                android.util.Log.w("MainActivity", "Failed to read settings", e)
                null
            }
            if (settings != null) {
                try {
                    if (settings.hardwareTriggerServiceEnabled) {
                        com.example.service.HardwareTriggerService.start(applicationContext)
                    }
                } catch (e: Exception) {
                    android.util.Log.w("MainActivity", "Failed to start hardware trigger service", e)
                }
            }

            // Proactively request runtime permissions on launch so user is never locked out
            val requiredPerms = mutableListOf(
                Manifest.permission.CAMERA,
                Manifest.permission.RECORD_AUDIO
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                requiredPerms.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            val missingPerms = requiredPerms.filter {
                ContextCompat.checkSelfPermission(this@MainActivity, it) != PackageManager.PERMISSION_GRANTED
            }
            if (missingPerms.isNotEmpty()) {
                permissionLauncher.launch(missingPerms.toTypedArray())
            }
        }

        setContent {
            val userSettings by mainViewModel.userSettings.collectAsState()
            val settingsLoaded by mainViewModel.settingsLoaded.collectAsState()
            val isLocked by com.example.security.AppSecurityManager.isLocked.collectAsState()

            MyApplicationTheme(
                themeMode = userSettings.themeMode,
                accentTheme = userSettings.accentTheme
            ) {
                if (!settingsLoaded) {
                    // Neutral surface: never flash the dashboard (or the wrong lock/disguise) before settings arrive
                    Box(modifier = Modifier.fillMaxSize().background(Color.Black))
                } else {
                    val hasPinConfigured = userSettings.pinCodeHash.isNotBlank() || com.example.security.AppSecurityManager.hasPinConfigured(applicationContext)
                    val showCalculatorDisguise = calculatorDisguiseSession && userSettings.calculatorDisguiseEnabled && hasPinConfigured

                    if (showCalculatorDisguise) {
                        com.example.ui.screens.CalculatorDisguiseScreen(
                            userSettings = userSettings,
                            onSecretUnlock = {
                                calculatorDisguiseSession = false
                                com.example.security.AppSecurityManager.unlock()
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        // Synchronous lock decision: isLocked is seeded from the fast cache in onCreate
                        val shouldShowAppLock = isLocked &&
                            com.example.security.AppSecurityManager.hasPinOrLockConfigured(applicationContext)

                        if (shouldShowAppLock) {
                            com.example.ui.screens.AppLockScreen(
                                userSettings = userSettings,
                                onUnlockSuccess = { com.example.security.AppSecurityManager.unlock() },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            AppNavigation(
                                mainViewModel = mainViewModel,
                                cameraViewModel = cameraViewModel,
                                vaultViewModel = vaultViewModel,
                                settingsViewModel = settingsViewModel,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
    }

    private var inAppShakeDetector: com.example.trigger.ShakeDetector? = null

    override fun onPause() {
        super.onPause()
        inAppShakeDetector?.stop()
        inAppShakeDetector = null
        com.example.security.AppSecurityManager.cancelAuthentication()
        try {
            val am = getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            am?.appTasks?.forEach { it.setExcludeFromRecents(true) }
        } catch (_: Exception) {}
    }

    override fun onStop() {
        super.onStop()
        com.example.security.AppSecurityManager.cancelAuthentication()
        // Only mark background if the user is not actively closing/finishing the activity
        // Bring the calculator disguise back for the next foreground session
        calculatorDisguiseSession = true
        com.example.security.AppSecurityManager.onAppBackgrounded()
        if (::storageRepository.isInitialized) {
            val repo = storageRepository
            Thread { try { repo.clearPlaintextCache() } catch (_: Exception) {} }.start()
        }
        if (!isFinishing) {
            wasInBackground = true
            if (preferencesRepository.isHardwareTriggerEnabledFast()) {
                com.example.service.HardwareTriggerService.start(applicationContext)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        mainViewModel.refreshStorage()
        com.example.security.AppSecurityManager.checkBiometricAvailability(applicationContext)
        val hasPin = mainViewModel.userSettings.value.pinCodeHash.isNotBlank() || com.example.security.AppSecurityManager.hasPinConfigured(applicationContext)
        if (wasInBackground && !isFinishing && hasPin && com.example.security.AppSecurityManager.hasPinOrLockConfigured(applicationContext)) {
            com.example.security.AppSecurityManager.lock()
        }
        wasInBackground = false

        // The background service already runs a shake detector; avoid double-firing START.
        inAppShakeDetector?.stop()
        inAppShakeDetector = null
        if (mainViewModel.userSettings.value.shakeTriggerEnabled &&
            !com.example.trigger.HardwareTriggerController.isServiceRunning.value
        ) {
            inAppShakeDetector = com.example.trigger.ShakeDetector {
                com.example.trigger.HardwareTriggerController.executeVideoTriggerAction(applicationContext, preferencesRepository)
            }.apply {
                shakeThresholdGForce = mainViewModel.userSettings.value.shakeSensitivityGForce
                start(applicationContext)
            }
        }
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        val keyCode = event.keyCode
        if (keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP) {
            val isEnabled = preferencesRepository.isHardwareTriggerEnabledFast()
            val accessibilityOwnsKeys = com.example.trigger.HardwareTriggerController.isAccessibilityActive.value
            if (isEnabled && !accessibilityOwnsKeys && event.repeatCount == 0 && !event.isLongPress && event.action == android.view.KeyEvent.ACTION_UP) {
                val step = if (keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP) {
                    com.example.trigger.HardwareKeyStep.UP
                } else {
                    com.example.trigger.HardwareKeyStep.DOWN
                }
                com.example.trigger.HardwareTriggerController.onHardwareKeyPressed(
                    context = applicationContext,
                    step = step,
                    preferencesRepository = preferencesRepository
                )
            }
        }
        return super.dispatchKeyEvent(event)
    }
}

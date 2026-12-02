package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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

    private lateinit var mainViewModel: MainViewModel
    private lateinit var cameraViewModel: CameraViewModel
    private lateinit var vaultViewModel: VaultViewModel
    private lateinit var settingsViewModel: SettingsViewModel

    private var wasInBackground = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        cameraViewModel.detectHardware()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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

        // Initialize ViewModels
        mainViewModel = MainViewModel(
            context = applicationContext,
            preferencesRepository = preferencesRepository,
            storageRepository = storageRepository,
            startRecordingUseCase = startRecordingUseCase,
            stopRecordingUseCase = stopRecordingUseCase
        )

        cameraViewModel = CameraViewModel(
            context = applicationContext,
            preferencesRepository = preferencesRepository,
            startRecordingUseCase = startRecordingUseCase,
            stopRecordingUseCase = stopRecordingUseCase
        )

        vaultViewModel = VaultViewModel(
            storageRepository = storageRepository,
            getRecordingsUseCase = getRecordingsUseCase,
            deleteRecordingUseCase = deleteRecordingUseCase
        )

        settingsViewModel = SettingsViewModel(
            preferencesRepository = preferencesRepository,
            switchLauncherAliasUseCase = switchLauncherAliasUseCase
        )

        // Initialize App Security Lock
        try {
            com.example.security.AppSecurityManager.checkBiometricAvailability(this)
            com.example.security.AppSecurityManager.initLockState(applicationContext, preferencesRepository)
        } catch (e: Exception) {
            android.util.Log.w("MainActivity", "Failed to check biometric availability", e)
        }

        // Initialize background hardware trigger service if enabled
        lifecycleScope.launch {
            try {
                val settings = preferencesRepository.userSettingsFlow.first()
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
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missingPerms.isNotEmpty()) {
            permissionLauncher.launch(missingPerms.toTypedArray())
        }

        setContent {
            val userSettings by mainViewModel.userSettings.collectAsState()
            val isLocked by com.example.security.AppSecurityManager.isLocked.collectAsState()

            var isCalculatorDisguisedSession by remember { mutableStateOf(true) }

            MyApplicationTheme(
                themeMode = userSettings.themeMode,
                accentTheme = userSettings.accentTheme
            ) {
                val hasPinConfigured = userSettings.pinCodeHash.isNotBlank() || com.example.security.AppSecurityManager.hasPinConfigured(applicationContext)
                val showCalculatorDisguise = isCalculatorDisguisedSession && userSettings.calculatorDisguiseEnabled && hasPinConfigured

                if (showCalculatorDisguise) {
                    com.example.ui.screens.CalculatorDisguiseScreen(
                        userSettings = userSettings,
                        onSecretUnlock = {
                            isCalculatorDisguisedSession = false
                            com.example.security.AppSecurityManager.unlock()
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    // Strict PIN binding: Bypass lock screen on launch if no PIN exists
                    val shouldShowAppLock = isLocked &&
                        userSettings.appLockEnabled &&
                        !userSettings.lockVaultOnly &&
                        userSettings.pinCodeHash.isNotBlank()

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
        val hasPin = mainViewModel.userSettings.value.pinCodeHash.isNotBlank()
        if (wasInBackground && !isFinishing && hasPin && com.example.security.AppSecurityManager.hasPinOrLockConfigured(applicationContext)) {
            com.example.security.AppSecurityManager.lock()
        }
        wasInBackground = false

        if (mainViewModel.userSettings.value.shakeTriggerEnabled) {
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
            if (isEnabled && event.repeatCount == 0 && !event.isLongPress && event.action == android.view.KeyEvent.ACTION_UP) {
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

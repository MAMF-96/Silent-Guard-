package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.trigger.ProtectionStatus
import com.example.ui.components.rememberReducedMotion
import com.example.ui.screens.settings.AboutSettingsSection
import com.example.ui.screens.settings.DisguiseSettingsSection
import com.example.ui.screens.settings.DuressSettingsSection
import com.example.ui.screens.settings.GeneralSettingsSection
import com.example.ui.screens.settings.RecordingSettingsSection
import com.example.ui.screens.settings.SecuritySettingsSection
import com.example.ui.screens.settings.SettingsHome
import com.example.ui.screens.settings.SettingsSection
import com.example.ui.screens.settings.StorageSettingsSection
import com.example.ui.screens.settings.TriggerSettingsSection
import com.example.ui.screens.settings.hasBlockingProblem
import com.example.ui.theme.LocalGlass
import com.example.ui.viewmodel.SettingsViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull

/**
 * Settings home (list of sections) → one detail page per section. ViewModel results are shown in
 * a SnackbarHost (announced by TalkBack) instead of Toasts or an inline banner.
 */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
    onRunSetupAgain: () -> Unit = {}
) {
    val isDecoySession by viewModel.isDecoySession.collectAsState()
    val protection by ProtectionStatus.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val reducedMotion = rememberReducedMotion()

    var openName by rememberSaveable { mutableStateOf<String?>(null) }
    val sections = SettingsSection.entries.filter { !(isDecoySession && it.hiddenInDecoy) }
    val open = openName?.let { name -> sections.firstOrNull { it.name == name } }

    // A decoy session must never keep a security / duress page open.
    LaunchedEffect(isDecoySession) {
        if (isDecoySession && open?.hiddenInDecoy == true) openName = null
    }

    LaunchedEffect(viewModel) {
        viewModel.aliasSwitchMessage.filterNotNull().collectLatest { message ->
            viewModel.clearAliasMessage()
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    BackHandler(enabled = open != null) { openName = null }

    Box(
        // Transparent: the navigation scaffold draws the ambient glass backdrop.
        modifier = modifier
            .fillMaxSize()
    ) {
        AnimatedContent(
            targetState = open,
            transitionSpec = {
                if (reducedMotion) fadeIn(androidx.compose.animation.core.snap()) togetherWith fadeOut(androidx.compose.animation.core.snap())
                else fadeIn() togetherWith fadeOut()
            },
            label = "settings_page"
        ) { section ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 20.dp)
                    .testTag(if (section == null) "settings_home" else "settings_detail_${section.name.lowercase()}"),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (section == null) {
                    SettingsHome(
                        sections = sections,
                        triggerNeedsAttention = protection.hasBlockingProblem(),
                        onOpen = { openName = it.name }
                    )
                } else {
                    DetailHeader(title = stringResource(section.titleRes), onBack = { openName = null })
                    when (section) {
                        SettingsSection.GENERAL -> GeneralSettingsSection(viewModel)
                        SettingsSection.RECORDING -> RecordingSettingsSection(viewModel)
                        SettingsSection.TRIGGERS -> TriggerSettingsSection(viewModel)
                        SettingsSection.STORAGE -> StorageSettingsSection(viewModel)
                        SettingsSection.SECURITY -> if (!isDecoySession) SecuritySettingsSection(viewModel)
                        SettingsSection.DURESS -> if (!isDecoySession) DuressSettingsSection(viewModel)
                        SettingsSection.DISGUISE -> DisguiseSettingsSection(viewModel)
                        SettingsSection.ABOUT -> AboutSettingsSection(onRunSetupAgain)
                    }
                }
                // Room so the last control is not hidden behind a snackbar.
                Spacer(Modifier.height(72.dp))
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp)
                .testTag("settings_snackbar")
        )
    }
}

@Composable
private fun DetailHeader(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            onClick = onBack,
            colors = IconButtonDefaults.iconButtonColors(containerColor = LocalGlass.current.well),
            modifier = Modifier.testTag("settings_back_button")
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.settings_back))
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() }
        )
    }
}

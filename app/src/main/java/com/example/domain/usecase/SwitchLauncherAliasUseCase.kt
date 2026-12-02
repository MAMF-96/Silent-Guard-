package com.example.domain.usecase

import com.example.stealth.IconSwitchManager
import com.example.stealth.LauncherAlias

class SwitchLauncherAliasUseCase(private val iconSwitchManager: IconSwitchManager) {
    suspend operator fun invoke(alias: LauncherAlias): Result<Unit> {
        return iconSwitchManager.switchAlias(alias)
    }

    suspend fun applyCustomProfile(name: String, preferredAlias: LauncherAlias? = null): Result<Unit> {
        return iconSwitchManager.applyCustomProfile(name, preferredAlias)
    }

    fun resolveAliasForName(name: String): LauncherAlias {
        return iconSwitchManager.resolveAliasForName(name)
    }

    fun getCurrentlyActive(): LauncherAlias {
        return iconSwitchManager.getCurrentlyEnabledAlias()
    }
}

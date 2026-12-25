package com.example.domain.usecase

import com.example.stealth.IconPack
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

    /** Pack "Automatic" resolves to on this device. */
    val detectedIconPack: IconPack get() = iconSwitchManager.detectedIconPack

    /** [preference] is [IconPack.AUTO_KEY] or an [IconPack] name. Re-applies the active disguise. */
    suspend fun setIconPack(preference: String): Result<Unit> {
        return iconSwitchManager.setIconPack(preference)
    }

    /** Pack of the enabled launcher alias for [alias], or null. */
    fun appliedIconPack(alias: LauncherAlias): IconPack? = iconSwitchManager.appliedIconPack(alias)
}

package com.example.stealth

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.example.R

enum class LauncherAlias(
    val aliasName: String,
    val aliasClassName: String,
    @StringRes val labelRes: Int,
    @DrawableRes val iconRes: Int,
    val description: String,
    /** Type segment of brand icon-pack resources (ic_alias_<brand>_<type>); null = not a disguise type. */
    val packTypeKey: String? = null
) {
    DEFAULT(
        aliasName = "DEFAULT",
        aliasClassName = "com.example.AliasDefault",
        labelRes = R.string.app_name,
        iconRes = R.drawable.ic_launcher_cyber,
        description = "Standard Silent Guard cybersecurity shield profile"
    ),
    CALCULATOR(
        aliasName = "CALCULATOR",
        aliasClassName = "com.example.AliasCalculator",
        labelRes = R.string.alias_calculator_label,
        iconRes = R.drawable.ic_alias_calculator,
        description = "Discreet calculator utility icon profile",
        packTypeKey = "calculator"
    ),
    NOTES(
        aliasName = "NOTES",
        aliasClassName = "com.example.AliasNotes",
        labelRes = R.string.alias_notes_label,
        iconRes = R.drawable.ic_alias_notes,
        description = "Discreet personal quick notes icon profile",
        packTypeKey = "notes"
    ),
    WEATHER(
        aliasName = "WEATHER",
        aliasClassName = "com.example.AliasWeather",
        labelRes = R.string.alias_weather_label,
        iconRes = R.drawable.ic_alias_weather,
        description = "Discreet weather forecasting icon profile",
        packTypeKey = "weather"
    ),
    SETTINGS(
        aliasName = "SETTINGS",
        aliasClassName = "com.example.AliasSettings",
        labelRes = R.string.alias_settings_label,
        iconRes = R.drawable.ic_alias_settings,
        description = "Discreet system tools & utilities profile",
        packTypeKey = "settings"
    ),
    FILES(
        aliasName = "FILES",
        aliasClassName = "com.example.AliasFiles",
        labelRes = R.string.alias_files_label,
        iconRes = R.drawable.ic_alias_files,
        description = "Discreet file manager browser profile",
        packTypeKey = "files"
    ),
    FITNESS(
        aliasName = "FITNESS",
        aliasClassName = "com.example.AliasFitness",
        labelRes = R.string.alias_fitness_label,
        iconRes = R.drawable.ic_alias_fitness,
        description = "Discreet fitness health tracker profile",
        packTypeKey = "fitness"
    ),
    TASKS(
        aliasName = "TASKS",
        aliasClassName = "com.example.AliasTasks",
        labelRes = R.string.alias_tasks_label,
        iconRes = R.drawable.ic_alias_tasks,
        description = "Discreet daily task checklist planner profile",
        packTypeKey = "tasks"
    ),
    AUDIO(
        aliasName = "AUDIO",
        aliasClassName = "com.example.AliasAudio",
        labelRes = R.string.alias_audio_label,
        iconRes = R.drawable.ic_alias_audio,
        description = "Discreet voice audio recorder profile",
        packTypeKey = "audio"
    ),
    CLOCK(
        aliasName = "CLOCK",
        aliasClassName = "com.example.AliasClock",
        labelRes = R.string.alias_clock_label,
        iconRes = R.drawable.ic_alias_clock,
        description = "Discreet clock and timer utility profile",
        packTypeKey = "clock"
    ),
    CALENDAR(
        aliasName = "CALENDAR",
        aliasClassName = "com.example.AliasCalendar",
        labelRes = R.string.alias_calendar_label,
        iconRes = R.drawable.ic_alias_calendar,
        description = "Discreet Google Calendar schedule profile",
        packTypeKey = "calendar"
    ),
    CALENDAR_FLIP(
        aliasName = "CALENDAR_FLIP",
        aliasClassName = "com.example.AliasCalendarFlip",
        labelRes = R.string.alias_calendar_agenda_label,
        iconRes = R.drawable.ic_alias_calendar_flip,
        description = "Discreet event agenda and planner profile",
        packTypeKey = "calendar_flip"
    ),
    SHIELD_EMBLEM(
        aliasName = "SHIELD_EMBLEM",
        aliasClassName = "com.example.AliasShieldEmblem",
        labelRes = R.string.alias_shield_emblem_label,
        iconRes = R.drawable.ic_shield_emblem,
        description = "Futuristic titanium circular emblem profile"
    ),
    SHIELD_APEX(
        aliasName = "SHIELD_APEX",
        aliasClassName = "com.example.AliasShieldApex",
        labelRes = R.string.alias_shield_apex_label,
        iconRes = R.drawable.ic_shield_apex,
        description = "Geometric cybernetic apex shield profile"
    );

    /** True for the disguise types that have a variant in every brand [IconPack]. */
    val supportsIconPacks: Boolean get() = packTypeKey != null

    companion object {
        const val CLASS_PREFIX = "com.example.Alias"

        fun fromKey(key: String): LauncherAlias {
            return entries.firstOrNull { it.aliasName.equals(key, ignoreCase = true) } ?: DEFAULT
        }
    }
}

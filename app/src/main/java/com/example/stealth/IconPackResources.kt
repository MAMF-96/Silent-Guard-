package com.example.stealth

import androidx.annotation.DrawableRes
import com.example.R

// Generated table: brand icon-pack layers (ic_alias_<brand>_<type>_bg / _fg).

/** Background and foreground layers of one adaptive brand icon. */
data class IconLayers(@DrawableRes val background: Int, @DrawableRes val foreground: Int)

/** Layers for [alias] in [pack]; null for GENERIC and non-disguise profiles (use [LauncherAlias.iconRes]). */
fun iconPackLayers(alias: LauncherAlias, pack: IconPack): IconLayers? = when (pack) {
    IconPack.GENERIC -> null
    IconPack.SAMSUNG -> samsungLayers(alias)
    IconPack.XIAOMI -> xiaomiLayers(alias)
    IconPack.OPPO -> oppoLayers(alias)
    IconPack.ONEPLUS -> oneplusLayers(alias)
    IconPack.VIVO -> vivoLayers(alias)
    IconPack.PIXEL -> pixelLayers(alias)
    IconPack.HUAWEI -> huaweiLayers(alias)
}

private fun samsungLayers(alias: LauncherAlias): IconLayers? = when (alias) {
    LauncherAlias.CALCULATOR -> IconLayers(R.drawable.ic_alias_samsung_calculator_bg, R.drawable.ic_alias_samsung_calculator_fg)
    LauncherAlias.NOTES -> IconLayers(R.drawable.ic_alias_samsung_notes_bg, R.drawable.ic_alias_samsung_notes_fg)
    LauncherAlias.WEATHER -> IconLayers(R.drawable.ic_alias_samsung_weather_bg, R.drawable.ic_alias_samsung_weather_fg)
    LauncherAlias.SETTINGS -> IconLayers(R.drawable.ic_alias_samsung_settings_bg, R.drawable.ic_alias_samsung_settings_fg)
    LauncherAlias.FILES -> IconLayers(R.drawable.ic_alias_samsung_files_bg, R.drawable.ic_alias_samsung_files_fg)
    LauncherAlias.FITNESS -> IconLayers(R.drawable.ic_alias_samsung_fitness_bg, R.drawable.ic_alias_samsung_fitness_fg)
    LauncherAlias.TASKS -> IconLayers(R.drawable.ic_alias_samsung_tasks_bg, R.drawable.ic_alias_samsung_tasks_fg)
    LauncherAlias.AUDIO -> IconLayers(R.drawable.ic_alias_samsung_audio_bg, R.drawable.ic_alias_samsung_audio_fg)
    LauncherAlias.CLOCK -> IconLayers(R.drawable.ic_alias_samsung_clock_bg, R.drawable.ic_alias_samsung_clock_fg)
    LauncherAlias.CALENDAR -> IconLayers(R.drawable.ic_alias_samsung_calendar_bg, R.drawable.ic_alias_samsung_calendar_fg)
    LauncherAlias.CALENDAR_FLIP -> IconLayers(R.drawable.ic_alias_samsung_calendar_flip_bg, R.drawable.ic_alias_samsung_calendar_flip_fg)
    else -> null
}

private fun xiaomiLayers(alias: LauncherAlias): IconLayers? = when (alias) {
    LauncherAlias.CALCULATOR -> IconLayers(R.drawable.ic_alias_xiaomi_calculator_bg, R.drawable.ic_alias_xiaomi_calculator_fg)
    LauncherAlias.NOTES -> IconLayers(R.drawable.ic_alias_xiaomi_notes_bg, R.drawable.ic_alias_xiaomi_notes_fg)
    LauncherAlias.WEATHER -> IconLayers(R.drawable.ic_alias_xiaomi_weather_bg, R.drawable.ic_alias_xiaomi_weather_fg)
    LauncherAlias.SETTINGS -> IconLayers(R.drawable.ic_alias_xiaomi_settings_bg, R.drawable.ic_alias_xiaomi_settings_fg)
    LauncherAlias.FILES -> IconLayers(R.drawable.ic_alias_xiaomi_files_bg, R.drawable.ic_alias_xiaomi_files_fg)
    LauncherAlias.FITNESS -> IconLayers(R.drawable.ic_alias_xiaomi_fitness_bg, R.drawable.ic_alias_xiaomi_fitness_fg)
    LauncherAlias.TASKS -> IconLayers(R.drawable.ic_alias_xiaomi_tasks_bg, R.drawable.ic_alias_xiaomi_tasks_fg)
    LauncherAlias.AUDIO -> IconLayers(R.drawable.ic_alias_xiaomi_audio_bg, R.drawable.ic_alias_xiaomi_audio_fg)
    LauncherAlias.CLOCK -> IconLayers(R.drawable.ic_alias_xiaomi_clock_bg, R.drawable.ic_alias_xiaomi_clock_fg)
    LauncherAlias.CALENDAR -> IconLayers(R.drawable.ic_alias_xiaomi_calendar_bg, R.drawable.ic_alias_xiaomi_calendar_fg)
    LauncherAlias.CALENDAR_FLIP -> IconLayers(R.drawable.ic_alias_xiaomi_calendar_flip_bg, R.drawable.ic_alias_xiaomi_calendar_flip_fg)
    else -> null
}

private fun oppoLayers(alias: LauncherAlias): IconLayers? = when (alias) {
    LauncherAlias.CALCULATOR -> IconLayers(R.drawable.ic_alias_oppo_calculator_bg, R.drawable.ic_alias_oppo_calculator_fg)
    LauncherAlias.NOTES -> IconLayers(R.drawable.ic_alias_oppo_notes_bg, R.drawable.ic_alias_oppo_notes_fg)
    LauncherAlias.WEATHER -> IconLayers(R.drawable.ic_alias_oppo_weather_bg, R.drawable.ic_alias_oppo_weather_fg)
    LauncherAlias.SETTINGS -> IconLayers(R.drawable.ic_alias_oppo_settings_bg, R.drawable.ic_alias_oppo_settings_fg)
    LauncherAlias.FILES -> IconLayers(R.drawable.ic_alias_oppo_files_bg, R.drawable.ic_alias_oppo_files_fg)
    LauncherAlias.FITNESS -> IconLayers(R.drawable.ic_alias_oppo_fitness_bg, R.drawable.ic_alias_oppo_fitness_fg)
    LauncherAlias.TASKS -> IconLayers(R.drawable.ic_alias_oppo_tasks_bg, R.drawable.ic_alias_oppo_tasks_fg)
    LauncherAlias.AUDIO -> IconLayers(R.drawable.ic_alias_oppo_audio_bg, R.drawable.ic_alias_oppo_audio_fg)
    LauncherAlias.CLOCK -> IconLayers(R.drawable.ic_alias_oppo_clock_bg, R.drawable.ic_alias_oppo_clock_fg)
    LauncherAlias.CALENDAR -> IconLayers(R.drawable.ic_alias_oppo_calendar_bg, R.drawable.ic_alias_oppo_calendar_fg)
    LauncherAlias.CALENDAR_FLIP -> IconLayers(R.drawable.ic_alias_oppo_calendar_flip_bg, R.drawable.ic_alias_oppo_calendar_flip_fg)
    else -> null
}

private fun oneplusLayers(alias: LauncherAlias): IconLayers? = when (alias) {
    LauncherAlias.CALCULATOR -> IconLayers(R.drawable.ic_alias_oneplus_calculator_bg, R.drawable.ic_alias_oneplus_calculator_fg)
    LauncherAlias.NOTES -> IconLayers(R.drawable.ic_alias_oneplus_notes_bg, R.drawable.ic_alias_oneplus_notes_fg)
    LauncherAlias.WEATHER -> IconLayers(R.drawable.ic_alias_oneplus_weather_bg, R.drawable.ic_alias_oneplus_weather_fg)
    LauncherAlias.SETTINGS -> IconLayers(R.drawable.ic_alias_oneplus_settings_bg, R.drawable.ic_alias_oneplus_settings_fg)
    LauncherAlias.FILES -> IconLayers(R.drawable.ic_alias_oneplus_files_bg, R.drawable.ic_alias_oneplus_files_fg)
    LauncherAlias.FITNESS -> IconLayers(R.drawable.ic_alias_oneplus_fitness_bg, R.drawable.ic_alias_oneplus_fitness_fg)
    LauncherAlias.TASKS -> IconLayers(R.drawable.ic_alias_oneplus_tasks_bg, R.drawable.ic_alias_oneplus_tasks_fg)
    LauncherAlias.AUDIO -> IconLayers(R.drawable.ic_alias_oneplus_audio_bg, R.drawable.ic_alias_oneplus_audio_fg)
    LauncherAlias.CLOCK -> IconLayers(R.drawable.ic_alias_oneplus_clock_bg, R.drawable.ic_alias_oneplus_clock_fg)
    LauncherAlias.CALENDAR -> IconLayers(R.drawable.ic_alias_oneplus_calendar_bg, R.drawable.ic_alias_oneplus_calendar_fg)
    LauncherAlias.CALENDAR_FLIP -> IconLayers(R.drawable.ic_alias_oneplus_calendar_flip_bg, R.drawable.ic_alias_oneplus_calendar_flip_fg)
    else -> null
}

private fun vivoLayers(alias: LauncherAlias): IconLayers? = when (alias) {
    LauncherAlias.CALCULATOR -> IconLayers(R.drawable.ic_alias_vivo_calculator_bg, R.drawable.ic_alias_vivo_calculator_fg)
    LauncherAlias.NOTES -> IconLayers(R.drawable.ic_alias_vivo_notes_bg, R.drawable.ic_alias_vivo_notes_fg)
    LauncherAlias.WEATHER -> IconLayers(R.drawable.ic_alias_vivo_weather_bg, R.drawable.ic_alias_vivo_weather_fg)
    LauncherAlias.SETTINGS -> IconLayers(R.drawable.ic_alias_vivo_settings_bg, R.drawable.ic_alias_vivo_settings_fg)
    LauncherAlias.FILES -> IconLayers(R.drawable.ic_alias_vivo_files_bg, R.drawable.ic_alias_vivo_files_fg)
    LauncherAlias.FITNESS -> IconLayers(R.drawable.ic_alias_vivo_fitness_bg, R.drawable.ic_alias_vivo_fitness_fg)
    LauncherAlias.TASKS -> IconLayers(R.drawable.ic_alias_vivo_tasks_bg, R.drawable.ic_alias_vivo_tasks_fg)
    LauncherAlias.AUDIO -> IconLayers(R.drawable.ic_alias_vivo_audio_bg, R.drawable.ic_alias_vivo_audio_fg)
    LauncherAlias.CLOCK -> IconLayers(R.drawable.ic_alias_vivo_clock_bg, R.drawable.ic_alias_vivo_clock_fg)
    LauncherAlias.CALENDAR -> IconLayers(R.drawable.ic_alias_vivo_calendar_bg, R.drawable.ic_alias_vivo_calendar_fg)
    LauncherAlias.CALENDAR_FLIP -> IconLayers(R.drawable.ic_alias_vivo_calendar_flip_bg, R.drawable.ic_alias_vivo_calendar_flip_fg)
    else -> null
}

private fun pixelLayers(alias: LauncherAlias): IconLayers? = when (alias) {
    LauncherAlias.CALCULATOR -> IconLayers(R.drawable.ic_alias_pixel_calculator_bg, R.drawable.ic_alias_pixel_calculator_fg)
    LauncherAlias.NOTES -> IconLayers(R.drawable.ic_alias_pixel_notes_bg, R.drawable.ic_alias_pixel_notes_fg)
    LauncherAlias.WEATHER -> IconLayers(R.drawable.ic_alias_pixel_weather_bg, R.drawable.ic_alias_pixel_weather_fg)
    LauncherAlias.SETTINGS -> IconLayers(R.drawable.ic_alias_pixel_settings_bg, R.drawable.ic_alias_pixel_settings_fg)
    LauncherAlias.FILES -> IconLayers(R.drawable.ic_alias_pixel_files_bg, R.drawable.ic_alias_pixel_files_fg)
    LauncherAlias.FITNESS -> IconLayers(R.drawable.ic_alias_pixel_fitness_bg, R.drawable.ic_alias_pixel_fitness_fg)
    LauncherAlias.TASKS -> IconLayers(R.drawable.ic_alias_pixel_tasks_bg, R.drawable.ic_alias_pixel_tasks_fg)
    LauncherAlias.AUDIO -> IconLayers(R.drawable.ic_alias_pixel_audio_bg, R.drawable.ic_alias_pixel_audio_fg)
    LauncherAlias.CLOCK -> IconLayers(R.drawable.ic_alias_pixel_clock_bg, R.drawable.ic_alias_pixel_clock_fg)
    LauncherAlias.CALENDAR -> IconLayers(R.drawable.ic_alias_pixel_calendar_bg, R.drawable.ic_alias_pixel_calendar_fg)
    LauncherAlias.CALENDAR_FLIP -> IconLayers(R.drawable.ic_alias_pixel_calendar_flip_bg, R.drawable.ic_alias_pixel_calendar_flip_fg)
    else -> null
}

private fun huaweiLayers(alias: LauncherAlias): IconLayers? = when (alias) {
    LauncherAlias.CALCULATOR -> IconLayers(R.drawable.ic_alias_huawei_calculator_bg, R.drawable.ic_alias_huawei_calculator_fg)
    LauncherAlias.NOTES -> IconLayers(R.drawable.ic_alias_huawei_notes_bg, R.drawable.ic_alias_huawei_notes_fg)
    LauncherAlias.WEATHER -> IconLayers(R.drawable.ic_alias_huawei_weather_bg, R.drawable.ic_alias_huawei_weather_fg)
    LauncherAlias.SETTINGS -> IconLayers(R.drawable.ic_alias_huawei_settings_bg, R.drawable.ic_alias_huawei_settings_fg)
    LauncherAlias.FILES -> IconLayers(R.drawable.ic_alias_huawei_files_bg, R.drawable.ic_alias_huawei_files_fg)
    LauncherAlias.FITNESS -> IconLayers(R.drawable.ic_alias_huawei_fitness_bg, R.drawable.ic_alias_huawei_fitness_fg)
    LauncherAlias.TASKS -> IconLayers(R.drawable.ic_alias_huawei_tasks_bg, R.drawable.ic_alias_huawei_tasks_fg)
    LauncherAlias.AUDIO -> IconLayers(R.drawable.ic_alias_huawei_audio_bg, R.drawable.ic_alias_huawei_audio_fg)
    LauncherAlias.CLOCK -> IconLayers(R.drawable.ic_alias_huawei_clock_bg, R.drawable.ic_alias_huawei_clock_fg)
    LauncherAlias.CALENDAR -> IconLayers(R.drawable.ic_alias_huawei_calendar_bg, R.drawable.ic_alias_huawei_calendar_fg)
    LauncherAlias.CALENDAR_FLIP -> IconLayers(R.drawable.ic_alias_huawei_calendar_flip_bg, R.drawable.ic_alias_huawei_calendar_flip_fg)
    else -> null
}

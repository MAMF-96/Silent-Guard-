package com.example.stealth

import androidx.annotation.StringRes
import com.example.R

/**
 * Launcher icon style for the disguise profiles. Each brand pack copies that maker's icon
 * design language (shape, palette, glyph weight). GENERIC is the original artwork and uses
 * the original activity-aliases, so disguises enabled before packs existed keep working.
 *
 * "Automatic" is not a pack: it is the preference value [AUTO_KEY], resolved to a pack with
 * [detectIconPack].
 */
enum class IconPack(
    /** Segment used in resource names: ic_alias_<resKey>_<type>. Empty for GENERIC. */
    val resKey: String,
    /** Segment used in alias class names: com.example.Alias<classKey><Type>. Empty for GENERIC. */
    val classKey: String,
    @StringRes val labelRes: Int
) {
    GENERIC("", "", R.string.icon_pack_generic),
    SAMSUNG("samsung", "Samsung", R.string.icon_pack_samsung),
    XIAOMI("xiaomi", "Xiaomi", R.string.icon_pack_xiaomi),
    OPPO("oppo", "Oppo", R.string.icon_pack_oppo),
    ONEPLUS("oneplus", "Oneplus", R.string.icon_pack_oneplus),
    VIVO("vivo", "Vivo", R.string.icon_pack_vivo),
    PIXEL("pixel", "Pixel", R.string.icon_pack_pixel),
    HUAWEI("huawei", "Huawei", R.string.icon_pack_huawei);

    companion object {
        /** Preference value meaning "follow the detected device brand". */
        const val AUTO_KEY = "AUTO"

        /** Stored pack name, or null for [AUTO_KEY], blank or unknown values. */
        fun fromKeyOrNull(key: String?): IconPack? {
            if (key.isNullOrBlank() || key.equals(AUTO_KEY, ignoreCase = true)) return null
            return entries.firstOrNull { it.name.equals(key.trim(), ignoreCase = true) }
        }

        /** The pack to use for a stored preference value; AUTO and unknown values use [detected]. */
        fun resolve(preference: String?, detected: IconPack): IconPack = fromKeyOrNull(preference) ?: detected
    }
}

/**
 * Picks the icon pack matching the device maker (Build.MANUFACTURER / Build.BRAND).
 * Case-insensitive; sub-brands map to their parent design language.
 */
fun detectIconPack(manufacturer: String, brand: String): IconPack {
    val names = listOf(manufacturer, brand).map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    for (name in names) {
        packForBrandName(name)?.let { return it }
    }
    return IconPack.GENERIC
}

private fun packForBrandName(name: String): IconPack? = when {
    name.startsWith("samsung") -> IconPack.SAMSUNG
    name.startsWith("xiaomi") || name.startsWith("redmi") || name.startsWith("poco") -> IconPack.XIAOMI
    name.startsWith("oneplus") -> IconPack.ONEPLUS
    name.startsWith("oppo") || name.startsWith("realme") -> IconPack.OPPO
    name.startsWith("vivo") || name.startsWith("iqoo") -> IconPack.VIVO
    name.startsWith("google") || name.startsWith("motorola") || name.startsWith("nokia") ||
        name.startsWith("hmd") || name.startsWith("nothing") -> IconPack.PIXEL
    name.startsWith("huawei") || name.startsWith("honor") -> IconPack.HUAWEI
    else -> null
}

/** Pack detected for the device this runs on. */
fun detectDeviceIconPack(): IconPack = detectIconPack(
    android.os.Build.MANUFACTURER.orEmpty(),
    android.os.Build.BRAND.orEmpty()
)

/**
 * Fully-qualified activity-alias class for [alias] in [pack]. Non-disguise profiles (DEFAULT,
 * SHIELD_*) and GENERIC always use the original alias.
 */
fun aliasComponentClassName(alias: LauncherAlias, pack: IconPack): String {
    if (!alias.supportsIconPacks || pack == IconPack.GENERIC) return alias.aliasClassName
    val suffix = alias.aliasClassName.removePrefix(LauncherAlias.CLASS_PREFIX)
    return LauncherAlias.CLASS_PREFIX + pack.classKey + suffix
}

/** Every launcher alias class declared in the manifest (originals plus all pack variants). */
fun allAliasComponentClassNames(): List<String> =
    LauncherAlias.entries.flatMap { alias ->
        if (alias.supportsIconPacks) IconPack.entries.map { aliasComponentClassName(alias, it) }
        else listOf(alias.aliasClassName)
    }.distinct()

/** Which pack an alias class belongs to, or null if it is not a pack-capable disguise alias. */
fun iconPackOfComponent(className: String): IconPack? {
    for (alias in LauncherAlias.entries) {
        if (!alias.supportsIconPacks) continue
        for (pack in IconPack.entries) {
            if (aliasComponentClassName(alias, pack) == className) return pack
        }
    }
    return null
}

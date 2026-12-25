package com.example.stealth

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class IconPackTest {

    @Test
    fun `detects every supported brand case-insensitively`() {
        assertEquals(IconPack.SAMSUNG, detectIconPack("samsung", "samsung"))
        assertEquals(IconPack.SAMSUNG, detectIconPack("SAMSUNG", ""))
        assertEquals(IconPack.XIAOMI, detectIconPack("Xiaomi", "Redmi"))
        assertEquals(IconPack.XIAOMI, detectIconPack("", "redmi"))
        assertEquals(IconPack.XIAOMI, detectIconPack("unknown", "POCO"))
        assertEquals(IconPack.OPPO, detectIconPack("OPPO", "oppo"))
        assertEquals(IconPack.OPPO, detectIconPack("realme", "realme"))
        assertEquals(IconPack.ONEPLUS, detectIconPack("OnePlus", "OnePlus"))
        assertEquals(IconPack.VIVO, detectIconPack("vivo", "vivo"))
        assertEquals(IconPack.VIVO, detectIconPack("vivo", "iQOO"))
        assertEquals(IconPack.PIXEL, detectIconPack("Google", "google"))
        assertEquals(IconPack.PIXEL, detectIconPack("motorola", "motorola"))
        assertEquals(IconPack.PIXEL, detectIconPack("HMD Global", "Nokia"))
        assertEquals(IconPack.PIXEL, detectIconPack("Nothing", "Nothing"))
        assertEquals(IconPack.HUAWEI, detectIconPack("HUAWEI", "HUAWEI"))
        assertEquals(IconPack.HUAWEI, detectIconPack("HONOR", "HONOR"))
    }

    @Test
    fun `unknown or blank brands fall back to generic`() {
        assertEquals(IconPack.GENERIC, detectIconPack("", ""))
        assertEquals(IconPack.GENERIC, detectIconPack("robolectric", "unknown"))
        assertEquals(IconPack.GENERIC, detectIconPack("  ", "Fairphone"))
    }

    @Test
    fun `manufacturer wins over brand when both are known`() {
        // OnePlus phones built by OPPO report their own manufacturer.
        assertEquals(IconPack.ONEPLUS, detectIconPack("OnePlus", "oppo"))
    }

    @Test
    fun `preference AUTO and unknown values resolve to the detected pack`() {
        assertEquals(IconPack.SAMSUNG, IconPack.resolve(IconPack.AUTO_KEY, IconPack.SAMSUNG))
        assertEquals(IconPack.VIVO, IconPack.resolve("auto", IconPack.VIVO))
        assertEquals(IconPack.PIXEL, IconPack.resolve("", IconPack.PIXEL))
        assertEquals(IconPack.PIXEL, IconPack.resolve(null, IconPack.PIXEL))
        assertEquals(IconPack.PIXEL, IconPack.resolve("NOT_A_PACK", IconPack.PIXEL))
        assertEquals(IconPack.HUAWEI, IconPack.resolve("HUAWEI", IconPack.SAMSUNG))
        assertEquals(IconPack.GENERIC, IconPack.resolve("generic", IconPack.SAMSUNG))
        assertNull(IconPack.fromKeyOrNull(IconPack.AUTO_KEY))
    }

    @Test
    fun `generic pack and branded profiles keep the original alias names`() {
        for (alias in LauncherAlias.entries) {
            assertEquals(alias.aliasClassName, aliasComponentClassName(alias, IconPack.GENERIC))
        }
        for (pack in IconPack.entries) {
            assertEquals("com.example.AliasDefault", aliasComponentClassName(LauncherAlias.DEFAULT, pack))
            assertEquals("com.example.AliasShieldApex", aliasComponentClassName(LauncherAlias.SHIELD_APEX, pack))
        }
    }

    @Test
    fun `brand aliases follow the AliasBrandType naming`() {
        assertEquals("com.example.AliasSamsungCalendarFlip", aliasComponentClassName(LauncherAlias.CALENDAR_FLIP, IconPack.SAMSUNG))
        assertEquals("com.example.AliasOneplusCalculator", aliasComponentClassName(LauncherAlias.CALCULATOR, IconPack.ONEPLUS))
        assertEquals("com.example.AliasPixelAudio", aliasComponentClassName(LauncherAlias.AUDIO, IconPack.PIXEL))
    }

    @Test
    fun `component names are unique and map back to their pack`() {
        val names = allAliasComponentClassNames()
        assertEquals(3 + 11 * IconPack.entries.size, names.size)
        assertEquals(names.size, names.toSet().size)
        for (alias in LauncherAlias.entries.filter { it.supportsIconPacks }) {
            for (pack in IconPack.entries) {
                assertEquals(pack, iconPackOfComponent(aliasComponentClassName(alias, pack)))
            }
        }
        assertNull(iconPackOfComponent("com.example.AliasDefault"))
    }

    @Test
    fun `every alias component is declared in the manifest`() {
        val manifest = listOf("src/main/AndroidManifest.xml", "app/src/main/AndroidManifest.xml")
            .map(::File).firstOrNull { it.isFile }
        assumeTrue("manifest not reachable from working dir", manifest != null)
        val text = manifest!!.readText()
        for (className in allAliasComponentClassNames()) {
            val relative = "." + className.removePrefix("com.example.")
            assertTrue("Missing activity-alias $className", text.contains("android:name=\"$relative\""))
        }
    }
}

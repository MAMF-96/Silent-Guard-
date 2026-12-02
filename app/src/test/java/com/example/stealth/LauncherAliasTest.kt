package com.example.stealth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherAliasTest {

    @Test
    fun `all launcher aliases define non empty class names and descriptions`() {
        for (alias in LauncherAlias.entries) {
            assertTrue("Class name must start with package", alias.aliasClassName.startsWith("com.example.Alias"))
            assertNotNull("Label res must exist", alias.labelRes)
            assertNotNull("Icon res must exist", alias.iconRes)
            assertTrue("Description must be populated", alias.description.isNotBlank())
        }
    }

    @Test
    fun `fromKey returns exact alias or defaults safely`() {
        assertEquals(LauncherAlias.DEFAULT, LauncherAlias.fromKey("DEFAULT"))
        assertEquals(LauncherAlias.CALCULATOR, LauncherAlias.fromKey("calculator"))
        assertEquals(LauncherAlias.NOTES, LauncherAlias.fromKey("Notes"))
        assertEquals(LauncherAlias.WEATHER, LauncherAlias.fromKey("WEATHER"))
        assertEquals(LauncherAlias.SETTINGS, LauncherAlias.fromKey("SETTINGS"))
        assertEquals(LauncherAlias.FILES, LauncherAlias.fromKey("Files"))
        assertEquals(LauncherAlias.FITNESS, LauncherAlias.fromKey("fitness"))
        assertEquals(LauncherAlias.TASKS, LauncherAlias.fromKey("TASKS"))
        assertEquals(LauncherAlias.DEFAULT, LauncherAlias.fromKey("UNKNOWN_PROFILE_XYZ"))
    }
}

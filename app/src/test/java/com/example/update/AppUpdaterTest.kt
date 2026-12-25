package com.example.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppUpdaterTest {

    @Test
    fun `release tag maps to the CI version code`() {
        assertEquals(132, AppUpdater.versionCodeFromTag("v1.0.32"))
        assertEquals(100, AppUpdater.versionCodeFromTag("1.0.0"))
        assertNull(AppUpdater.versionCodeFromTag("latest"))
    }

    @Test
    fun `parses the apk asset of the latest release`() {
        val json = """
            {"tag_name":"v1.0.40","body":"Build 1.0.40\nfix: something",
             "assets":[{"name":"notes.txt","browser_download_url":"https://x/notes.txt","size":3},
                       {"name":"SilentGuard-1.0.40.apk","browser_download_url":"https://x/a.apk","size":1234}]}
        """.trimIndent()
        val update = AppUpdater.parseRelease(json)!!
        assertEquals(140, update.versionCode)
        assertEquals("1.0.40", update.versionName)
        assertEquals("https://x/a.apk", update.apkUrl)
        assertEquals(1234L, update.sizeBytes)
    }

    @Test
    fun `release without an apk is ignored`() {
        assertNull(AppUpdater.parseRelease("""{"tag_name":"v1.0.41","assets":[]}"""))
    }
}

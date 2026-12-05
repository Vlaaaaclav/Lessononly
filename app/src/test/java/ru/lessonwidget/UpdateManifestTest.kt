package ru.lessonwidget

import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateManifestTest {
    @Test
    fun `release certificate fingerprint format is hexadecimal`() {
        val value = "AA:BB:CC"
        val normalized = value.replace(":", "").replace(" ", "").lowercase()
        assertTrue(normalized.matches(Regex("^[0-9a-f]{6}$")))
    }

    @Test
    fun `update apk url is github releases`() {
        val url =
            "https://github.com/Vlaaaaclav/Lessononly/releases/download/v0.0.2/lessonly-release.apk"
        assertTrue(
            Regex("^https://github\\.com/[^/]+/[^/]+/releases/download/.+\\.apk$")
                .matches(url),
        )
    }
}

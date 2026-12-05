package ru.lessonwidget.update

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class UpdateRepositoryTest {
    private val repository = UpdateRepository(
        "https://api.github.com/repos/Vlaaaaclav/Lessononly/releases/latest",
    )
    private val sha256 = "a".repeat(64)

    @Test
    fun `parses release metadata and generated notes`() {
        val release = JSONObject()
            .put("tag_name", "v0.2.3")
            .put("published_at", "2026-12-05T00:00:00Z")
            .put(
                "body",
                "## What's Changed\n* Fixed widget rendering\n\n" +
                    "<!-- lessonly-update versionCode=12 minSupportedVersionCode=1 " +
                    "mandatory=false sha256=$sha256 -->",
            )
            .put(
                "assets",
                JSONArray().put(
                    JSONObject()
                        .put("name", "lessonly-release.apk")
                        .put(
                            "browser_download_url",
                            "https://github.com/Vlaaaaclav/Lessononly/releases/download/v0.2.3/lessonly-release.apk",
                        ),
                ),
            )

        val info = repository.parseRelease(release)

        assertEquals("0.2.3", info.versionName)
        assertEquals(12, info.versionCode)
        assertEquals(listOf("Fixed widget rendering"), info.releaseNotes)
        assertEquals(sha256, info.sha256)
    }

    @Test
    fun `rejects release APK urls outside the expected repository`() {
        val release = JSONObject()
            .put("tag_name", "v0.2.3")
            .put("published_at", "2026-12-05T00:00:00Z")
            .put(
                "body",
                "<!-- lessonly-update versionCode=12 minSupportedVersionCode=1 " +
                    "mandatory=false sha256=$sha256 -->",
            )
            .put(
                "assets",
                JSONArray().put(
                    JSONObject()
                        .put("name", "lessonly-release.apk")
                        .put(
                            "browser_download_url",
                            "https://example.com/releases/download/v0.2.3/lessonly-release.apk",
                        ),
                ),
            )

        assertThrows(UpdateException::class.java) {
            repository.parseRelease(release)
        }
    }

    @Test
    fun `parses legacy manifest while old releases are supported`() {
        val manifest = JSONObject()
            .put("versionName", "0.2.3")
            .put("versionCode", 12)
            .put("releaseDate", "2026-12-05T00:00:00Z")
            .put(
                "apkUrl",
                "https://github.com/Vlaaaaclav/Lessononly/releases/download/v0.2.3/lessonly-release.apk",
            )
            .put("sha256", sha256)
            .put("releaseNotes", listOf("Fixed widget rendering"))
            .put("minSupportedVersionCode", 1)
            .put("mandatory", false)

        val info = repository.parseLegacyManifest(manifest)

        assertEquals(12, info.versionCode)
        assertEquals(listOf("Fixed widget rendering"), info.releaseNotes)
    }
}

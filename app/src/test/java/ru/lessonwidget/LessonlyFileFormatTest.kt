package ru.lessonwidget

import java.io.File
import java.nio.file.Files
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LessonlyFileFormatTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val payload = mapOf(
        "format" to "lessonwidget-backup",
        "version" to 4L,
        "preferences" to mapOf(
            "reminders_enabled" to true,
            "widget_theme" to 2L,
            "unknown-preference" to listOf("kept", 4L, null),
        ),
        "classSchedules" to listOf(
            mapOf(
                "id" to "grade-9a",
                "payload" to mapOf(
                    "plan" to mapOf(
                        "subjectsByDay" to mapOf("MONDAY" to listOf("Алгебра")),
                        "lessonDetailsByDay" to listOf(mapOf("room" to "15")),
                    ),
                    "futureField" to "preserved",
                ),
            ),
        ),
        "futureRootField" to mapOf("enabled" to false),
    )

    @Test
    fun cborRoundTripPreservesAllKnownAndUnknownFields() {
        val encoded = LessonlyFileFormat.encode(payload, nowMillis = 200, createdAtMillis = 100)

        assertEquals(BackupFileType.LESSONLY, LessonlyFileFormat.detect(encoded))
        val decoded = LessonlyFileFormat.decode(encoded)
        assertEquals(payload + ("extensions" to emptyMap<String, Any?>()), decoded.payload)
        assertEquals(1, decoded.formatMajor)
        assertEquals(0, decoded.formatMinor)
        assertEquals(2, decoded.schemaVersion)
        assertEquals(100L, decoded.createdAtMillis)
        assertEquals(200L, decoded.modifiedAtMillis)
    }

    @Test
    fun cborRoundTripPreservesBinaryValues() {
        val image = byteArrayOf(0, 1, 2, -1)
        val decoded = LessonlyFileFormat.decode(
            LessonlyFileFormat.encode(mapOf("widgetImages" to mapOf("background.jpg" to image))),
        )
        val images = decoded.payload.getValue("widgetImages") as Map<*, *>

        val restoredImage = images.entries.single { it.key == "background.jpg" }.value as ByteArray
        assertTrue(image.contentEquals(restoredImage))
    }

    @Test
    fun legacyJsonToLessonlyAndBackPreservesDocumentContent() {
        val legacyJson = JSONObject()
            .put("format", "lessonwidget-backup")
            .put("version", 4)
            .put(
                "preferences",
                JSONObject()
                    .put("schedule_text", "Понедельник\n8:00-8:40 — Алгебра")
                    .put("events_json", """[{"id":"consult","title":"Консультация"}]""")
                    .put("custom-setting", JSONObject().put("future", listOf(1, "два"))),
            )
            .put(
                "classSchedules",
                org.json.JSONArray().put(
                    JSONObject()
                        .put("id", "grade-9a")
                        .put("payload", JSONObject().put("futureField", "kept")),
                ),
            )
        val encoded = LessonlyFileFormat.encode(legacyJson.toCborMap())
        val restored = LessonlyFileFormat.decode(encoded).payload.toBackupJson()
            .put("extensions", JSONObject())

        val expected = legacyJson.toCborMap() + ("extensions" to emptyMap<String, Any?>())
        assertEquals(expected, restored.toCborMap())
    }

    @Test
    fun schemaOneMigratesForwardWithoutDroppingUnknownFields() {
        val decoded = LessonlyFileFormat.decode(
            LessonlyFileFormat.encode(payload, schemaVersion = 1),
        )

        assertEquals(1, decoded.originalSchemaVersion)
        assertEquals(2, decoded.schemaVersion)
        assertEquals(payload["futureRootField"], decoded.payload["futureRootField"])
        assertEquals(emptyMap<String, Any?>(), decoded.payload["extensions"])
    }

    @Test
    fun corruptedPayloadFailsChecksumValidation() {
        val encoded = LessonlyFileFormat.encode(payload)
        encoded[encoded.lastIndex] = (encoded.last().toInt() xor 1).toByte()

        val error = assertThrows(IllegalArgumentException::class.java) {
            LessonlyFileFormat.decode(encoded)
        }
        assertTrue(error.message.orEmpty().contains("Контрольная сумма"))
    }

    @Test
    fun unknownSchemaVersionIsNotReportedAsCorruption() {
        val encoded = LessonlyFileFormat.encode(payload)
        encoded[12] = 0
        encoded[13] = 0
        encoded[14] = 0
        encoded[15] = 3

        val error = assertThrows(IllegalArgumentException::class.java) {
            LessonlyFileFormat.decode(encoded)
        }
        assertTrue(error.message.orEmpty().contains("версия схемы"))
    }

    @Test
    fun unsupportedFormatMajorVersionIsReportedSeparatelyFromCorruption() {
        val encoded = LessonlyFileFormat.encode(payload)
        encoded[8] = 0
        encoded[9] = 2

        val error = assertThrows(IllegalArgumentException::class.java) {
            LessonlyFileFormat.decode(encoded)
        }
        assertTrue(error.message.orEmpty().contains("Версия формата"))
    }

    @Test
    fun detectorRecognizesLegacyJsonWithWhitespaceAndBom() {
        assertEquals(
            BackupFileType.LEGACY_JSON,
            LessonlyFileFormat.detect("\uFEFF \n{\"version\":4}".toByteArray()),
        )
    }

    @Test
    fun malformedUtf8LegacyJsonIsRejected() {
        val malformed = byteArrayOf(
            '{'.code.toByte(),
            '"'.code.toByte(),
            0xc3.toByte(),
            0x28,
            '"'.code.toByte(),
            ':'.code.toByte(),
            '1'.code.toByte(),
            '}'.code.toByte(),
        )

        assertThrows(IllegalArgumentException::class.java) {
            Store.previewBackup(malformed)
        }
    }

    @Test
    fun legacyJsonBackupDefaultsFieldsThatDidNotExistInOlderVersions() {
        val legacyBackup = JSONObject()
            .put("format", "lessonwidget-backup")
            .put("version", 1)
            .put("preferences", JSONObject().put("schedule_text", Schedule.DEFAULT_TEXT))

        val preview = Store.previewBackup(legacyBackup.toString())

        assertTrue(preview.lessonCount > 0)
        assertEquals(1, preview.classCount)
        assertEquals(0, preview.eventCount)
        assertEquals(0, preview.dailyScheduleCount)
    }

    @Test
    fun legacyJsonBackupTreatsNullOptionalCollectionsAsAbsent() {
        val legacyBackup = JSONObject()
            .put("format", "lessonwidget-backup")
            .put("version", 1)
            .put(
                "preferences",
                JSONObject()
                    .put("schedule_text", Schedule.DEFAULT_TEXT)
                    .put("events_json", JSONObject.NULL)
                    .put("daily_schedules_json", JSONObject.NULL),
            )

        val preview = Store.previewBackup(legacyBackup.toString())

        assertEquals(0, preview.eventCount)
        assertEquals(0, preview.dailyScheduleCount)
    }

    @Test
    fun malformedLegacyJsonFieldIsRejectedWithBackupError() {
        val legacyBackup = JSONObject()
            .put("format", "lessonwidget-backup")
            .put("version", 1)
            .put("preferences", JSONObject().put("schedule_text", 42))

        assertThrows(IllegalArgumentException::class.java) {
            Store.previewBackup(legacyBackup.toString())
        }
    }

    @Test
    fun failedAtomicWriteDoesNotReplaceExistingFile() {
        val destination = File(temporaryFolder.root, "backup.lessonly")
        val previous = LessonlyFileFormat.encode(payload)
        LessonlyFileFormat.writeAtomically(destination, previous)

        assertThrows(IllegalArgumentException::class.java) {
            LessonlyFileFormat.writeAtomically(destination, byteArrayOf(1, 2, 3))
        }

        assertTrue(previous.contentEquals(Files.readAllBytes(destination.toPath())))
        assertFalse(temporaryFolder.root.listFiles().orEmpty().any { it.name.endsWith(".tmp") })
    }
}

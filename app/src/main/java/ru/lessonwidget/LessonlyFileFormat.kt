package ru.lessonwidget

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.AtomicMoveNotSupportedException
import java.security.MessageDigest

enum class BackupFileType {
    LESSONLY,
    LEGACY_JSON,
    UNKNOWN,
}

data class LessonlyDocument(
    val formatMajor: Int,
    val formatMinor: Int,
    val schemaVersion: Int,
    val originalSchemaVersion: Int,
    val createdAtMillis: Long,
    val modifiedAtMillis: Long,
    val payload: Map<String, Any?>,
)

object LessonlyFileFormat {
    private val MAGIC = "LESSONLY".toByteArray(StandardCharsets.US_ASCII)
    private const val FORMAT_MAJOR = 1
    private const val FORMAT_MINOR = 0
    private const val CURRENT_SCHEMA_VERSION = 2
    private const val HEADER_SIZE = 68
    const val MAX_FILE_SIZE = 64 * 1024 * 1024
    private const val MAX_DEPTH = 64
    private const val MAX_ITEMS = 1_000_000

    fun detect(bytes: ByteArray): BackupFileType {
        if (bytes.size >= MAGIC.size && bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
            return BackupFileType.LESSONLY
        }
        val offset = if (
            bytes.size >= 3 && bytes[0] == 0xef.toByte() &&
            bytes[1] == 0xbb.toByte() && bytes[2] == 0xbf.toByte()
        ) 3 else 0
        val first = (offset until bytes.size)
            .firstOrNull { !bytes[it].toInt().toChar().isWhitespace() }
            ?.let(bytes::get)
        return if (first == '{'.code.toByte() || first == '['.code.toByte()) {
            BackupFileType.LEGACY_JSON
        } else {
            BackupFileType.UNKNOWN
        }
    }

    fun encode(
        payload: Map<String, Any?>,
        nowMillis: Long = System.currentTimeMillis(),
        createdAtMillis: Long = nowMillis,
        schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    ): ByteArray {
        require(createdAtMillis >= 0 && nowMillis >= createdAtMillis) {
            "Некорректные даты резервной копии."
        }
        require(schemaVersion in 1..CURRENT_SCHEMA_VERSION) {
            "Версия схемы .lessonly $schemaVersion не поддерживается для записи."
        }
        val payloadBytes = Cbor.encode(
            if (schemaVersion == CURRENT_SCHEMA_VERSION) {
                migrate(schemaVersion - 1, payload)
            } else {
                payload
            },
        )
        require(payloadBytes.size <= MAX_FILE_SIZE - HEADER_SIZE) { "Резервная копия слишком большая." }

        val metadata = ByteBuffer.allocate(28).order(ByteOrder.BIG_ENDIAN)
            .putShort(FORMAT_MAJOR.toShort())
            .putShort(FORMAT_MINOR.toShort())
            .putInt(schemaVersion)
            .putLong(createdAtMillis)
            .putLong(nowMillis)
            .putInt(payloadBytes.size)
            .array()
        val checksum = MessageDigest.getInstance("SHA-256").run {
            update(metadata)
            digest(payloadBytes)
        }
        return ByteArrayOutputStream(HEADER_SIZE + payloadBytes.size).use { output ->
            DataOutputStream(output).use { data ->
                data.write(MAGIC)
                data.write(metadata)
                data.write(checksum)
                data.write(payloadBytes)
            }
            output.toByteArray()
        }
    }

    fun decode(bytes: ByteArray): LessonlyDocument {
        require(bytes.size <= MAX_FILE_SIZE) { "Файл резервной копии превышает допустимый размер." }
        require(bytes.size >= HEADER_SIZE) { "Файл .lessonly повреждён или обрезан." }
        require(bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
            "Файл не является резервной копией .lessonly."
        }

        val header = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        header.position(MAGIC.size)
        val major = header.short.toInt() and 0xffff
        val minor = header.short.toInt() and 0xffff
        val schemaVersion = header.int
        val createdAt = header.long
        val modifiedAt = header.long
        val payloadSize = header.int
        val checksum = ByteArray(32).also(header::get)
        require(major == FORMAT_MAJOR && minor <= FORMAT_MINOR) {
            "Версия формата .lessonly $major.$minor не поддерживается."
        }
        require(schemaVersion in 1..CURRENT_SCHEMA_VERSION) {
            "версия схемы .lessonly $schemaVersion не поддерживается."
        }
        require(createdAt >= 0 && modifiedAt >= createdAt) {
            "В файле .lessonly указаны некорректные даты."
        }
        require(payloadSize >= 0 && payloadSize == bytes.size - HEADER_SIZE) {
            "Размер данных в файле .lessonly не совпадает с заголовком."
        }

        val metadata = bytes.copyOfRange(MAGIC.size, 36)
        val payloadBytes = bytes.copyOfRange(HEADER_SIZE, bytes.size)
        val expectedChecksum = MessageDigest.getInstance("SHA-256").run {
            update(metadata)
            digest(payloadBytes)
        }
        require(MessageDigest.isEqual(checksum, expectedChecksum)) {
            "Контрольная сумма файла .lessonly не совпадает. Файл повреждён."
        }
        val payload = Cbor.decode(payloadBytes) as? Map<*, *>
            ?: throw IllegalArgumentException("В файле .lessonly ожидался объект данных.")
        val stringKeyedPayload = payload.entries.associate { (key, value) ->
            (key as? String ?: throw IllegalArgumentException("В файле найдено поле без строкового имени.")) to value
        }
        return LessonlyDocument(
            formatMajor = major,
            formatMinor = minor,
            schemaVersion = CURRENT_SCHEMA_VERSION,
            originalSchemaVersion = schemaVersion,
            createdAtMillis = createdAt,
            modifiedAtMillis = modifiedAt,
            payload = migrate(schemaVersion, stringKeyedPayload),
        )
    }

    private fun migrate(version: Int, source: Map<String, Any?>): Map<String, Any?> {
        var currentVersion = version
        var payload = source
        while (currentVersion < CURRENT_SCHEMA_VERSION) {
            payload = when (currentVersion) {
                1 -> if ("extensions" in payload) payload else payload + ("extensions" to emptyMap<String, Any?>())
                else -> throw IllegalArgumentException("Нет миграции схемы .lessonly версии $currentVersion.")
            }
            currentVersion++
        }
        return payload
    }

    fun writeAtomically(destination: File, bytes: ByteArray) {
        require(bytes.size <= MAX_FILE_SIZE) { "Файл резервной копии превышает допустимый размер." }
        val parent = destination.absoluteFile.parentFile
            ?: throw IOException("Не удалось определить папку для файла .lessonly.")
        if (!parent.exists() && !parent.mkdirs()) {
            throw IOException("Не удалось создать папку для файла .lessonly.")
        }
        val temporary = File.createTempFile(".lessonly-", ".tmp", parent)
        try {
            FileOutputStream(temporary).use { output ->
                output.write(bytes)
                output.fd.sync()
            }
            decode(temporary.readBytes())
            try {
                Files.move(
                    temporary.toPath(),
                    destination.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (error: AtomicMoveNotSupportedException) {
                throw IOException("Хранилище не поддерживает атомарную запись файла .lessonly.", error)
            }
        } finally {
            if (temporary.exists() && !temporary.delete()) {
                temporary.deleteOnExit()
            }
        }
    }

    private object Cbor {
        fun encode(value: Any?): ByteArray {
            val output = ByteArrayOutputStream()
            writeValue(DataOutputStream(output), value, 0)
            return output.toByteArray()
        }

        fun decode(bytes: ByteArray): Any? {
            val reader = Reader(bytes)
            val value = reader.readValue(0)
            require(reader.isAtEnd()) { "В CBOR-данных обнаружены лишние байты." }
            return value
        }

        private fun writeValue(output: DataOutputStream, value: Any?, depth: Int) {
            require(depth <= MAX_DEPTH) { "Структура файла слишком глубоко вложена." }
            when (value) {
                null -> output.writeByte(0xf6)
                false -> output.writeByte(0xf4)
                true -> output.writeByte(0xf5)
                is String -> {
                    val data = value.toByteArray(StandardCharsets.UTF_8)
                    writeLength(output, 3, data.size.toLong())
                    output.write(data)
                }
                is ByteArray -> {
                    writeLength(output, 2, value.size.toLong())
                    output.write(value)
                }
                is Byte, is Short, is Int, is Long -> {
                    val number = (value as Number).toLong()
                    if (number >= 0) writeLength(output, 0, number)
                    else writeLength(output, 1, -1L - number)
                }
                is Float, is Double -> {
                    output.writeByte(0xfb)
                    output.writeLong(java.lang.Double.doubleToRawLongBits((value as Number).toDouble()))
                }
                is Map<*, *> -> {
                    writeLength(output, 5, value.size.toLong())
                    value.forEach { (key, nested) ->
                        require(key is String) { "Имена полей CBOR должны быть строками." }
                        writeValue(output, key, depth + 1)
                        writeValue(output, nested, depth + 1)
                    }
                }
                is Iterable<*> -> {
                    val values = value.toList()
                    writeLength(output, 4, values.size.toLong())
                    values.forEach { writeValue(output, it, depth + 1) }
                }
                else -> throw IllegalArgumentException("Тип ${value::class.java.simpleName} не поддерживается в .lessonly.")
            }
        }

        private fun writeLength(output: DataOutputStream, major: Int, length: Long) {
            require(length >= 0) { "Размер значения CBOR не может быть отрицательным." }
            when {
                length < 24 -> output.writeByte((major shl 5) or length.toInt())
                length <= 0xff -> {
                    output.writeByte((major shl 5) or 24)
                    output.writeByte(length.toInt())
                }
                length <= 0xffff -> {
                    output.writeByte((major shl 5) or 25)
                    output.writeShort(length.toInt())
                }
                length <= 0xffffffffL -> {
                    output.writeByte((major shl 5) or 26)
                    output.writeInt(length.toInt())
                }
                else -> {
                    output.writeByte((major shl 5) or 27)
                    output.writeLong(length)
                }
            }
        }

        private class Reader(private val bytes: ByteArray) {
            private var position = 0
            private var remainingItems = MAX_ITEMS

            fun isAtEnd(): Boolean = position == bytes.size

            fun readValue(depth: Int): Any? {
                require(depth <= MAX_DEPTH) { "Структура файла слишком глубоко вложена." }
                require(--remainingItems >= 0) { "В файле слишком много элементов." }
                val initial = readByte()
                val major = initial ushr 5
                val additional = initial and 0x1f
                return when (major) {
                    0 -> readLength(additional)
                    1 -> -1L - readLength(additional)
                    2 -> readData(readCollectionLength(additional))
                    3 -> decodeUtf8(readData(readCollectionLength(additional)))
                    4 -> List(readCollectionLength(additional)) { readValue(depth + 1) }
                    5 -> {
                        val count = readCollectionLength(additional)
                        val result = linkedMapOf<String, Any?>()
                        repeat(count) {
                            val key = readValue(depth + 1) as? String
                                ?: throw IllegalArgumentException("В файле найдено поле без строкового имени.")
                            require(!result.containsKey(key)) { "В файле повторяется поле «$key»." }
                            result[key] = readValue(depth + 1)
                        }
                        result
                    }
                    7 -> readSimple(additional)
                    else -> throw IllegalArgumentException("В файле используется неподдерживаемый тип CBOR.")
                }
            }

            private fun readSimple(additional: Int): Any? = when (additional) {
                20 -> false
                21 -> true
                22 -> null
                25 -> halfToDouble(readUnsignedShort())
                26 -> Float.fromBits(readInt()).toDouble()
                27 -> Double.fromBits(readLong())
                else -> throw IllegalArgumentException("В файле используется неподдерживаемое CBOR-значение.")
            }

            private fun readLength(additional: Int): Long = when (additional) {
                in 0..23 -> additional.toLong()
                24 -> readByte().toLong()
                25 -> readUnsignedShort().toLong()
                26 -> readInt().toLong() and 0xffffffffL
                27 -> {
                    val value = readLong()
                    require(value >= 0) { "В файле слишком большое CBOR-значение." }
                    value
                }
                else -> throw IllegalArgumentException("В файле используется неопределённая длина CBOR.")
            }

            private fun readCollectionLength(additional: Int): Int {
                val length = readLength(additional)
                require(length <= MAX_ITEMS && length <= bytes.size) { "В файле слишком много элементов." }
                return length.toInt()
            }

            private fun readData(length: Int): ByteArray {
                require(length <= bytes.size - position) { "CBOR-значение обрезано." }
                return bytes.copyOfRange(position, position + length).also { position += length }
            }

            private fun readByte(): Int {
                require(position < bytes.size) { "CBOR-значение обрезано." }
                return bytes[position++].toInt() and 0xff
            }

            private fun readUnsignedShort(): Int = (readByte() shl 8) or readByte()

            private fun readInt(): Int =
                (readByte() shl 24) or (readByte() shl 16) or (readByte() shl 8) or readByte()

            private fun readLong(): Long =
                (0 until 8).fold(0L) { value, _ -> (value shl 8) or readByte().toLong() }

            private fun decodeUtf8(value: ByteArray): String =
                StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(value))
                    .toString()

            private fun halfToDouble(bits: Int): Double {
                val sign = if (bits and 0x8000 == 0) 1.0 else -1.0
                val exponent = (bits ushr 10) and 0x1f
                val fraction = bits and 0x3ff
                return when (exponent) {
                    0 -> sign * Math.scalb(fraction.toDouble(), -24)
                    31 -> if (fraction == 0) sign * Double.POSITIVE_INFINITY else Double.NaN
                    else -> sign * Math.scalb((1024 + fraction).toDouble(), exponent - 25)
                }
            }
        }
    }
}

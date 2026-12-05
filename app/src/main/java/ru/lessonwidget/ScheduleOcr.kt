package ru.lessonwidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object ScheduleOcr {
    private const val MODEL_URL =
        "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/87416418657359cb625c412a48b6e1d6d41c29bd/rus.traineddata"
    private const val MAX_MODEL_BYTES = 8 * 1024 * 1024
    private const val MAX_IMAGE_BYTES = 40L * 1024L * 1024L

    fun recognize(context: Context, uri: Uri): String {
        val bitmap = loadBitmap(context, uri)
        val dataRoot = File(context.filesDir, "tesseract")
        val tessdata = File(dataRoot, "tessdata")
        check(tessdata.exists() || tessdata.mkdirs()) { "Не удалось подготовить локальный OCR-модуль." }

        val model = File(tessdata, "rus.traineddata")
        if (!model.isFile) {
            model.writeBytes(downloadModel())
        }

        val api = TessBaseAPI()
        try {
            check(api.init(dataRoot.absolutePath, "rus")) { "Не удалось запустить локальное распознавание." }
            api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
            api.setImage(bitmap)
            val text = api.getUTF8Text().orEmpty().trim()
            check(text.isNotBlank()) { "На фото не найден читаемый текст." }
            return text
        } finally {
            api.recycle()
            bitmap.recycle()
        }
    }

    private fun downloadModel(): ByteArray {
        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
        }
        try {
            check(connection.responseCode == HttpURLConnection.HTTP_OK) {
                "Не удалось загрузить русский OCR-модуль."
            }
            val output = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(32 * 1024)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    check(total <= MAX_MODEL_BYTES) { "Языковой OCR-модуль слишком большой." }
                    output.write(buffer, 0, count)
                }
            }
            val bytes = output.toByteArray()
            check(bytes.size > 1024 * 1024) { "Загруженный OCR-модуль повреждён." }
            val sha256 = bytes.digest("SHA-256")
            android.util.Log.i("ScheduleOcr", "Downloaded OCR model sha256=$sha256")
            return bytes
        } finally {
            connection.disconnect()
        }
    }

    private fun loadBitmap(context: Context, uri: Uri): Bitmap {
        val sourceFile = File.createTempFile("schedule-ocr-", ".image", context.cacheDir)
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IllegalArgumentException("Android не предоставил доступ к выбранному фото.")
            input.use { source ->
                FileOutputStream(sourceFile).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var total = 0L
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_IMAGE_BYTES) { "Фото превышает допустимый размер 40 МБ." }
                        output.write(buffer, 0, count)
                    }
                }
            }
            require(sourceFile.length() > 0) { "Выбранный файл пуст." }

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
            require(bounds.outWidth > 0 && bounds.outHeight > 0) {
                "Выбранный файл не является поддерживаемым изображением."
            }

            var sample = 1
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            while (longest / sample > 2600) sample *= 2
            val bitmap = BitmapFactory.decodeFile(
                sourceFile.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sample },
            ) ?: throw IllegalArgumentException("Не удалось декодировать фото.")

            val orientation = try {
                ExifInterface(sourceFile.absolutePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            } catch (_: Exception) {
                ExifInterface.ORIENTATION_NORMAL
            }
            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            }
            if (matrix.isIdentity) return bitmap
            return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true).also {
                if (it !== bitmap) bitmap.recycle()
            }
        } finally {
            sourceFile.delete()
        }
    }

    private fun ByteArray.digest(algorithm: String): String =
        MessageDigest.getInstance(algorithm).digest(this).joinToString("") { "%02x".format(it) }
}

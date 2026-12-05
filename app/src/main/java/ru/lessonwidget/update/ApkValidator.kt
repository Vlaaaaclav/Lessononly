package ru.lessonwidget.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import ru.lessonwidget.BuildConfig
import java.io.File
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.jar.JarFile

class ApkValidator(private val context: Context) {
    fun validate(file: File, info: UpdateInfo) {
        val packageInfo = if (Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getPackageArchiveInfo(
                file.absolutePath,
                PackageManager.PackageInfoFlags.of(
                    PackageManager.GET_SIGNING_CERTIFICATES.toLong(),
                ),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageArchiveInfo(
                file.absolutePath,
                PackageManager.GET_SIGNATURES,
            )
        } ?: throw UpdateException("Загруженный файл не является корректным APK.")
        if (packageInfo.packageName != context.packageName) {
            throw UpdateException("APK предназначен для другого applicationId.")
        }
        val remoteCode = if (Build.VERSION.SDK_INT >= 28) {
            packageInfo.longVersionCode.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        } else {
            @Suppress("DEPRECATION")
            packageInfo.versionCode
        }
        if (remoteCode != info.versionCode) {
            throw UpdateException("Код версии в APK не соответствует манифесту.")
        }
        val expectedCert = BuildConfig.RELEASE_CERT_SHA256
            .replace(":", "")
            .replace(" ", "")
            .lowercase()
        if (expectedCert.isBlank()) {
            throw UpdateException("Отпечаток Release-сертификата не настроен.")
        }
        val fingerprints = if (Build.VERSION.SDK_INT >= 28) {
            signatureFingerprints(packageInfo)
        } else {
            jarCertificateFingerprints(file)
        }
        if (fingerprints.none { it.equals(expectedCert, ignoreCase = true) }) {
            throw UpdateException("Сертификат подписи APK не соответствует релизному.")
        }
    }

    private fun signatureFingerprints(packageInfo: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= 28) {
            packageInfo.signingInfo?.apkContentsSigners.orEmpty().map { it.toByteArray() }
        } else {
            @Suppress("DEPRECATION")
            packageInfo.signatures.orEmpty().map { it.toByteArray() }
        }
        val digest = MessageDigest.getInstance("SHA-256")
        return signatures.map { bytes ->
            val certificate = try {
                val factory = java.security.cert.CertificateFactory.getInstance("X.509")
                factory.generateCertificate(bytes.inputStream()) as X509Certificate
            } catch (_: Exception) {
                null
            }
            val encoded = certificate?.encoded ?: bytes
            digest.reset()
            digest.digest(encoded).joinToString("") { byte ->
                "%02x".format(byte.toInt() and 0xff)
            }
        }.toSet()
    }

    private fun jarCertificateFingerprints(file: File): Set<String> {
        val result = mutableSetOf<String>()
        JarFile(file).use { jar ->
            jar.entries().asSequence().forEach { entry ->
                if (entry.name.endsWith(".apk", ignoreCase = true) ||
                    entry.name.endsWith(".dex", ignoreCase = true) ||
                    entry.name.endsWith(".arsc", ignoreCase = true) ||
                    entry.name.endsWith(".so", ignoreCase = true)
                ) {
                    jar.getInputStream(entry).use { input ->
                        val buffer = ByteArray(16 * 1024)
                        while (input.read(buffer) >= 0) Unit
                    }
                    entry.certificates?.filterIsInstance<X509Certificate>()?.forEach { certificate ->
                        val digest = MessageDigest.getInstance("SHA-256")
                            .digest(certificate.encoded)
                            .joinToString("") { byte ->
                                "%02x".format(byte.toInt() and 0xff)
                            }
                        result += digest
                    }
                }
            }
        }
        return result
    }
}

import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

val netSchoolClientSecretFromFile = Properties().apply {
    val secretFile = rootProject.file("netschool.local.properties")
    if (secretFile.isFile) {
        secretFile.inputStream().use { load(it) }
    }
}.getProperty("client_secret").orEmpty()
val netSchoolClientSecret = providers.environmentVariable("NETSCHOOL_CLIENT_SECRET")
    .orElse(netSchoolClientSecretFromFile)
    .get()
val escapedNetSchoolClientSecret = netSchoolClientSecret
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")

val releaseProperties = Properties().apply {
    val file = rootProject.file("release.local.properties")
    if (file.isFile) file.inputStream().use(::load)
}

val releaseKeystorePath = providers.environmentVariable("ANDROID_KEYSTORE_PATH")
    .orElse(releaseProperties.getProperty("keystore.path").orEmpty())
    .get()
val releaseKeystorePassword = providers.environmentVariable("ANDROID_KEYSTORE_PASSWORD")
    .orElse(releaseProperties.getProperty("keystore.password").orEmpty())
    .get()
val releaseKeyAlias = providers.environmentVariable("ANDROID_KEY_ALIAS")
    .orElse(releaseProperties.getProperty("key.alias").orEmpty())
    .get()
val releaseKeyPassword = providers.environmentVariable("ANDROID_KEY_PASSWORD")
    .orElse(releaseProperties.getProperty("key.password").orEmpty())
    .get()
val releaseCertSha256 = providers.environmentVariable("ANDROID_RELEASE_CERT_SHA256")
    .orElse(releaseProperties.getProperty("release.cert.sha256").orEmpty())
    .get()

android {
    namespace = "ru.lessonwidget"
    compileSdk = 35

    buildFeatures {
        buildConfig = true
        compose = true
    }

    signingConfigs {
        create("release") {
            if (releaseKeystorePath.isNotBlank() &&
                releaseKeystorePassword.isNotBlank() &&
                releaseKeyAlias.isNotBlank() &&
                releaseKeyPassword.isNotBlank()
            ) {
                storeFile = file(releaseKeystorePath)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    defaultConfig {
        applicationId = "ru.lessonwidget"
        minSdk = 26
        targetSdk = 35
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 13
        versionName = "Beta 0.2.5"
        buildConfigField(
            "String",
            "NETSCHOOL_CLIENT_SECRET",
            "\"$escapedNetSchoolClientSecret\"",
        )
        buildConfigField(
            "String",
            "UPDATE_RELEASES_API_URL",
            "\"https://api.github.com/repos/Vlaaaaclav/Lessononly/releases/latest\"",
        )
        buildConfigField(
            "String",
            "RELEASE_CERT_SHA256",
            "\"${releaseCertSha256.replace("\"", "")}\"",
        )
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val roomVersion = "2.8.5"

    implementation("androidx.activity:activity-ktx:1.10.1")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.navigation:navigation-compose:2.10.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("dev.chrisbanes.haze:haze:1.6.10")
    implementation("androidx.glance:glance-appwidget:1.1.1")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
}

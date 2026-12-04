import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

val netSchoolClientSecret = Properties().apply {
    val secretFile = rootProject.file("netschool.local.properties")
    if (secretFile.isFile) {
        secretFile.inputStream().use { load(it) }
    }
}.getProperty("client_secret").orEmpty()
val escapedNetSchoolClientSecret = netSchoolClientSecret
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")

android {
    namespace = "ru.lessonwidget"
    compileSdk = 35

    buildFeatures {
        buildConfig = true
    }

    defaultConfig {
        applicationId = "ru.lessonwidget"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "Beta 0.0.1"
        buildConfigField(
            "String",
            "NETSCHOOL_CLIENT_SECRET",
            "\"$escapedNetSchoolClientSecret\"",
        )
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
    implementation("androidx.activity:activity-ktx:1.10.1")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

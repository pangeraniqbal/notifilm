import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

fun sanitizeBuildConfigString(raw: String?): String {
    val clean = (raw ?: "").trim()
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
    return "\"$clean\""
}

val tmdbApiKey: String = providers.gradleProperty("TMDB_API_KEY").orNull
    ?: providers.environmentVariable("TMDB_API_KEY").orNull
    ?: ""

val appVersionCode: Int = (providers.gradleProperty("VERSION_CODE").orNull
    ?: providers.environmentVariable("VERSION_CODE").orNull)
    ?.toIntOrNull()
    ?: 1

val appVersionName: String = (providers.gradleProperty("VERSION_NAME").orNull
    ?: providers.environmentVariable("VERSION_NAME").orNull)
    ?.takeIf { it.isNotBlank() }
    ?: "1.0.0"

val releaseStoreFilePath: String? = providers.environmentVariable("RELEASE_STORE_FILE").orNull
val releaseStorePassword: String? = providers.environmentVariable("RELEASE_STORE_PASSWORD").orNull
val releaseKeyAlias: String? = providers.environmentVariable("RELEASE_KEY_ALIAS").orNull
val releaseKeyPassword: String? = providers.environmentVariable("RELEASE_KEY_PASSWORD").orNull

val hasCustomReleaseKeystore = !releaseStoreFilePath.isNullOrBlank() &&
    !releaseStorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank() &&
    file(releaseStoreFilePath).exists()

val bundledSigningKeystore = file("notifilm-signing.jks")
val hasBundledSigningKeystore = bundledSigningKeystore.exists()

android {
    namespace = "com.notifilm.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.notifilm.app"
        minSdk = 26
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }

        buildConfigField("String", "TMDB_API_KEY", sanitizeBuildConfigString(tmdbApiKey))
    }

    signingConfigs {
        create("release") {
            if (hasCustomReleaseKeystore) {
                storeFile = file(releaseStoreFilePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            } else if (hasBundledSigningKeystore) {
                // Consistent project keystore so every GitHub Actions build can update in-place without package conflicts
                storeFile = bundledSigningKeystore
                storePassword = "notifilm-release-sign"
                keyAlias = "notifilm"
                keyPassword = "notifilm-release-sign"
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (hasCustomReleaseKeystore || hasBundledSigningKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui.text.google.fonts)

    implementation(libs.androidx.navigation.compose)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

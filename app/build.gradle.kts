plugins {
    alias(libs.plugins.lifora.android.application)
    alias(libs.plugins.lifora.android.compose)
    alias(libs.plugins.lifora.hilt)
    alias(libs.plugins.kotlin.serialization)
}

// Signing values come from environment variables (GitHub Actions secrets); never from the repository.
val keystoreFile = providers.environmentVariable("LIFORA_KEYSTORE_FILE").orNull
val keystorePassword = providers.environmentVariable("LIFORA_KEYSTORE_PASSWORD").orNull
val signingKeyAlias = providers.environmentVariable("LIFORA_KEY_ALIAS").orNull
val hasReleaseKey = !keystoreFile.isNullOrBlank() && !keystorePassword.isNullOrBlank() && !signingKeyAlias.isNullOrBlank()

android {
    namespace = "com.lifora.app"

    defaultConfig {
        applicationId = "com.lifora.app"
        versionCode = providers.environmentVariable("LIFORA_VERSION_CODE").orNull?.toIntOrNull() ?: 1
        versionName = "0.37.2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true
        // Phones use ARM; leaving out x86 emulator libraries keeps the APK about 10 MB smaller.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    androidResources {
        localeFilters += listOf("en", "bn")
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("lifora") {
                storeFile = file(keystoreFile!!)
                storePassword = keystorePassword
                keyAlias = signingKeyAlias
                keyPassword = keystorePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("lifora") ?: signingConfigs.getByName("debug")
        }
        debug {
            // Same key as release, so either APK installs over the other and keeps your data.
            signingConfigs.findByName("lifora")?.let { signingConfig = it }
        }
    }

    buildFeatures {
        buildConfig = true
    }

    testOptions {
        unitTests.all {
            it.systemProperty("roborazzi.test.record", "true")
            it.maxHeapSize = "3g"
            // DataStore keeps one instance per process; a fresh JVM per test class keeps tests independent.
            it.forkEvery = 1
        }
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation(projects.core.common)
    implementation(projects.core.model)
    implementation(projects.core.data)
    implementation(projects.core.database)
    implementation(projects.core.security)
    implementation(projects.core.designsystem)
    implementation(projects.core.ui)
    implementation(projects.feature.home)
    implementation(projects.feature.inbox)
    implementation(projects.feature.more)
    implementation(projects.feature.settings)
    implementation(projects.feature.lock)
    implementation(projects.feature.finance)
    implementation(projects.feature.secrets)
    implementation(projects.core.recordui)
    implementation(projects.feature.life)
    implementation(projects.feature.pricebook)
    implementation(projects.feature.search)
    implementation(projects.feature.assistant)
    implementation(projects.core.sync)
    implementation(projects.core.ai)
    implementation(projects.feature.prayer)
    implementation(projects.feature.kit)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.androidx.work.runtime)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.hilt.android.testing)
    testImplementation(libs.androidx.room.runtime)
    testImplementation(libs.mockwebserver)
    kspTest(libs.hilt.compiler)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

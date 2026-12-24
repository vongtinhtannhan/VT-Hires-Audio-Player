import java.util.Properties

// Release signing comes from keystore.properties in the project root (never committed):
//   storeFile=C:/Users/<you>/.android/vthires-release.jks
//   keyAlias=vthires
//   storePassword=...   (or the environment variable VT_KEYSTORE_PASSWORD)
// Without it the release build stays unsigned.
val releaseKeystore: Properties? = rootProject.file("keystore.properties")
    .takeIf { it.isFile }
    ?.let { file -> Properties().apply { file.inputStream().use { load(it) } } }

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    id("androidx.baselineprofile")
    id("kotlin-kapt")
    alias(libs.plugins.hilt)
}

android {
    namespace = "hires.vppdangngoan.vthiresaudio"
    compileSdk = 35

    defaultConfig {
        applicationId = "hires.vppdangngoan.vthiresaudio"
        minSdk = 25
        targetSdk = 35
        versionCode = 26112704
        versionName = "1.2.6"

        ndk {
            // Thêm x86_64 để chạy native path trên emulator.
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore.getProperty("storeFile"))
                keyAlias = releaseKeystore.getProperty("keyAlias")
                storePassword = releaseKeystore.getProperty("storePassword")
                    ?: System.getenv("VT_KEYSTORE_PASSWORD")
                // A PKCS12 keystore uses the store password for the key as well.
                keyPassword = releaseKeystore.getProperty("keyPassword") ?: storePassword
            }
        }
    }

    testBuildType = providers.gradleProperty("deviceTestBuildType").getOrElse("debug")
    buildTypes {
        create("validation") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".validation"
            versionNameSuffix = "-validation"
            matchingFallbacks += listOf("debug")
        }
        // Capture uses the plugin's non-minified release clone. Keep release signing
        // independent while allowing local profile capture to preserve installed data.
        create("nonMinifiedRelease") {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Không ký release bằng key debug; key phát hành khai báo trong keystore.properties.
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
        create("benchmark") {
            // Exercise release optimizations on a local device while retaining
            // the debug signing identity, so installing preserves app data.
            initWith(getByName("release"))
            isDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    lint {
        abortOnError = true
        // Without this :app:lintDebug passes while a library module has errors.
        checkDependencies = true
    }
    sourceSets {
        // The baseline profile plugin feeds the captured profile to release only; the locally
        // installed "optimized" build must carry the same profile.
        getByName("benchmark") { baselineProfiles.srcDirs("src/main/generated/baselineProfiles") }
    }
}

dependencies {
    "baselineProfile"(project(":baselineprofile"))
    implementation(project(":core:common"))
    api(project(":core:model"))
    api(project(":core:database"))
    implementation(project(":feature:home"))
    implementation(project(":feature:player"))
    implementation(project(":feature:library"))
    implementation(project(":feature:settings"))
    implementation(project(":playback:media-service"))
    implementation(project(":source:local"))
    implementation(project(":source:navidrome"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.dagger.hilt.android)
    "kapt"(libs.dagger.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.media3.common)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.coil.compose)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.palette.ktx)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    "validationImplementation"(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
kapt { correctErrorTypes = true }
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}


baselineProfile {
    // Explicit generation captures from a device; ordinary builds consume saved rules.
    automaticGenerationDuringBuild = false
    saveInSrc = true
    mergeIntoMain = true
}

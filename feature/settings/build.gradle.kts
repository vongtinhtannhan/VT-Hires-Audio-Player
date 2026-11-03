plugins {
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "hires.vppdangngoan.vthiresaudio.feature.settings"; compileSdk = 35; defaultConfig { minSdk = 25 }; buildFeatures { compose = true } }

dependencies {
    testImplementation("org.robolectric:robolectric:4.17")
    testImplementation(libs.androidx.room.testing)
    implementation(project(":core:model"))
    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")
    implementation(project(":core:common"))
    implementation(project(":core:database"))
    implementation(project(":source:navidrome"))
    implementation(libs.okhttp)
    implementation(libs.jcifs.ng)
    implementation(libs.androidx.room.runtime)
    implementation(project(":playback:media-service"))
    implementation(project(":playback:native-audio"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_1_8)
    }
}

android {
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all { it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2") }
    }
}

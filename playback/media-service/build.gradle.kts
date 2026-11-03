plugins {
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.android.library) }

android {
    namespace = "hires.vppdangngoan.vthiresaudio.playback.mediaservice"; compileSdk = 35; defaultConfig { minSdk = 25 } }

dependencies {
    testImplementation("org.robolectric:robolectric:4.17")
    testImplementation(libs.androidx.room.testing)
    implementation(project(":core:common"))
    implementation(project(":core:model"))
    implementation(project(":core:database"))
    implementation(project(":source:navidrome"))
    implementation(project(":playback:native-audio"))
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    testImplementation(libs.kotlinx.coroutines.test)
    implementation(libs.kotlinx.coroutines.guava)
    implementation(libs.jcifs.ng)
    implementation(libs.okhttp)
    testImplementation(libs.junit)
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

plugins {
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.android.library) }

android {
    namespace = "hires.vppdangngoan.vthiresaudio.core.common"; compileSdk = 35; defaultConfig { minSdk = 25 } }

dependencies {
    implementation(project(":core:model"))
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.core.ktx)
    implementation(libs.okhttp)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:${libs.versions.coroutines.get()}")
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_1_8)
    }
}

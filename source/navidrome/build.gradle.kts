plugins {
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.android.library) }

android {
    namespace = "hires.vppdangngoan.vthiresaudio.source.navidrome"; compileSdk = 35; defaultConfig { minSdk = 25 } }

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:database"))
    implementation(libs.androidx.room.runtime)
    implementation(project(":core:model"))
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.okhttp)
    implementation(libs.androidx.work.runtime.ktx)
    testImplementation(libs.junit)
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_1_8)
    }
}

plugins {
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.android.library) }

android {
    namespace = "hires.vppdangngoan.vthiresaudio.source.local"
    compileSdk = 35
    defaultConfig { minSdk = 25 }
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:database"))
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.documentfile)
    testImplementation(libs.junit)
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_1_8)
    }
}

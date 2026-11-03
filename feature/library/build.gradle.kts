plugins {
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "hires.vppdangngoan.vthiresaudio.feature.library"
    compileSdk = 35
    defaultConfig { minSdk = 25 }
    buildFeatures { compose = true }
}

dependencies {
    testImplementation(libs.junit)
    implementation(project(":core:common"))
    implementation(project(":core:database"))
    implementation(project(":feature:player"))
    implementation(project(":playback:media-service"))
    implementation(project(":source:local"))
    implementation(project(":source:navidrome"))
    implementation(project(":feature:settings"))
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.media3.session)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.paging.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.coil.compose)
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_1_8)
    }
}

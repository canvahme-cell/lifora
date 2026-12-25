plugins {
    alias(libs.plugins.lifora.android.feature)
}

android {
    namespace = "com.lifora.feature.inbox"
}

dependencies {
    implementation(projects.core.ai)
    implementation(projects.feature.lock)
    implementation(libs.androidx.appcompat)
    implementation(projects.core.scan)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.session)
    implementation(libs.media3.ui)
    implementation(libs.androidx.webkit)
}

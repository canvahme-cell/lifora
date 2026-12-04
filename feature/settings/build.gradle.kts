plugins {
    alias(libs.plugins.lifora.android.feature)
}

android {
    namespace = "com.lifora.feature.settings"
}

dependencies {
    implementation(projects.feature.lock)
    implementation(projects.core.sync)
    implementation(libs.androidx.appcompat)
}

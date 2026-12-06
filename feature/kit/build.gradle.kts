plugins {
    alias(libs.plugins.lifora.android.feature)
}

android {
    namespace = "com.lifora.feature.kit"
}

dependencies {
    implementation(projects.core.ai)
    implementation(libs.androidx.activity.compose)
}

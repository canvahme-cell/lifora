plugins {
    alias(libs.plugins.lifora.android.feature)
}

android {
    namespace = "com.lifora.feature.assistant"
}

dependencies {
    implementation(projects.core.ai)
}

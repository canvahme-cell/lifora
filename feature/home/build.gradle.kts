plugins {
    alias(libs.plugins.lifora.android.feature)
}

android {
    namespace = "com.lifora.feature.home"
}

dependencies {
    implementation(projects.core.ai)
}

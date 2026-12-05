plugins {
    alias(libs.plugins.lifora.android.feature)
}

android {
    namespace = "com.lifora.feature.inbox"
}

dependencies {
    implementation(projects.core.ai)
    implementation(projects.core.scan)
}

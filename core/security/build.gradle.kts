plugins {
    alias(libs.plugins.lifora.android.library)
    alias(libs.plugins.lifora.hilt)
}

android {
    namespace = "com.lifora.core.security"
}

dependencies {
    implementation(projects.core.common)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
}

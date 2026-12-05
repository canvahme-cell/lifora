plugins {
    alias(libs.plugins.lifora.android.feature)
}

android {
    namespace = "com.lifora.feature.prayer"
}

dependencies {
    implementation(libs.androidx.activity.compose)
}

plugins {
    alias(libs.plugins.lifora.android.library)
    alias(libs.plugins.lifora.android.compose)
}

android {
    namespace = "com.lifora.core.ui"
}

dependencies {
    api(projects.core.designsystem)
    api(projects.core.model)
    api(projects.core.common)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.lifecycle.runtime.compose)
}

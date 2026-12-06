plugins {
    alias(libs.plugins.lifora.android.library)
    alias(libs.plugins.lifora.android.compose)
    alias(libs.plugins.lifora.hilt)
}

android {
    namespace = "com.lifora.core.recordui"
}

dependencies {
    api(projects.core.ui)
    implementation(projects.core.designsystem)
    api(projects.core.data)
    implementation(projects.core.scan)
    implementation(libs.play.services.doc.scanner)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
}

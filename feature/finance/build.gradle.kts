plugins {
    alias(libs.plugins.lifora.android.feature)
}

android {
    namespace = "com.lifora.feature.finance"
}

dependencies {
    implementation(libs.androidx.activity.compose)
    implementation(projects.core.scan)
    implementation(projects.core.recordui)
    implementation(projects.core.sync)
    implementation(libs.zxing.core)
    implementation(libs.play.services.code.scanner)
}

dependencies {
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

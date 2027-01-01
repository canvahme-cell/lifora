plugins {
    alias(libs.plugins.lifora.android.library)
    alias(libs.plugins.lifora.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.lifora.core.ai"
}

dependencies {
    implementation(projects.core.data)
    implementation(projects.core.database)
    implementation(libs.anthropic.java)
    implementation(libs.okhttp)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
    testImplementation(libs.mockwebserver)
    testImplementation(libs.androidx.room.runtime)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
}

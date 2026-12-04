plugins {
    alias(libs.plugins.lifora.android.library)
    alias(libs.plugins.lifora.hilt)
}

android {
    namespace = "com.lifora.core.data"
}

dependencies {
    api(projects.core.model)
    api(projects.core.common)
    implementation(projects.core.database)
    api(projects.core.security)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.turbine)
}

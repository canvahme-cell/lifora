plugins {
    alias(libs.plugins.lifora.android.library)
    alias(libs.plugins.lifora.hilt)
    alias(libs.plugins.room)
}

android {
    namespace = "com.lifora.core.database"
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(projects.core.common)
    implementation(projects.core.security)
    api(libs.androidx.room.runtime)
    api(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.sqlcipher.android)
    implementation(libs.androidx.sqlite)
}

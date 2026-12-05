plugins {
    alias(libs.plugins.lifora.android.library)
    alias(libs.plugins.lifora.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.lifora.core.sync"
    buildFeatures { buildConfig = true }
    defaultConfig {
        // Public by design (row level security protects the data); kept in gradle.properties.
        buildConfigField("String", "SUPABASE_URL", "\"${providers.gradleProperty("lifora.supabase.url").getOrElse("")}\"")
        // Google "Web application" OAuth client ID (public). Comes from the GOOGLE_WEB_CLIENT_ID secret in CI.
        buildConfigField(
            "String", "GOOGLE_WEB_CLIENT_ID",
            "\"${providers.gradleProperty("lifora.google.webClientId").orElse(providers.environmentVariable("GOOGLE_WEB_CLIENT_ID")).getOrElse("")}\"",
        )
        buildConfigField("String", "SUPABASE_KEY", "\"${providers.gradleProperty("lifora.supabase.key").getOrElse("")}\"")
    }
}

dependencies {
    implementation(projects.core.data)
    implementation(projects.core.database)
    implementation(projects.core.security)
    implementation(libs.okhttp)
    api(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play)
    implementation(libs.googleid)
    api(libs.play.services.auth)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.room.ktx)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.mockwebserver)
}

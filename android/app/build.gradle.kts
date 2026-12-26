plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose") }

val ks = System.getenv("HALAQI_KEYSTORE")

android {
    namespace = "iq.halaqi"
    compileSdk = 35
    defaultConfig {
        applicationId = "iq.halaqi.app"
        minSdk = 26; targetSdk = 35
        versionCode = 1; versionName = "1.0.0"
        for (k in listOf("SUPABASE_URL", "SUPABASE_KEY", "SITE_URL"))
            buildConfigField("String", k, "\"${project.property(k)}\"")
    }
    signingConfigs {
        if (ks != null) create("release") {
            storeFile = file(ks); storePassword = System.getenv("HALAQI_KEYPASS")
            keyAlias = "halaqi"; keyPassword = System.getenv("HALAQI_KEYPASS")
        }
    }
    buildTypes { release { isMinifyEnabled = true; isShrinkResources = true; signingConfig = signingConfigs.findByName("release")
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt")) } }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests { isIncludeAndroidResources = true } }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(bom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    testImplementation(bom)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Imzo kaliti: GitHub Actions'da muhit o'zgaruvchilaridan, kompyuterda keystore.properties faylidan olinadi.
val ks = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun secret(name: String): String? = System.getenv(name) ?: ks.getProperty(name)

android {
    namespace = "uz.sogliq.nazorat"
    compileSdk = 34
    defaultConfig {
        applicationId = "uz.sogliq.nazorat"
        minSdk = 26
        targetSdk = 34
        versionCode = 24
        versionName = "2.2"
    }
    signingConfigs {
        create("release") {
            val path = secret("KEYSTORE_FILE")
            if (path != null) {
                storeFile = file(path)
                storePassword = secret("KEYSTORE_PASSWORD")
                keyAlias = secret("KEY_ALIAS")
                keyPassword = secret("KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            if (secret("KEYSTORE_FILE") != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isIncludeAndroidResources = true }
}
dependencies {
    implementation("org.osmdroid:osmdroid-android:6.1.18")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}

import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val run = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
val v = Properties().apply { rootProject.file("version.properties").inputStream().use { load(it) } }
fun part(k: String) = v.getProperty(k).trim().toInt()
val patch = (run - part("base")).coerceAtLeast(0)

android {
    namespace = "uz.mros.stone"
    compileSdk = 35

    defaultConfig {
        applicationId = "uz.mros.stone"
        minSdk = 26
        targetSdk = 35
        versionCode = part("major") * 1_000_000 + part("minor") * 10_000 + patch
        versionName = "${part("major")}.${part("minor")}.$patch"
    }

    // Imzo kaliti repoda saqlanmaydi: STONE_KEYSTORE (fayl yo'li) va STONE_KEYSTORE_PASS muhitdan olinadi
    val key = System.getenv("STONE_KEYSTORE")
    signingConfigs {
        if (key != null) create("stone") {
            storeFile = file(key)
            storePassword = System.getenv("STONE_KEYSTORE_PASS")
            keyAlias = "stone"
            keyPassword = System.getenv("STONE_KEYSTORE_PASS")
            storeType = "pkcs12"
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("stone")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    testImplementation("junit:junit:4.13.2")
}

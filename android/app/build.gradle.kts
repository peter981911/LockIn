plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val ciRunNumber = System.getenv("BUILD_NUMBER")?.toIntOrNull()
val appVersionCode = if (ciRunNumber != null && ciRunNumber > 0) ciRunNumber + 10 else 4
val appVersionName = if (ciRunNumber != null && ciRunNumber > 0) "1.3.$ciRunNumber" else "1.3.0"

val keystoreFilePath = System.getenv("KEYSTORE_FILE")
val keystorePass = System.getenv("KEYSTORE_PASS")
val keystoreAlias = System.getenv("KEY_ALIAS")
val keystoreKeyPass = System.getenv("KEY_PASS")
val hasFixedKeystore =
    !keystoreFilePath.isNullOrBlank() &&
        !keystorePass.isNullOrBlank() &&
        !keystoreAlias.isNullOrBlank() &&
        !keystoreKeyPass.isNullOrBlank() &&
        file(keystoreFilePath).exists()

android {
    namespace = "com.lockin.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.lockin.app"
        minSdk = 26
        targetSdk = 34
        versionCode = appVersionCode
        versionName = appVersionName

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        if (hasFixedKeystore) {
            create("fixedDebug") {
                storeFile = file(keystoreFilePath!!)
                storePassword = keystorePass
                keyAlias = keystoreAlias
                keyPassword = keystoreKeyPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (hasFixedKeystore) {
                signingConfigs.getByName("fixedDebug")
            } else {
                signingConfigs.getByName("debug")
            }
        }
        debug {
            applicationIdSuffix = ".debug"
            if (hasFixedKeystore) {
                signingConfig = signingConfigs.getByName("fixedDebug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.3")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    testImplementation("junit:junit:4.13.2")
}

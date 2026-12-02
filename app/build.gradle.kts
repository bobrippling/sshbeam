plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.parcelize")
}

android {
    namespace = "io.github.bobrippling.sshbeam"
    compileSdk = 34

    defaultConfig {
        applicationId = "io.github.bobrippling.sshbeam"
        minSdk = 31
        targetSdk = 34
        versionCode = 15
        versionName = "0.4.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
        viewBinding = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.preference:preference-ktx:1.2.1")
    implementation("androidx.fragment:fragment-ktx:1.8.3")

    // Drop-in replacement for com.jcraft:jsch (same `com.jcraft.jsch` package)
    // that supports the key exchange/cipher/host-key algorithms modern
    // OpenSSH servers actually offer.
    implementation("com.github.mwiede:jsch:2.28.9")
}

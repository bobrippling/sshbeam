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
            // hack for release signing
            signingConfig = signingConfigs.getByName("debug")

            isMinifyEnabled = true
            isShrinkResources = true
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
        buildConfig = true
    }

    packaging {
        resources {
            // jsch and bcprov-jdk18on are both multi-release jars that each
            // ship an OSGi bundle manifest under every META-INF/versions/N/
            // directory; none of that OSGi metadata is needed at runtime on
            // Android.
            excludes += "META-INF/versions/*/OSGI-INF/MANIFEST.MF"
        }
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

    // jsch ships ed25519/ed448 support (com.jcraft.jsch.bc.*) against this
    // exact BouncyCastle version as an *optional* dependency (its own pom
    // marks it <optional>true</optional>), since Android/ART doesn't expose
    // those as java.security.Signature algorithms itself. Without this,
    // ssh-ed25519 silently gets excluded from every auth attempt (not
    // rejected by the server - never even offered), regardless of which
    // SftpAuth is used.
    implementation("org.bouncycastle:bcprov-jdk18on:1.87")

    // OpenKeychain's SSH Authentication API: lets a key held in OpenKeychain
    // be used for SSH public-key auth, without SSH Beam ever touching the
    // private key itself. Built by JitPack from open-keychain/open-keychain's
    // sshauthentication-api module (not on Maven Central).
    implementation("com.github.open-keychain.open-keychain:sshauthentication-api:v5.7.1")
}

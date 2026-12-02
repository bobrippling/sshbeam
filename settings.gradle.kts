pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // OpenKeychain's SSH Authentication API isn't published to Maven
        // Central; JitPack builds it straight from the open-keychain/open-keychain
        // GitHub repo (sshauthentication-api module).
        maven { url = uri("https://jitpack.io") }
    }
}

rootProject.name = "SSH Beam"
include(":app")

import java.util.Properties

plugins {
    id("com.android.application")
}

val keyFile = rootProject.file("key.properties")

android {
    namespace = "com.tgwgroup.rearcharge.lsp"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.tgwgroup.MiRearScreenSwitcher.rearcharge.lsp"
        minSdk = 34
        targetSdk = 35
        versionCode = 2026
        versionName = "1.3.8"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { aidl = true }
    sourceSets.getByName("main").aidl.srcDir("../rear-api/aidl")
    sourceSets.getByName("main").java.srcDir("../rear-api/java")
    signingConfigs {
        if (keyFile.exists()) {
            val keys = Properties().apply { keyFile.inputStream().use { load(it) } }
            create("release") {
                keyAlias = keys.getProperty("keyAlias")
                keyPassword = keys.getProperty("keyPassword")
                storeFile = rootProject.project(":app").file(keys.getProperty("storeFile"))
                storePassword = keys.getProperty("storePassword")
            }
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.getByName(if (keyFile.exists()) "release" else "debug")
        }
    }
}

dependencies {
    // Only the Java API is needed at compile time. LSPosed supplies it in the host process.
    compileOnly(files("libs/libxposed-api-101.0.1.jar"))
}

providers.gradleProperty("sharedReleaseSigningScript").orNull?.let { path ->
    val script = rootProject.project(":app").file(path)
    require(script.isFile) { "External release signing script is unavailable" }
    apply(from = script)
}

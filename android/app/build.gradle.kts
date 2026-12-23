import java.util.Properties
import java.io.FileInputStream

plugins {
    id("com.android.application")
    id("kotlin-android")
    // The Flutter Gradle Plugin must be applied after the Android and Kotlin Gradle plugins.
    id("dev.flutter.flutter-gradle-plugin")
}

val keystoreProperties = Properties()
val keystorePropertiesFile = rootProject.file("key.properties")
if (keystorePropertiesFile.exists()) {
    keystoreProperties.load(FileInputStream(keystorePropertiesFile))
}

android {
    namespace = "com.tgwgroup.MiRearScreenSwitcher"
    compileSdk = flutter.compileSdkVersion
    ndkVersion = "27.0.12077973"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    kotlinOptions {
        jvmTarget = JavaVersion.VERSION_11.toString()
    }

    defaultConfig {
        applicationId = "com.tgwgroup.MiRearScreenSwitcher.rearcharge"
        minSdk = 24  // Shizuku需要最低24
        targetSdk = flutter.targetSdkVersion
        versionCode = flutter.versionCode
        versionName = flutter.versionName
    }
    
    // Shizuku需要
    buildFeatures {
        aidl = true
        buildConfig = true
    }
    sourceSets.getByName("main").aidl.srcDir("../rear-api/aidl")
    sourceSets.getByName("main").java.srcDir("../rear-api/java")
    // Ship the entry point and META-INF/xposed metadata in the main APK only.
    sourceSets.getByName("main").java.srcDir("../lsp/src/main/java")
    sourceSets.getByName("main").resources.srcDir("../lsp/src/main/resources")
    
    lint {
        disable.add("Instantiatable")
    }

    signingConfigs {
        // 仅当 key.properties 存在时才创建 release 签名配置，避免空值强制转换报错
        if (keystorePropertiesFile.exists()) {
            create("release") {
                keyAlias = keystoreProperties["keyAlias"] as String
                keyPassword = keystoreProperties["keyPassword"] as String
                storeFile = keystoreProperties["storeFile"]?.let { file(it) }
                storePassword = keystoreProperties["storePassword"] as String
            }
        }
    }

    buildTypes {
        release {
            signingConfig = if (keystorePropertiesFile.exists()) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    // V20: NDK and CMake configuration
    
}

flutter {
    source = "../.."
}

// Allow a pre-fetched copy of the official artifacts for offline builds.
providers.gradleProperty("libsuMavenRepo").orNull?.let { localRepo ->
    val localLibsu = repositories.maven {
        url = uri(localRepo)
        content { includeGroup("com.github.topjohnwu.libsu") }
    }
    repositories.exclusiveContent {
        forRepositories(localLibsu)
        filter { includeGroup("com.github.topjohnwu.libsu") }
    }
}

dependencies {
    // Loaded by LSPosed in the rear display host. Never bundle the framework itself.
    compileOnly(files("../lsp/libs/libxposed-api-101.0.1.jar"))

    // Shizuku API
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")

    // User-initiated direct root binding. The service module brings in libsu core.
    implementation("com.github.topjohnwu.libsu:service:6.0.0")
}

// Optional external signing script; credentials remain outside the repository.
providers.gradleProperty("sharedReleaseSigningScript").orNull?.let { path ->
    val script = file(path)
    require(script.isFile) { "External release signing script is unavailable" }
    apply(from = script)
}

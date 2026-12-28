import java.util.Properties

plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.compose")
    kotlin("plugin.serialization")
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) file.inputStream().use(::load)
}
val keystoreProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.isFile) file.inputStream().use(::load)
}
val configuredGithubRepo: String = (
    project.findProperty("githubRepo") as String?
        ?: System.getenv("GITHUB_REPOSITORY")
        ?: localProps.getProperty("github.repo")
        ?: "yhyzgn/autoflow"
    ).trim()
val configuredVersionCode: Int = (
    (project.findProperty("versionCode") as String?)?.toIntOrNull()
        ?: System.getenv("AUTOFLOW_VERSION_CODE")?.toIntOrNull()
        ?: 1
    )
val configuredVersionName: String = (
    project.findProperty("versionName") as String?
        ?: System.getenv("AUTOFLOW_VERSION_NAME")
        ?: "0.1.0"
    ).trim().ifEmpty { "0.1.0" }
val releaseStoreFile = (
    keystoreProps.getProperty("storeFile")
        ?: System.getenv("AUTOFLOW_KEYSTORE_PATH")
    )?.trim()?.takeIf { it.isNotEmpty() }?.let { rootProject.file(it) }
val releaseStorePassword = (
    keystoreProps.getProperty("storePassword")
        ?: System.getenv("AUTOFLOW_KEYSTORE_PASSWORD")
    )?.takeIf { it.isNotEmpty() }
val releaseKeyAlias = (
    keystoreProps.getProperty("keyAlias")
        ?: System.getenv("AUTOFLOW_KEY_ALIAS")
    )?.takeIf { it.isNotEmpty() }
val releaseKeyPassword = (
    keystoreProps.getProperty("keyPassword")
        ?: System.getenv("AUTOFLOW_KEY_PASSWORD")
    )?.takeIf { it.isNotEmpty() }
val hasReleaseSigning = releaseStoreFile != null &&
    releaseStoreFile.isFile &&
    releaseStorePassword != null &&
    releaseKeyAlias != null &&
    releaseKeyPassword != null
val escapedGithubRepo = configuredGithubRepo.replace("\\", "\\\\").replace("\"", "\\\"")

android {
    namespace = "dev.neo.autoflow"
    compileSdk = 36
    buildToolsVersion = "36.1.0"

    defaultConfig {
        applicationId = "dev.neo.autoflow"
        minSdk = 26
        targetSdk = 36
        versionCode = configuredVersionCode
        versionName = configuredVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "GITHUB_REPO", "\"$escapedGithubRepo\"")
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Production signing must be supplied via CI / local untracked keystore properties.
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    splits {
        abi {
            val tasks = gradle.startParameter.taskNames
            isEnable = tasks.any { it.contains("Release", ignoreCase = true) } &&
                tasks.none { it.contains("Debug", ignoreCase = true) }
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
            isUniversalApk = true
        }
    }
    packaging {
        resources {
            excludes += setOf(
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
                "META-INF/BCKEY.DSA",
                "META-INF/BCKEY.SF",
                "META-INF/BC1024KE.DSA",
                "META-INF/BC1024KE.SF",
                "META-INF/BC2048KE.DSA",
                "META-INF/BC2048KE.SF",
            )
        }
    }
}

kotlin { jvmToolchain(21) }

dependencies {
    implementation(project(":core"))
    val composeBom = platform("androidx.compose:compose-bom:2025.10.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.work:work-runtime-ktx:2.10.5")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1")
    implementation("org.conscrypt:conscrypt-android:2.5.3")
    implementation("org.bouncycastle:bcpkix-jdk15to18:1.81")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.compose.ui:ui-tooling-preview")
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

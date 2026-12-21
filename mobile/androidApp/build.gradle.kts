plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

val resolvedAppVersion: String = providers.gradleProperty("tuduAppVersion").orNull
    ?.trim()
    ?.takeIf { it.isNotEmpty() }
    ?: run {
        val packageJson = rootProject.file("../package.json")
        if (packageJson.isFile) {
            Regex(""""version"\s*:\s*"([^"]+)"""")
                .find(packageJson.readText())
                ?.groupValues
                ?.get(1)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        } else {
            null
        }
    }
    ?: "0.4.0"

val resolvedVersionCode: Int = run {
    val parts = Regex("""^(\d+)\.(\d+)\.(\d+)""").find(resolvedAppVersion)?.groupValues
    if (parts != null) {
        val major = parts[1].toIntOrNull() ?: 0
        val minor = parts[2].toIntOrNull() ?: 0
        val patch = parts[3].toIntOrNull() ?: 0
        (major * 10000 + minor * 100 + patch).coerceAtLeast(1)
    } else {
        1
    }
}

android {
    namespace = "com.hyder.tudu"
    compileSdk {
        version = release(libs.versions.android.compileSdk.get().toInt()) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.hyder.tudu"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = resolvedVersionCode
        versionName = resolvedAppVersion
    }

    val keystorePath = System.getenv("TUDU_KEYSTORE_PATH")
    val keystorePassword = System.getenv("TUDU_KEYSTORE_PASSWORD")
    val keystoreAlias = System.getenv("TUDU_KEY_ALIAS")
    val keystoreKeyPassword = System.getenv("TUDU_KEY_PASSWORD")
    val hasReleaseSigning = !keystorePath.isNullOrBlank() &&
        file(keystorePath).exists() &&
        !keystorePassword.isNullOrBlank() &&
        !keystoreAlias.isNullOrBlank() &&
        !keystoreKeyPassword.isNullOrBlank()

    signingConfigs {
        create("release") {
            if (hasReleaseSigning) {
                storeFile = file(keystorePath!!)
                storePassword = keystorePassword
                keyAlias = keystoreAlias
                keyPassword = keystoreKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":composeApp"))
    implementation(project(":shared"))
    implementation(project(":core:designsystem"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.work.runtime)
    testImplementation(libs.kotlin.test.junit)
}

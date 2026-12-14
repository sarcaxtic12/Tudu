plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKmpLibrary)
}

kotlin {
    jvm()

    android {
        namespace = "com.hyder.tudu.shared"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
    }

    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            // Pure Kotlin domain contracts; platform/network deps added in Phases 1–3.
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}

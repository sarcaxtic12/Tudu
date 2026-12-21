plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKmpLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room3)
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

val generateAppBuildInfo = tasks.register("generateAppBuildInfo") {
    val outputDir = layout.buildDirectory.dir("generated/tuduVersion/commonMain/kotlin")
    val versionName = resolvedAppVersion
    inputs.property("versionName", versionName)
    outputs.dir(outputDir)
    doLast {
        val targetFile = outputDir.get().file("com/hyder/tudu/app/AppBuildInfo.kt").asFile
        targetFile.parentFile.mkdirs()
        targetFile.writeText(
            """
            |package com.hyder.tudu.app
            |
            |object AppBuildInfo {
            |    const val VERSION_NAME: String = "$versionName"
            |    const val DISPLAY_VERSION: String = "v$versionName"
            |}
            |""".trimMargin(),
        )
    }
}

kotlin {
    jvm()

    android {
        namespace = "com.hyder.tudu.composeapp"
        compileSdk {
            version = release(libs.versions.android.compileSdk.get().toInt()) {
                minorApiLevel = 1
            }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        androidResources {
            enable = true
        }
    }

    listOf(
        iosArm64(),
        iosSimulatorArm64(),
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
        }
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(generateAppBuildInfo)
            dependencies {
                implementation(project(":shared"))
                implementation(project(":core:designsystem"))
                implementation(libs.compose.runtime)
                implementation(libs.compose.ui)
                implementation(libs.compose.foundation)
                implementation(libs.compose.animation)
                implementation(libs.compose.components.resources)
                implementation(libs.navigationevent.compose)
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.androidx.room3.runtime)
                implementation(libs.androidx.sqlite.bundled)
            }
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.work.runtime)
        }
        jvmTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.mock)
        }
    }
}

room3 {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    add("kspAndroid", libs.androidx.room3.compiler)
    add("kspJvm", libs.androidx.room3.compiler)
    add("kspIosArm64", libs.androidx.room3.compiler)
    add("kspIosSimulatorArm64", libs.androidx.room3.compiler)
}

tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showExceptions = true
        showCauses = true
    }
}

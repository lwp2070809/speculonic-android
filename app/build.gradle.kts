import java.io.FileInputStream
import java.util.Properties
import com.android.build.api.variant.FilterConfiguration.FilterType.ABI
import com.android.build.api.variant.VariantOutputConfiguration.OutputType

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.google.ksp)
    alias(libs.plugins.google.hilt)
    id("io.gitlab.arturbosch.detekt") version "1.23.8"
}

android {
    namespace = "de.lwp2070809.speculonic"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    val supportedAbis = listOf("arm64-v8a", "x86_64")
    val injectedAbi = project.findProperty("android.injected.build.abi")?.toString()

    defaultConfig {
        applicationId = "de.lwp2070809.speculonic"
        minSdk = 33
        targetSdk = 37
        versionCode = 3
        versionName = "0.10.2"

        if (!injectedAbi.isNullOrBlank()) {
            ndk {
                val targetAbis = injectedAbi
                    .split(",")
                    .map { it.trim() }
                    .filter { it in supportedAbis }
                abiFilters.addAll(if (targetAbis.isNotEmpty()) targetAbis else supportedAbis)
            }
        }
    }

    if (injectedAbi.isNullOrBlank()) {
        splits {
            abi {
                isEnable = true
                reset()
                include(*supportedAbis.toTypedArray())
                isUniversalApk = true
            }
        }
    }

    packaging {
        jniLibs {
            excludes += listOf("lib/armeabi-v7a/**", "lib/x86/**")
        }
    }

    buildTypes {
        debug {
            isDefault = true
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    flavorDimensions.add("distribution")
    productFlavors {
        create("github") {
            dimension = "distribution"
            isDefault = true

            val localProperties = Properties()
            val localPropertiesFile = rootProject.file("local.properties")
            if (localPropertiesFile.exists()) {
                FileInputStream(localPropertiesFile).use { stream -> localProperties.load(stream) }
            }
            val envGithubRepo = System.getenv("GITHUB_REPO")
            val propGithubRepo = project.findProperty("githubRepo")?.toString()
            val localPropGithubRepo = localProperties.getProperty("githubRepo")

            val githubRepo = envGithubRepo ?: propGithubRepo ?: localPropGithubRepo ?: "lwp2070809/speculonic-android"
            val updateCheckEnabled = githubRepo.isNotEmpty()

            buildConfigField("boolean", "UPDATE_CHECK_ENABLED", updateCheckEnabled.toString())
            buildConfigField("String", "GITHUB_REPO", "\"$githubRepo\"")
        }
        create("fdroid") {
            dimension = "distribution"
            buildConfigField("boolean", "UPDATE_CHECK_ENABLED", "false")
            buildConfigField("String", "GITHUB_REPO", "\"\"")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    androidResources {
        generateLocaleConfig = true
        localeFilters += listOf("en", "b+zh+Hans", "zh-rCN")
    }

    sourceSets {
        getByName("debug") {
            java.directories.add("build/generated/ksp/debug/java")
            assets.directories.add("$projectDir/schemas")
        }
        getByName("release") {
            java.directories.add("build/generated/ksp/release/java")
        }
        val hasLocalExtension = file("${rootDir}/local.gradle.kts").exists()
        getByName("github") {
            if (hasLocalExtension) {
                res.directories.add("build/generated/res/easter-eggs")
            }
        }
    }
}

val abiCodes = mapOf("arm64-v8a" to 2, "x86_64" to 3)

androidComponents {
    onVariants { variant ->
        val isFdroid = variant.flavorName == "fdroid"
        variant.outputs.forEach { output ->
            when (output.outputType) {
                OutputType.ONE_OF_MANY -> {
                    if (isFdroid) {
                        output.enabled.set(false)
                    } else {
                        val name = output.filters.find { it.filterType == ABI }?.identifier
                        val baseAbiCode = abiCodes[name]
                        if (baseAbiCode != null) {
                            output.versionCode.set(baseAbiCode * 1000 + (output.versionCode.get() ?: 0))
                        }
                    }
                }
                OutputType.UNIVERSAL -> {
                    if (!isFdroid) {
                        output.enabled.set(false)
                    }
                }
                OutputType.SINGLE -> Unit
            }
        }
        if (!isFdroid) {
            // AGP 9.5.3 reads the disabled UNIVERSAL output's versionCode for ProcessApplicationManifest,
            // while ProcessMultiApkApplicationManifest compares against the first enabled ONE_OF_MANY split
            // and copies the main manifest verbatim on match. Align UNIVERSAL so every split gets its ABI code.
            val firstEnabledSplitVersionCode = variant.outputs
                .firstOrNull { it.outputType == OutputType.ONE_OF_MANY && it.enabled.get() }
                ?.versionCode
                ?.get()
            if (firstEnabledSplitVersionCode != null) {
                variant.outputs
                    .filter { it.outputType == OutputType.UNIVERSAL }
                    .forEach { it.versionCode.set(firstEnabledSplitVersionCode) }
            }
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}


dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.window.size)
    implementation(libs.androidx.compose.material3.adaptive.navigation.suite)
    implementation(libs.androidx.compose.material3.adaptive.layout)
    implementation(libs.androidx.compose.material3.adaptive.navigation)
    implementation(libs.androidx.compose.material3.adaptive.navigation3)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigationevent)
    implementation(libs.androidx.navigationevent.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.material.icons.core)
    
    
    implementation(libs.io.coil.kt.coil.compose)
    implementation(libs.io.coil.kt.coil.network)
    
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.google.material)
    
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.common)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.datasource.okhttp)
    implementation(libs.androidx.palette)
    implementation(libs.androidx.appcompat)
    implementation(libs.work.ktx)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.documentfile)
    ksp(libs.androidx.room.compiler)
    
    implementation(libs.jaudiotagger)
    
    implementation(libs.google.hilt.android)
    ksp(libs.google.hilt.compiler)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)

    
    implementation(libs.androidx.paging.runtime)
    implementation(libs.androidx.paging.compose)
    implementation(libs.androidx.room.paging)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
}

detekt {
    toolVersion = "1.23.8"
    config.setFrom(files("$rootDir/config/detekt/detekt.yml"))
    buildUponDefaultConfig = true
    allRules = false
    ignoreFailures = false
}


val localGradle = file("${rootDir}/local.gradle.kts")
val isFdroidOnlyTask = gradle.startParameter.taskNames.let { tasks ->
    tasks.isNotEmpty() && tasks.all { it.contains("fdroid", ignoreCase = true) }
}
if (localGradle.exists() && !isFdroidOnlyTask) {
    apply(from = localGradle)
}



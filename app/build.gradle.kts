plugins {
    id("androidbuild.kotlin-common")
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "dev.kaeawc.spectra"
    compileSdk = libs.versions.build.android.compileSdk.get().toInt()
    compileSdkMinor = libs.versions.build.android.compileSdkMinor.get().toInt()
    buildToolsVersion = libs.versions.build.android.buildTools.get()

    defaultConfig {
        applicationId = "dev.kaeawc.spectra"
        minSdk = libs.versions.build.android.minSdk.get().toInt()
        targetSdk = libs.versions.build.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "0.1.0"
    }

    signingConfigs {
        named("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug { isMinifyEnabled = false }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.toVersion(libs.versions.build.java.target.get())
        targetCompatibility = JavaVersion.toVersion(libs.versions.build.java.target.get())
    }
    buildFeatures {
        compose = true
        viewBinding = false
    }
    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
        // JNA's aar also carries ABIs Android no longer runs (and mobile-core has no build for).
        jniLibs { excludes += listOf("lib/armeabi/**", "lib/mips/**", "lib/mips64/**") }
    }
}

dependencies {
    implementation(projects.mobilecore)
    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.core)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.bundles.compose.ui)
    implementation(libs.kotlinx.coroutines.android)

    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.bundles.unit.test)

    coreLibraryDesugaring(libs.desugar)
}

val gradleWorkerJvmArgs = providers.gradleProperty("org.gradle.testWorker.jvmargs").get()

tasks.withType<Test>().configureEach { jvmArgs(gradleWorkerJvmArgs) }

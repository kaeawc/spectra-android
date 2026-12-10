import dev.kaeawc.spectra.build.FetchMobileCore
import dev.kaeawc.spectra.build.UnpackMobileCore
import java.io.File

// The Spectra mobile-core engine (kaeawc/spectra crates/mobile-core) as an Android library: the
// native libraries from its .aar, the UniFFI Kotlin bindings compiled here, and JNA, the bindings'
// runtime. See kaeawc/spectra docs/design/mobile-core-api.md ("Bindings", "Prereleases").
plugins { id("androidbuild.android-library") }

val mobileCoreTag = providers.gradleProperty("spectra.mobileCore.tag")
val mobileCoreLocalDir =
    providers
        .gradleProperty("spectra.mobileCore.localDir")
        .orElse(providers.environmentVariable("SPECTRA_MOBILE_CORE_LOCAL_DIR"))
        .map { it.trim() }
        .filter { it.isNotEmpty() }
val rootDirectory = isolated.rootProject.projectDirectory.asFile

android {
    namespace = "dev.kaeawc.spectra.mobilecore"
    defaultConfig {
        consumerProguardFiles("consumer-rules.pro")
        // Which mobile-core the app was built with, for the UI: the release tag, or "local".
        buildConfigField(
            "String",
            "MOBILE_CORE_SOURCE",
            "\"" + (if (mobileCoreLocalDir.isPresent) "local" else mobileCoreTag.get()) + "\"",
        )
    }
    buildFeatures { buildConfig = true }
}

val fetchMobileCore =
    tasks.register<FetchMobileCore>("fetchMobileCore") {
        description = "Downloads the pinned mobile-core release (or copies a local build)."
        tag.set(mobileCoreTag)
        releaseBaseUrl.set("https://github.com/kaeawc/spectra/releases/download")
        sumsSha256.set(providers.gradleProperty("spectra.mobileCore.sha256sums"))
        localDir.set(
            layout.dir(
                mobileCoreLocalDir.map { path ->
                    File(path).let { if (it.isAbsolute) it else rootDirectory.resolve(path) }
                },
            ),
        )
        outputDir.set(layout.buildDirectory.dir("mobile-core/fetched"))
    }

val unpackMobileCore =
    tasks.register<UnpackMobileCore>("unpackMobileCore") {
        fetched.set(fetchMobileCore.flatMap { it.outputDir })
        jniLibsDir.set(layout.buildDirectory.dir("generated/mobile-core/jniLibs"))
        kotlinDir.set(layout.buildDirectory.dir("generated/mobile-core/kotlin"))
    }

androidComponents {
    onVariants { variant ->
        variant.sources.jniLibs?.addGeneratedSourceDirectory(
            unpackMobileCore,
            UnpackMobileCore::jniLibsDir,
        )
        variant.sources.kotlin?.addGeneratedSourceDirectory(
            unpackMobileCore,
            UnpackMobileCore::kotlinDir,
        )
    }
}

dependencies {
    // The Android artifact: it carries libjnidispatch.so for each ABI.
    api(libs.jna) { artifact { type = "aar" } }
}

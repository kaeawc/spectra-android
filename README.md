# Spectra for Android

The Android app of [Spectra](https://github.com/kaeawc/spectra) Mobile: it watches which hosts each
app on the phone talks to and which of them are trackers. The analysis is Spectra's Rust
`mobile-core` engine (kaeawc/spectra `crates/mobile-core`), linked through its UniFFI Kotlin
bindings; this repository is the Android shell around it.

This first build has no VPN tunnel yet (#8). It creates the engine, shows what it was built with,
registers the installed apps with their declared permissions and network-security-config hosts,
and has an **Exercise network** button that makes real DNS lookups and HTTPS requests and tells
the engine about them.

## Building

Requirements: JDK 27 (Gradle downloads it when missing) and an Android SDK in `$ANDROID_HOME` with
`platforms;android-37.2` and `build-tools;37.0.0`.

| What | Command |
|---|---|
| Debug APK | `./gradlew :app:assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk` |
| Install | `./gradlew :app:installDebug` |
| Unit tests | `./gradlew testDebugUnitTest :build-logic:test` |
| Static analysis | `ci/validate_krit.sh` (findings not in `ci/krit-baseline.xml` fail) |
| Formatting | `ci/validate_ktfmt.sh`, `ci/apply_ktfmt.sh` |

The application id is `dev.kaeawc.spectra`; the launcher activity is
`dev.kaeawc.spectra.MainActivity`.

## mobile-core

`:mobilecore` is the engine as an Android library. Its `fetchMobileCore` task downloads
`SpectraMobileCore.aar` and `spectra_mobile_core.kt` from the kaeawc/spectra prerelease named by
`spectra.mobileCore.tag` in [gradle.properties](gradle.properties), checks them against the
release's `SHA256SUMS`, and checks that file against the digest pinned in
`spectra.mobileCore.sha256sums`. `unpackMobileCore` then adds the `.aar`'s native libraries
(`jni/<abi>/libspectra_mobile_core.so`) and the Kotlin bindings to the module's sources; JNA
(`net.java.dev.jna:jna:5.17.0@aar`) is the bindings' runtime. Moving to a newer prerelease means
changing both properties.

To build against a local spectra checkout instead, build its bindings there
(`make mobile-bindings-android`) and point the build at them:

```
./gradlew :app:assembleDebug -Pspectra.mobileCore.localDir=/path/to/spectra/target/mobile/android
```

`SPECTRA_MOBILE_CORE_LOCAL_DIR` does the same, as does the property in
`~/.gradle/gradle.properties`. The app shows which it was built from (`Build: <tag>` or
`Build: local`).

## The main screen

Compose sets `testTagsAsResourceId`, so each test tag is the node's resource-id for uiautomator:

| Tag | What |
|---|---|
| `main_list` | The scrolling list holding everything below |
| `core_source`, `core_capabilities`, `core_stats`, `core_error`, `intel_info` | The engine card: build, capabilities, packet counts, a start-up error, the tracker dataset and its attribution |
| `consent_card`, `consent_button`, `consent_dialog` | What the VPN and usage-access permissions will be for (nothing is requested yet) |
| `exercise_button` | Exercise network |
| `exercise_results`, `exercise_ingest`, `exercise_result_<host>` | The summary, what the engine was fed, one row per host |
| `findings`, `findings_empty`, `finding_<n>` | The engine's tracker findings |
| `apps_header`, `app_<package>` | The installed apps with a launcher entry |

Without the tunnel the engine sees no packets, so Exercise network writes what the app itself saw
as packets for `Engine.ingestPacket`: each DNS answer, then a TCP handshake to the address
(`app/src/main/kotlin/dev/kaeawc/spectra/net/`). The engine names those flows from the DNS
answers, matches the names against its tracker list and attributes them to Spectra's own uid.

## Project structure

```
app/            the application: Compose UI, the engine session, installed apps, network exercise
mobilecore/     mobile-core: the fetched .aar's native libraries, the UniFFI bindings, JNA
build-logic/    Gradle convention plugins and the mobile-core fetch tasks
ci/             the scripts CI and the git hooks run
```

### Git hooks

`git config core.hooksPath .githooks` runs ktfmt, Krit, ShellCheck, XML and actionlint checks
before each push.

## CI

[.github/workflows/commit.yml](.github/workflows/commit.yml), on pull requests and `main`:

| Job | What |
|---|---|
| Android Platform | `./gradlew tasks`: the build configures |
| Unit Tests | `./gradlew testDebugUnitTest :build-logic:test` |
| Build APK | `./gradlew :app:assembleDebug`, uploads the APK |
| Diff APK from Base | Diffuse against the base commit's APK, as a PR comment |
| Krit | Static analysis with the FIR checks, as SARIF |
| ktfmt, Validate XML, Validate Shell Scripts | Formatting and linters |

## Build and IDE tuning notes

These notes cover the JVM, Gradle and Android Studio settings this repo uses, and why.

### JVM args

#### -XX:+UseG1GC

Every project's performance on G1GC vs ParallelGC seems to have slightly or significant characteristics. It is impossible to reliably test these algorithms with caching enabled due to the variances in network and IO bottlenecks, so I test these algorithms on clean builds with no caching. Android projects have a complicated memory footprint that can grow very quickly and as of JDK 17 most of the issues with G1GC have been fixed. This means that G1GC is the reliable option for returning memory and a good default for Android projects to stick with who aren't going to delve into JVM tuning. Also every JDK version since 17 has released iterations to improve upon G1GC to bring it closer and closer to Parallel's throughput performance levels. I still recommend testing GC algorithms on a case-by-case basis for JVM tuning.

#### -Xmx and -Xms

Since we're on the [GitHub actions free tier we have roughly 16GB of memory available](https://docs.github.com/en/actions/using-github-hosted-runners/using-github-hosted-runners/about-github-hosted-runners#standard-github-hosted-runners-for-public-repositories) in the worker. We therefore have plenty of resources available to us, but profiling shows we just don't use much in this build.

#### -XX:SoftRefLRUPolicyMSPerMB=1

Read my article about [SoftRefLRUPolicyMSPerMB in JVM Builds](https://www.jasonpearson.dev/softreflrupolicymspermb-in-jvm-builds/)

#### No Metaspace Settings

Read my article about [Metaspace in JVM Builds](https://www.jasonpearson.dev/metaspace-in-jvm-builds/) for my reasoning and approach metaspace.

#### -XX:ReservedCodeCacheSize

Read my articles about [CodeCache for JVM Builds](https://www.jasonpearson.dev/codecache-in-jvm-builds/) and [Kotlin JVM arg Inheritance & Defaults](https://www.jasonpearson.dev/kotlin-jvm-args-inheritance-and-defaults/).

#### -XX:+HeapDumpOnOutOfMemoryError

If your build does have an OOM and you want to analyze why it happened you're going to want the heap dump file. Of course you'd have to setup saving this file as a job artifact to make it accessible.

### Gradle properties

The full set lives in [gradle.properties](gradle.properties) with inline commentary. The
performance-relevant choices break down into three groups.

#### Caching

- `org.gradle.caching=true` — the local (and, if configured, remote) build cache. Every task with
  deterministic outputs for the same inputs is skipped on subsequent builds.
- `org.gradle.configuration-cache=true` with `configuration-cache.problems=warn` — caches the whole
  configuration phase, so an unchanged build graph skips configuration entirely.
- `org.gradle.configuration-cache.parallel=true` — loads config cache entries in parallel (Gradle
  8.11+).

#### Parallelism and isolation

- `org.gradle.parallel=true` — runs decoupled projects in parallel.
- `org.gradle.tooling.parallel=true` — turns on the IDE's parallel model fetch during sync
  (Android Studio Quail 1+; see [IDE Sync](#ide-sync)). Ignored by command-line builds.
- `org.gradle.unsafe.isolated-projects=true` — [Isolated Projects](https://docs.gradle.org/current/userguide/isolated_projects.html)
  lets each project configure and produce tooling models in parallel, cached and invalidated
  independently. This is the ceiling that most "parallel sync" advice is chasing, and it is the
  reason the module build files here avoid cross-project `subprojects {}`/`allprojects {}` wiring —
  those blocks are incompatible with it.
- `org.gradle.vfs.watch=true` — file-system watching keeps change detection cheap between builds.
- `kotlin.compiler.execution.strategy=daemon` and `kotlin.incremental=true` — daemon reuse and
  incremental Kotlin compilation.

#### Android / R8

- `android.nonTransitiveRClass=true` — each library's `R` class holds only its own resources,
  shrinking the generated `R` classes across a module graph.
- `android.enableBuildConfigAsBytecode=true` — skips the `BuildConfig` source-gen round trip for
  the one module (`:app`) that enables `BuildConfig` (off by default since AGP 9).
- `android.r8.maxWorkers=2` — bounds R8 parallelism so it coexists with parallel Gradle tasks
  without over-committing memory. R8 full mode is the AGP 9.0+ default.
- The disabled `buildfeatures` (resvalues, shaders) trim work this project never needs.

### Compiler flags

Kotlin compilation is configured once for every module, by the `androidbuild.kotlin-common`
convention plugin.

- `languageVersion` and `jvmTarget` are pinned from the version catalog
  ([gradle/libs.versions.toml](gradle/libs.versions.toml)) rather than the developer's default JDK,
  so `./gradlew` behaves identically across machines.
- The JDK and the bytecode level are separate catalog entries. `build-java-toolchain` (JDK 27, the
  newest release) runs the Gradle daemon ([gradle/gradle-daemon-jvm.properties](gradle/gradle-daemon-jvm.properties))
  and javac/kotlinc; the Foojay resolver downloads it when no local JDK 27 is installed.
  `build-java-target` (25) is the bytecode level javac and kotlinc emit. (Kotlin 2.4 tops out at
  JVM 26; JVM 27 arrives with Kotlin 2.5.)
- `freeCompilerArgs` uses `addAll` (not assignment) so plugin-contributed args — Compose —
  survive alongside the project's `-opt-in` list.
- `coreLibraryDesugaring` is enabled so the app can target a modern JDK while still running on the
  project's `minSdk`.

### Android Studio tuning

[studio.vmoptions](studio.vmoptions): I've included a sample file in this repo with some decent options. Since this is not the only project I work on with Android Studio I set my heap size a bit higher, but otherwise it matches the Gradle & Kotlin Daemon JVM args.

#### IDE sync

The single biggest sync win is **parallel model fetch**: the IDE fetches each project's Tooling
API model in parallel instead of serially. Block reported a ~57% reduction in sync duration from
this one switch in their [Shrinking Elephants](https://engineering.block.xyz/blog/shrinking-elephants)
writeup. How you turn it on has moved around: it began as an experimental IDE setting, then
piggy-backed on `org.gradle.parallel=true`, and since Android Studio Quail 1 (2026.1.2) it is its
own Gradle property, `org.gradle.tooling.parallel=true` in `gradle.properties` — which this repo
sets. (Before Quail 1 Patch 1 that property also required the build to be Isolated-Projects
compatible, which this one is; Patch 1 lifted the requirement.) It pairs naturally with the
Isolated Projects flag documented above.

Beyond that, sync cost scales with how many Gradle projects the IDE has to configure and how much
dependency resolution each one triggers. This repo measured project focusing (Spotlight),
pre-compiled artifact substitution (Artifact Swap), intransitive sync (Fastsync) and dependency
pre-fetching in the android-build template this repo started from; the write-ups and numbers are in
[docs/gradle-ide-sync-experiments.md](docs/gradle-ide-sync-experiments.md).

## License

[MIT](LICENSE)

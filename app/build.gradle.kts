// FridaMusic V3 is based on Mochy Music by realidkroo: https://github.com/realidkroo/mochy-music
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import com.android.build.api.dsl.ApplicationExtension
import java.util.Properties
import java.security.KeyStore
import java.security.MessageDigest
import java.net.URL

val localProperties = Properties()
val localPropertiesFile = rootProject.file("local.properties")
if (localPropertiesFile.exists()) {
    localProperties.load(localPropertiesFile.inputStream())
}
plugins {
    id("com.android.application")
    alias(libs.plugins.hilt)
    alias(libs.plugins.kotlin.ksp)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.protobufPlugin)
    alias(libs.plugins.google.services) apply false
    alias(libs.plugins.firebase.crashlytics) apply false
}

// Use the Google Services plugin's own search paths, including variant-specific JSONs.
val firebaseConfigs = buildMap {
    for (abi in listOf("universal", "arm64", "armeabi", "x86", "x86_64")) {
        for (flavor in listOf("foss", "fdroid", "gms")) {
            for (buildType in listOf("debug", "release", "profileable", "fast")) {
                val variantName = abi + flavor.replaceFirstChar { it.titlecase() } +
                    buildType.replaceFirstChar { it.titlecase() }
                put(variantName, com.google.gms.googleservices.GoogleServicesPlugin
                    .getJsonFiles(buildType, listOf(abi, flavor), projectDir).firstOrNull { it.isFile })
            }
        }
    }
}
if (firebaseConfigs.values.any { it != null }) {
    apply(plugin = "com.google.gms.google-services")
    apply(plugin = "com.google.firebase.crashlytics")

    // The plugins register tasks for every variant, even those without a JSON.
    tasks.withType<com.google.gms.googleservices.GoogleServicesTask>().configureEach {
        val variantName = name.removePrefix("process").removeSuffix("GoogleServices")
            .replaceFirstChar { it.lowercase() }
        if (firebaseConfigs[variantName] == null) {
            enabled = false
            outputDirectory.set(layout.buildDirectory.dir("generated/res/firebaseDisabled/$name"))
        }
    }
    val unconfiguredVariants = firebaseConfigs.filterValues { it == null }.keys.map {
        it.replaceFirstChar { char -> char.titlecase() }
    }
    tasks.configureEach {
        if (name.contains("Crashlytics") && unconfiguredVariants.any { name.contains(it) }) {
            enabled = false
        }
    }
}

// Studio's signed-artifact wizard injects these four properties for this invocation.
// An incomplete IDE override must never fall back to a different signing identity.
val studioSigningProperties = mapOf(
    "STORE_FILE" to "android.injected.signing.store.file",
    "STORE_PASSWORD" to "android.injected.signing.store.password",
    "KEY_ALIAS" to "android.injected.signing.key.alias",
    "KEY_PASSWORD" to "android.injected.signing.key.password",
)
val studioSigning = studioSigningProperties.mapValues { (_, property) -> providers.gradleProperty(property).orNull }
val hasStudioSigning = studioSigning.values.any { it != null }
fun releaseSecret(name: String): String? =
    (if (hasStudioSigning) studioSigning[name] else localProperties.getProperty(name) ?: System.getenv(name))
        ?.takeIf { it.isNotBlank() }
val releaseKeystore = if (hasStudioSigning) {
    studioSigning["STORE_FILE"]?.takeIf { it.isNotBlank() }?.let { file(it) }
} else {
    (localProperties.getProperty("FRIDA_KEYSTORE_FILE") ?: System.getenv("FRIDA_KEYSTORE_FILE"))
        ?.takeIf { it.isNotBlank() }?.let { file(it) } ?: file("keystore/release.keystore")
}
val hasReleaseSigning = releaseKeystore?.isFile == true &&
    listOf("STORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD").all { releaseSecret(it) != null }
val uploadCertSha256 = "4119ca6b90c3c8dbee3e2ea96db508e3270883ab2d03448e3036f97c6606b932"
val playCertSha256 = "f6fd8fa6b3ab3cbea6dbbad3932f38cfe59f8d63b62d8c5c455199f9d7265dce"
val officialApplicationId = "com.jagr.fridamusic"
fun hexToBytes(value: String): ByteArray = value.chunked(2).map { pair -> pair.toInt(16).toByte() }.toByteArray()
fun bytesToCArray(bytes: ByteArray): String =
    if (bytes.isEmpty()) "0" else bytes.joinToString(", ") { value -> "0x%02xu".format(value.toInt() and 0xff) }
fun libreFmStandIn(appId: String, name: String): String = MessageDigest.getInstance("MD5")
    .digest("$appId.librefm.$name".toByteArray()).joinToString("") { value -> "%02x".format(value) }

// local.properties is ignored by Git; a command-line -PfridaDistribution takes precedence.
val fridaDistribution = providers.gradleProperty("fridaDistribution").orNull
    ?: localProperties.getProperty("fridaDistribution") ?: "local"
require(fridaDistribution in setOf("local", "github", "play")) {
    "fridaDistribution must be local, github, or play (received: $fridaDistribution)"
}
require(fridaDistribution != "play" || providers.gradleProperty("nightly").getOrElse("false") != "true") {
    "Play distribution cannot be marked as a Nightly build"
}
val requestedTasks = gradle.startParameter.taskNames.map { it.substringAfterLast(':') }
val releaseArtifactRequested = requestedTasks.any {
    it.equals("assemble", ignoreCase = true) || it.equals("bundle", ignoreCase = true) ||
        (it.contains("Release", ignoreCase = true) &&
            (it.startsWith("assemble", ignoreCase = true) ||
                it.startsWith("bundle", ignoreCase = true) ||
                it.startsWith("package", ignoreCase = true) ||
                (hasStudioSigning && it.contains("Bundle", ignoreCase = true))))
}
require(!releaseArtifactRequested || hasReleaseSigning) {
    "Release artifact requires the four Android Studio signing fields, or FRIDA_KEYSTORE_FILE (default app/keystore/release.keystore) and STORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD"
}
val actualUploadCertSha256 = if (hasReleaseSigning) runCatching {
    val ks = KeyStore.getInstance(
        providers.gradleProperty("android.injected.signing.store.type").orNull
            ?.takeIf { hasStudioSigning && it.isNotBlank() } ?: KeyStore.getDefaultType()
    )
    releaseKeystore!!.inputStream().use { ks.load(it, releaseSecret("STORE_PASSWORD")!!.toCharArray()) }
    val alias = releaseSecret("KEY_ALIAS")!!
    check(ks.isKeyEntry(alias))
    check(ks.getKey(alias, releaseSecret("KEY_PASSWORD")!!.toCharArray()) != null)
    MessageDigest.getInstance("SHA-256").digest(ks.getCertificate(alias).encoded)
        .joinToString("") { "%02x".format(it) }
}.getOrNull() else null
require(!releaseArtifactRequested || actualUploadCertSha256 == uploadCertSha256) {
    "Release keystore could not be opened or does not match the official FridaMusic upload certificate"
}
// Studio may invoke auxiliary or abbreviated bundle tasks. The selected profile is
// explicit; an AAB task name does not select a distribution or publish anything.
require(fridaDistribution != "play" || requestedTasks.none {
    it.equals("assemble", ignoreCase = true) ||
        (it.startsWith("assemble", ignoreCase = true) && it.contains("Release", ignoreCase = true))
}) { "Release APKs use -PfridaDistribution=github; Play release artifacts use bundleUniversalGmsRelease" }
require(System.getenv("GITHUB_ACTIONS") != "true" || fridaDistribution != "local" || requestedTasks.none {
    it.startsWith("assemble", ignoreCase = true) || it.startsWith("bundle", ignoreCase = true)
}) { "CI artifact builds require an explicit -PfridaDistribution=github or play" }

// Manifest merger parses tools:node before replacing placeholders. Generate a
// profile-specific manifest only for Play; keep the checked-in manifests for LOCAL/GITHUB.
fun playManifestWithoutInstallPermission(source: File, needle: String, replacement: String, target: File): File {
    val original = source.readText()
    require(original.indexOf(needle) >= 0 && original.indexOf(needle) == original.lastIndexOf(needle)) {
        "Expected one install permission marker in ${source.name}"
    }
    val updated = original.replace(needle, replacement)
    target.parentFile.mkdirs()
    if (!target.exists() || target.readText() != updated) target.writeText(updated)
    return target
}
val playMainManifest = if (fridaDistribution == "play") playManifestWithoutInstallPermission(
    file("src/main/AndroidManifest.xml"),
    "<uses-permission android:name=\"android.permission.REQUEST_INSTALL_PACKAGES\" />",
    "<uses-permission android:name=\"android.permission.REQUEST_INSTALL_PACKAGES\" tools:node=\"remove\" />",
    layout.buildDirectory.file("generated/play-manifest/main/AndroidManifest.xml").get().asFile,
) else null
extensions.configure<ApplicationExtension> {
    if (fridaDistribution == "play") {
        sourceSets.getByName("main").manifest.srcFile(playMainManifest!!)
    }
    namespace = "com.mochyy.mochymusic"
    compileSdk = 37
    ndkVersion = "27.0.12077973"

    defaultConfig {
        applicationId = officialApplicationId
        minSdk = 24
        targetSdk = 37
        versionCode = 34
        versionName = "3.0.0"
        buildConfigField("String", "FRIDA_DISTRIBUTION", "\"$fridaDistribution\"")
        // Public Play licensing key only. Keep private Developer API credentials on a server.
        val supportKey = localProperties.getProperty("FRIDA_PLAY_BILLING_PUBLIC_KEY")
            ?: System.getenv("FRIDA_PLAY_BILLING_PUBLIC_KEY") ?: ""
        require(supportKey.isEmpty() || supportKey.matches(Regex("[A-Za-z0-9+/=]+"))) {
            "FRIDA_PLAY_BILLING_PUBLIC_KEY must be a base64 Play licensing public key"
        }
        require(fridaDistribution != "play" || !releaseArtifactRequested || supportKey.isNotEmpty()) {
            "Play release requires FRIDA_PLAY_BILLING_PUBLIC_KEY from local.properties or the environment"
        }
        buildConfigField("String", "FRIDA_PLAY_BILLING_PUBLIC_KEY", "\"$supportKey\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true

        // LastFM API keys from local.properties locally, GitHub Secrets on CI. never commit them
        val lastFmKey = localProperties.getProperty("LASTFM_API_KEY") ?: System.getenv("LASTFM_API_KEY") ?: ""
        val lastFmSecret = localProperties.getProperty("LASTFM_SECRET") ?: System.getenv("LASTFM_SECRET") ?: ""

        buildConfigField("String", "LASTFM_API_KEY", "\"$lastFmKey\"")
        buildConfigField("String", "LASTFM_SECRET", "\"$lastFmSecret\"")

        // the module store key stays out of BuildConfig/DEX and goes straight into a generated native C++ header with a per-build mask
        val storeKey = localProperties.getProperty("MODULE_STORE_KEY") ?: System.getenv("MODULE_STORE_KEY") ?: ""
        // Play distributes its own app-signing certificate; GitHub APKs use the upload certificate.
        val installedCertSha256 = if (fridaDistribution == "play") playCertSha256 else actualUploadCertSha256
        val expectedCertBytes = installedCertSha256?.let { hex -> hexToBytes(hex) } ?: ByteArray(0)
        val storeKeyBytes = storeKey.toByteArray(Charsets.UTF_8)
        val storeGuardDir = layout.buildDirectory.dir("generated/store_guard").get().asFile
        storeGuardDir.mkdirs()
        fun deriveMask(seed: String, length: Int): ByteArray {
            if (length <= 0) return ByteArray(0)
            val out = ByteArray(length)
            val sha = MessageDigest.getInstance("SHA-256")
            var offset = 0
            var block = 0
            while (offset < length) {
                val digest = sha.digest("$seed#$block".toByteArray(Charsets.UTF_8))
                val take = minOf(digest.size, length - offset)
                System.arraycopy(digest, 0, out, offset, take)
                offset += take
                block++
            }
            return out
        }
        val keyMask = deriveMask("store-key:${storeKey.length}:${storeKey.hashCode()}", storeKeyBytes.size)
        val maskedKey = ByteArray(storeKeyBytes.size) { i ->
            ((storeKeyBytes[i].toInt() xor keyMask[i].toInt() xor (i * 0x5A + 0xA5)) and 0xff).toByte()
        }
        val certMask = deriveMask("store-cert:${expectedCertBytes.contentHashCode()}", 32)
        val maskedCert = ByteArray(32) { i ->
            val raw = if (i < expectedCertBytes.size) expectedCertBytes[i].toInt() else 0
            ((raw xor certMask[i].toInt() xor (i * 0x3D + 0x71)) and 0xff).toByte()
        }
        val headerContent = buildString {
            appendLine("#pragma once")
            appendLine("#include <cstddef>")
            appendLine("#include <cstdint>")
            appendLine("namespace {")
            appendLine("constexpr size_t kStoreKeyLen = ${storeKeyBytes.size}u;")
            appendLine("constexpr uint8_t kStoreMask[${maxOf(1, keyMask.size)}] = { ${bytesToCArray(keyMask)} };")
            appendLine("constexpr uint8_t kStoreData[${maxOf(1, maskedKey.size)}] = { ${bytesToCArray(maskedKey)} };")
            appendLine("constexpr int kRequireReleasePackage = ${if (hasReleaseSigning) 1 else 0};")
            appendLine("constexpr int kHasExpectedCert = ${if (expectedCertBytes.size == 32) 1 else 0};")
            appendLine("constexpr uint8_t kExpectedCertMask[32] = { ${bytesToCArray(certMask)} };")
            appendLine("constexpr uint8_t kExpectedCertData[32] = { ${bytesToCArray(maskedCert)} };")
            appendLine("}")
        }
        val headerFile = File(storeGuardDir, "store_guard_data.h")
        if (!headerFile.exists() || headerFile.readText() != headerContent) {
            headerFile.writeText(headerContent)
        }
        externalNativeBuild {
            cmake {
                arguments += "-DSTORE_GUARD_DIR=${storeGuardDir.absolutePath}"
            }
        }

        // libre.fm the same way, it takes any 32 character key and never checks the secret, so a build without its own like a fork or a ci run with no secrets gets one made from the app id instead of losing libre.fm
        val libreFmKey = localProperties.getProperty("LIBREFM_API_KEY")
            ?: System.getenv("LIBREFM_API_KEY")?.takeIf { it.isNotEmpty() } ?: libreFmStandIn(officialApplicationId, "key")
        val libreFmSecret = localProperties.getProperty("LIBREFM_SECRET")
            ?: System.getenv("LIBREFM_SECRET")?.takeIf { it.isNotEmpty() } ?: libreFmStandIn(officialApplicationId, "secret")
        buildConfigField("String", "LIBREFM_API_KEY", "\"$libreFmKey\"")
        buildConfigField("String", "LIBREFM_SECRET", "\"$libreFmSecret\"")

        // the discord app mochy signs in throught, discord sends the login back to the discord callback so the manifest needs the id too, and without one the discord page says so instead of opening a login that can't come back
        // Public Android application ID. Desktop uses a different Discord application.
        val officialDiscordClientId = "1581928545775648800"
        val discordClientId = localProperties.getProperty("DISCORD_CLIENT_ID")
            ?.takeIf { it == officialDiscordClientId }
            ?: System.getenv("DISCORD_CLIENT_ID")?.takeIf { it == officialDiscordClientId }
            ?: officialDiscordClientId
        buildConfigField("String", "DISCORD_CLIENT_ID", "\"$discordClientId\"")
        manifestPlaceholders["discordRedirectScheme"] =
            if (discordClientId.isNotBlank()) "discord-$discordClientId" else "fridamusic-discord-unset"

        // OneDrive keeps its registered callback; Dropbox uses its own official app callback.
        val backupRedirectScheme = "mochy-backup"
        val dropboxRedirectScheme = "fridamusic-backup"
        val modulesRedirectScheme = "mochy-modules"
        manifestPlaceholders["backupRedirectScheme"] = backupRedirectScheme
        manifestPlaceholders["dropboxRedirectScheme"] = dropboxRedirectScheme
        manifestPlaceholders["modulesRedirectScheme"] = modulesRedirectScheme
        buildConfigField("String", "DROPBOX_REDIRECT_URI", "\"$dropboxRedirectScheme://dropbox\"")
        buildConfigField("String", "ONEDRIVE_REDIRECT_URI", "\"$backupRedirectScheme://onedrive\"")
        buildConfigField("String", "MODULES_REDIRECT_SCHEME", "\"$modulesRedirectScheme\"")

        // the dropbox and microsoft apps cloud backups sign in through (setup in docs/notes/backup.md), a blank one shows "not set up"
        val dropboxAppKey = localProperties.getProperty("DROPBOX_APP_KEY") ?: System.getenv("DROPBOX_APP_KEY") ?: ""
        val oneDriveClientId = localProperties.getProperty("ONEDRIVE_CLIENT_ID") ?: System.getenv("ONEDRIVE_CLIENT_ID") ?: ""
        buildConfigField("String", "DROPBOX_APP_KEY", "\"$dropboxAppKey\"")
        buildConfigField("String", "ONEDRIVE_CLIENT_ID", "\"$oneDriveClientId\"")

//add nightly build label support
        val isNightly = project.hasProperty("nightly") && project.property("nightly") == "true"
        buildConfigField("Boolean", "IS_NIGHTLY", isNightly.toString())

        // when this build's code was made, its commit and not the wall clock so it only changes with the code, the developer space counts issues, commits and releases since then
        val buildTimeMillis = runCatching {
            providers.exec {
                commandLine("git", "log", "-1", "--format=%ct")
                isIgnoreExitValue = true
            }.standardOutput.asText.get().trim().toLong() * 1000L
        }.getOrDefault(0L)
        buildConfigField("long", "BUILD_TIME_MILLIS", "${buildTimeMillis}L")
    }
    

    flavorDimensions += listOf("abi", "variant")
    productFlavors {
        // FOSS variant (default) - self-updating, no Google Play Services
        create("foss") {
            dimension = "variant"
            isDefault = true
            buildConfigField("Boolean", "CAST_AVAILABLE", "false")
        }

        // F-Droid variant - F-Droid policy compliant (strips package install permissions)
        create("fdroid") {
            dimension = "variant"
            buildConfigField("Boolean", "CAST_AVAILABLE", "false")
        }

        // GMS variant - with Google Cast support (requires Google Play Services)
        create("gms") {
            dimension = "variant"
            buildConfigField("Boolean", "CAST_AVAILABLE", "true")
        }
        
        create("universal") {
            dimension = "abi"
            buildConfigField("String", "ARCHITECTURE", "\"universal\"")
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64") }
        }
        create("arm64") {
            dimension = "abi"
            buildConfigField("String", "ARCHITECTURE", "\"arm64\"")
            ndk { abiFilters += "arm64-v8a" }
        }
        create("armeabi") {
            dimension = "abi"
            buildConfigField("String", "ARCHITECTURE", "\"armeabi\"")
            ndk { abiFilters += "armeabi-v7a" }
        }
        create("x86") {
            dimension = "abi"
            buildConfigField("String", "ARCHITECTURE", "\"x86\"")
            ndk { abiFilters += "x86" }
        }
        create("x86_64") {
            dimension = "abi"
            buildConfigField("String", "ARCHITECTURE", "\"x86_64\"")
            ndk { abiFilters += "x86_64" }
        }
    }

    sourceSets {
        getByName("fdroid") {
            java.directories.add("src/foss/kotlin")
            res.directories.add("src/foss/res")
        }
    }

    signingConfigs {
        create("persistentDebug") {
            storeFile = file("persistent-debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = releaseSecret("STORE_PASSWORD")
                keyAlias = releaseSecret("KEY_ALIAS")
                keyPassword = releaseSecret("KEY_PASSWORD")
            }
        }
        getByName("debug") {
            keyAlias = "androiddebugkey"
            keyPassword = "android"
            storePassword = "android"
            storeFile = file("${System.getProperty("user.home")}/.android/debug.keystore")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isCrunchPngs = true
            isDebuggable = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Release artifacts are blocked above unless the original upload key has been verified.
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            // only this build type carries the release key, so only its store guard insists on the release id and certificate
            externalNativeBuild { cmake { arguments += "-DSTORE_GUARD_SIGNED=ON" } }
        }
        debug {
            applicationIdSuffix = ".debug"
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
            if (fridaDistribution == "play") buildConfigField("String", "FRIDA_DISTRIBUTION", "\"local\"")
        }

        // release identical performance with the profiler still attachable, not debuggable is what makes release fast but it locks out studio's profiler and perfetto's app level tracks, so profileable re-opens exactly those and frame timings measured here are the ones users really get, and it installs alongside debug and release under its own application id
        create("profileable") {
            initWith(getByName("release"))
            applicationIdSuffix = ".profileable"
            isProfileable = true
            signingConfig = signingConfigs.getByName("debug")
            if (fridaDistribution == "play") buildConfigField("String", "FRIDA_DISTRIBUTION", "\"local\"")
            // signed with the debug key, so the release-only store guard check would lock it out of the module store
            externalNativeBuild { cmake { arguments -= "-DSTORE_GUARD_SIGNED=ON" } }
            // the provider modules only publish debug and release variants, without this resolving a profileable variant of the providers fails
            matchingFallbacks += listOf("release")
            proguardFiles("proguard-profileable.pro")
        }

        // not debuggable so ART uses the baseline profile, but no r8, so it builds about as fast as debug
        create("fast") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".fast"
            isDebuggable = false
            isProfileable = true
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
            if (fridaDistribution == "play") buildConfigField("String", "FRIDA_DISTRIBUTION", "\"local\"")
            // the provider modules only publish debug and release variants
            matchingFallbacks += listOf("debug")
        }
    }

    if (fridaDistribution == "play") {
        // The Play removal in main applies to release only. Local APK build types
        // restore their installer permission using the existing debug manifest.
        sourceSets.getByName("fast").manifest.srcFile(file("src/debug/AndroidManifest.xml"))
        sourceSets.getByName("profileable").manifest.srcFile(file("src/debug/AndroidManifest.xml"))
    }

    // audio pass's direct usb driver and aaudio exclusive output (app/src/main/cpp)
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
        // the pack sandbox talks to mochy over aidl
        aidl = true
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    lint {
        lintConfig = file("lint.xml")
        warningsAsErrors = false
        abortOnError = false
        checkDependencies = false
    }

    androidResources {
        generateLocaleConfig = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
            keepDebugSymbols += listOf(
                "**/libandroidx.graphics.path.so",
                "**/libdatastore_shared_counter.so"
            )
        }
        resources {
            merges += "/META-INF/{AL2.0,LGPL2.1}"
            merges += "META-INF/NOTICE.md"
            merges += "META-INF/LICENSE.md"
            excludes += "META-INF/CONTRIBUTORS.md"
            excludes += "META-INF/INDEX.LIST"
            excludes += "META-INF/io.netty.versions.properties"
            excludes += "META-INF/*.version"
            excludes += "META-INF/CHANGES"
            excludes += "META-INF/README.md"
            excludes += "META-INF/proguard/**"
            excludes += "META-INF/maven/**"
            excludes += "META-INF/com.android.tools/**"
            excludes += "DebugProbesKt.bin"
            excludes += "google/protobuf/**"
            excludes += "src/google/protobuf/**"
            excludes += "**/*.proto"
        }
    }
}

androidComponents.onVariants { variant ->
    variant.sources.kotlin!!.addStaticSourceDirectory(
        if (firebaseConfigs[variant.name] != null) "src/firebase/kotlin" else "src/noFirebase/kotlin"
    )
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        freeCompilerArgs.add("-Xannotation-default-target=param-property")
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

protobuf {
    protoc {
        artifact = "com.google.protobuf:protoc:${libs.versions.protobuf.get()}"
    }
    generateProtoTasks {
        all().forEach { task ->
            task.builtins {
                create("java") {
                    option("lite")
                }
                create("kotlin") {
                    option("lite")
                }
            }
        }
    }
}

// compose compiler tuning, source information is what makes every composable group emit source position metadata for the layout inspector and in a shipping build it's pure per composition overhead, so keep it on for debug and turn it off for release, and the metrics and reports destinations are opt in with the compose metrics flag then read the compose reports folder for the non skippable composables and unstable parameters
composeCompiler {
    // computed eagerly at configuration time rather than in a provider since reading the start parameter during task execution breaks the configuration cache this project enables, and both release and profileable must strip source info since profileable exists to measure release performance
    val buildingReleaseLike = gradle.startParameter.taskNames.any { name ->
        name.contains("Release", ignoreCase = true) ||
            name.contains("Profileable", ignoreCase = true) ||
            name.contains("Fast", ignoreCase = true)
    }
    includeSourceInformation.set(!buildingReleaseLike)

    if (project.hasProperty("composeMetrics")) {
        metricsDestination.set(layout.buildDirectory.dir("compose-metrics"))
        reportsDestination.set(layout.buildDirectory.dir("compose-reports"))
    }

    // treat these as immutable or stable without annotating them at every declaration site, compose otherwise infers list typed parameters as unstable which under strong skipping downgrades those composables to instance equality and makes them re-run whenever a caller rebuilds the list
    stabilityConfigurationFiles.add(
        rootProject.layout.projectDirectory.file("compose_compiler_config.conf")
    )
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions {
        freeCompilerArgs.addAll(
            "-opt-in=kotlin.RequiresOptIn"
        )
        suppressWarnings.set(false)
    }
}

dependencies {
    implementation("androidx.documentfile:documentfile:1.0.0")
    firebaseConfigs.filterValues { it != null }.keys.forEach { variantName ->
        configurations.maybeCreate("${variantName}Implementation")
        add("${variantName}Implementation", platform(libs.firebase.bom))
        add("${variantName}Implementation", libs.firebase.analytics)
        add("${variantName}Implementation", libs.firebase.crashlytics)
    }
    implementation(libs.guava)
    implementation(libs.coroutines.guava)
    implementation(libs.concurrent.futures)

    implementation(libs.activity)
    implementation(libs.hilt.navigation)
    implementation(libs.datastore)

    implementation(libs.compose.runtime)
    // the profiling build names every composable in system traces, so a slow frame says what it was
    "profileableImplementation"("androidx.compose.runtime:runtime-tracing:1.10.2")
    "profileableImplementation"("androidx.tracing:tracing-perfetto-binary:1.0.1")
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.util)
    // tooling must not ship in release since it pulls in the inspector which keeps composition inspection tables reachable, nothing in main imports it and there are no previews so debug only costs us nothing
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.compose.animation)
    implementation(libs.compose.reorderable)

    implementation(libs.viewmodel)
    implementation(libs.viewmodel.compose)
    implementation(libs.lifecycle.process)

    implementation(libs.material3)
    implementation(libs.palette)
    implementation(libs.materialKolor)

    implementation(libs.appcompat)

    implementation(libs.coil)
    implementation(libs.coil.svg)
    implementation(libs.coil.network.okhttp)

    implementation(libs.shimmer)

    implementation(libs.media3)
    implementation(libs.media3.session)
    implementation(libs.car.app)
    implementation(libs.car.app.projected)
    implementation(libs.androidx.media)
    implementation(libs.media3.hls)
    implementation(libs.media3.dash)
    implementation(libs.media3.ui)
    implementation(libs.media3.okhttp)
    // ffmpeg decodes alac (and flac, opus...) on phones that have no decoder of their own for it
    implementation(libs.media3.ffmpeg)
    // song share videos: decode the background, mix in the song, encode the mp4
    implementation(libs.media3.transformer)
    implementation(libs.media3.effect)

    // Google Cast - only included in GMS flavor (not available in F-Droid/FOSS builds)
    "gmsImplementation"(libs.media3.cast)
    "gmsImplementation"(libs.mediarouter)
    "gmsImplementation"(libs.cast.framework)
    "gmsImplementation"("com.google.android.gms:play-services-auth:22.0.0")
    implementation("com.squareup.okhttp3:okhttp:5.3.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")
    "gmsImplementation"("com.google.android.play:app-update:2.1.0")
    // Billing is confined to GMS; FOSS and F-Droid never resolve the Play client.
    "gmsImplementation"("com.android.billingclient:billing:9.1.0")

    implementation(libs.room.runtime)
    implementation(libs.kuromoji.ipadic)
    implementation(libs.tinypinyin)
    ksp(libs.room.compiler)
    implementation(libs.room.ktx)

    implementation(libs.hilt)
    implementation(libs.jsoup)
    ksp(libs.hilt.compiler)

    implementation(project(":providers:lastfm"))
    implementation(project(":providers:shazamkit"))
    implementation(project(":modules:api"))
    implementation(project(":modules:pack"))
    implementation(project(":modules:monochrome"))
    implementation(project(":modules:jiosaavn"))
    implementation(project(":modules:bridge"))


    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.json)

    // Protobuf for message serialization (lite version for Android)
    implementation(libs.protobuf.javalite)
    implementation(libs.protobuf.kotlin.lite)

    coreLibraryDesugaring(libs.desugaring)
    implementation(libs.timber)
    implementation(libs.smoothCorner)
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation(libs.work.runtime.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.webkit)

    testImplementation(libs.junit)
    androidTestImplementation(libs.junit)
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}

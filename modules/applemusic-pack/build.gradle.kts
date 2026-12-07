import com.android.build.api.dsl.ApplicationExtension
import java.util.Properties

plugins {
    id("com.android.application")
}

val localProperties = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use(::load)
}
fun releaseSecret(name: String): String? = localProperties.getProperty(name) ?: System.getenv(name)
val releaseKeystore = rootProject.file("app/keystore/release.keystore")
val hasReleaseSigning = releaseKeystore.exists() && listOf("STORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD").all { releaseSecret(it) != null }

extensions.configure<ApplicationExtension> {
    namespace = "com.mochyy.mochymusic.pack.applemusic"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.mochyy.mochymusic.pack.applemusic"
        minSdk = 26
        targetSdk = 37
        versionCode = 2
        versionName = "2.0.0"
    }

    signingConfigs {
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
            isMinifyEnabled = false
            signingConfig = if (hasReleaseSigning) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
        debug {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    packaging {
        resources {
            excludes += setOf("META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/*.kotlin_module")
        }
    }
}

kotlin {
    jvmToolchain(21)
}

val packCompiler by configurations.creating

dependencies {
    implementation(project(":modules:api"))
    implementation(project(":modules:bridge"))
    implementation(project(":modules:applemusic"))
    packCompiler(project(":modules:pack"))
}

fun registerPackTask(variant: String, suffix: String, signedFlag: Boolean) {
    val cap = variant.replaceFirstChar { it.uppercase() }
    tasks.register<JavaExec>("compileMochyPack$cap") {
        group = "mochy"
        description = "Builds and compiles the standalone Apple Music .mochypck ($variant)"
        dependsOn("assemble$cap", ":modules:pack:jar")
        classpath = packCompiler
        mainClass.set("com.mochyy.mochymusic.pack.PackCli")
        val apkFile = layout.buildDirectory.file("outputs/apk/$variant/applemusic-pack-$variant.apk")
        val outFile = layout.buildDirectory.file("outputs/mochy-applemusic$suffix.mochypck")
        val copyDir = rootProject.layout.projectDirectory.dir("apk-generated/packs")
        doFirst {
            val resolvedApk = apkFile.get().asFile
            val resolvedOut = outFile.get().asFile
            val cliArgs = mutableListOf(
                "--spec", file("pack.json").absolutePath,
                "--apk", resolvedApk.absolutePath,
                "--out", resolvedOut.absolutePath,
            )
            if (signedFlag) cliArgs += "--signed"
            args = cliArgs
        }
        doLast {
            val src = outFile.get().asFile
            if (src.isFile) {
                val dest = copyDir.file(src.name).asFile
                dest.parentFile?.mkdirs()
                src.copyTo(dest, overwrite = true)
            }
        }
    }
}

registerPackTask("debug", "-debug", signedFlag = true)
registerPackTask("release", "", signedFlag = hasReleaseSigning)

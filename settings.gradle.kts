@file:Suppress("UnstableApiUsage")

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)

    repositories {
        google()
        mavenCentral()
        maven { setUrl("https://jitpack.io") }
        maven { setUrl("https://maven.aliyun.com/repository/public") }
    }
}

rootProject.name = "FridaMusic v3.0"
include(":app")
include(":providers:lastfm")
include(":providers:shazamkit")

// byos module api, compiled .mochypck format, bridge, separate service packs, and kept built-in source modules
include(":modules:api")
include(":modules:pack")
include(":modules:bridge")
include(":modules:applemusic")
include(":modules:applemusic-pack")
include(":modules:spotify")
include(":modules:spotify-pack")
include(":modules:monochrome")
include(":modules:jiosaavn")

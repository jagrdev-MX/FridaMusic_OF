@file:Suppress("UnstableApiUsage")

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)

    repositories {
        google()
        mavenCentral()
        maven { setUrl("https://jitpack.io") }
        maven { setUrl("https://maven.aliyun.com/repository/public") }
    }
}

rootProject.name = "mochy"
include(":app")
include(":providers:lastfm")
include(":providers:shazamkit")

// byos module api, compiled .mochypck format, bridge, and kept built-in source modules
include(":modules:api")
include(":modules:pack")
include(":modules:bridge")
include(":modules:applemusic")
include(":modules:spotify")
include(":modules:monochrome")
include(":modules:jiosaavn")

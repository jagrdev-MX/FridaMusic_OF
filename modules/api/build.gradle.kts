// contract between mochy and its modules/packs; plain kotlin so packs compile independently and cross the bridge cleanly
plugins {
    id("kotlin")
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")
    testImplementation(libs.junit)
}

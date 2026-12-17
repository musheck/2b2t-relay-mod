pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
        maven("https://maven.fabricmc.net/")
        maven("https://maven.kikugie.dev/releases") { name = "KikuGie Releases" }
    }
}

plugins {
    id("dev.kikugie.stonecutter") version "0.10"
    // Applies the right Loom variant for obfuscated (<=1.21.11) and unobfuscated (26.1+) versions.
    id("dev.kikugie.loom-back-compat") version "0.4.3"
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

stonecutter {
    create(rootProject) {
        versions("1.21.4", "1.21.5", "1.21.6", "1.21.7", "1.21.8", "1.21.9", "1.21.10", "1.21.11", "26.1", "26.1.1", "26.1.2", "26.2", "26.3", "26.4", "26.4.1")
        vcsVersion = "26.3"
    }
}

// Version-independent relay client: protocol, crypto, key pinning. Also used by the Zenith plugin.
include("core")

rootProject.name = "2b2t-relay-mod"

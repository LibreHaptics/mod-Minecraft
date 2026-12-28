import groovy.json.JsonSlurper

pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/") { name = "Fabric" }
        maven("https://maven.kikugie.dev/releases") { name = "KikuGie Releases" }
        maven("https://maven-central.storage-download.googleapis.com/maven2") { name = "GoogleMavenCentralMirror" }
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("dev.kikugie.stonecutter") version "0.10.1"
}

@Suppress("UNCHECKED_CAST")
val versionsConfig = JsonSlurper().parse(file("versions.json")) as Map<String, Any>
@Suppress("UNCHECKED_CAST")
val versionEntries = versionsConfig["versions"] as List<Map<String, Any>>

stonecutter {
    kotlinController = true
    centralScript = "build.gradle.kts"

    create(rootProject) {
        for (entry in versionEntries) {
            val mc = entry["mc"].toString()
            val unobf = (entry["unobfuscated"] as? Boolean) == true
            val node = version(mc)
            if (unobf) {
                node.buildscript("build.unobf.gradle.kts")
            }
        }
        vcsVersion = versionsConfig["vcsVersion"].toString()
    }
}

rootProject.name = "librehaptics-minecraft"

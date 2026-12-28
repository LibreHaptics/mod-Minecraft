plugins {
    id("dev.kikugie.stonecutter")
    id("net.fabricmc.fabric-loom-remap") version "1.20.2" apply false
    id("net.fabricmc.fabric-loom") version "1.20.2" apply false
}

stonecutter active "1.21.4" /* [SC] DO NOT EDIT */

tasks.register("chiseledBuild") {
    group = "build"
    description = "Runs test and build across every Minecraft version defined in versions.json"
    dependsOn(subprojects.map { "${it.path}:build" })
}

tasks.register("chiseledTest") {
    group = "verification"
    description = "Runs unit tests across every Minecraft version defined in versions.json"
    dependsOn(subprojects.map { "${it.path}:test" })
}

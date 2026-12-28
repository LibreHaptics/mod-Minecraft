import groovy.json.JsonSlurper

plugins {
    id("net.fabricmc.fabric-loom")
    `maven-publish`
}

@Suppress("UNCHECKED_CAST")
val versionsConfig = JsonSlurper().parse(rootProject.file("versions.json")) as Map<String, Any>
@Suppress("UNCHECKED_CAST")
val versionEntries = versionsConfig["versions"] as List<Map<String, Any>>
val mcVersion = stonecutter.current.version
val verEntry = versionEntries.firstOrNull { it["mc"].toString() == mcVersion }
    ?: error("Minecraft version '$mcVersion' not found in versions.json")

val targetJavaVersion = (verEntry["java"] as Number).toInt()
val fabricApiVersion = verEntry["fabricApi"].toString()
val loaderVersion = verEntry["loaderVersion"].toString()
val loaderMin = verEntry["loaderMin"].toString()
val mcDependency = verEntry["minecraftDependency"].toString()
val modVer = rootProject.property("mod_version").toString()
val fullVersion = "$modVer+mc$mcVersion"

version = fullVersion
group = rootProject.property("maven_group").toString()

base {
    archivesName.set(rootProject.property("archives_base_name").toString())
}

repositories {
    maven("https://maven-central.storage-download.googleapis.com/maven2") { name = "GoogleMavenCentralMirror" }
    mavenCentral()
}

dependencies {
    minecraft("com.mojang:minecraft:$mcVersion")
    implementation("net.fabricmc:fabric-loader:$loaderVersion")
    implementation("net.fabricmc.fabric-api:fabric-api:$fabricApiVersion")

    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.processResources {
    val props = mapOf(
        "mod_version" to fullVersion,
        "minecraft_version" to mcVersion,
        "minecraft_dependency" to mcDependency,
        "java_version" to targetJavaVersion.toString(),
        "loader_version" to loaderMin,
    )
    inputs.properties(props)

    filesMatching(listOf("fabric.mod.json", "librehaptics-minecraft.mixins.json")) {
        expand(props)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(targetJavaVersion)
    options.encoding = "UTF-8"
}

java {
    withSourcesJar()
    sourceCompatibility = JavaVersion.toVersion(targetJavaVersion)
    targetCompatibility = JavaVersion.toVersion(targetJavaVersion)
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("passed", "skipped", "failed")
    }
}

tasks.jar {
    archiveBaseName.set(rootProject.property("archives_base_name").toString())
    archiveVersion.set(fullVersion)
    from(rootProject.file("LICENSE")) {
        rename { "${it}_${base.archivesName.get()}" }
    }
}

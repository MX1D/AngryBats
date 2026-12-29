plugins {
    java
    id("net.fabricmc.fabric-loom") version "1.20.2"
}

group = "net.mx1d"
version = "1.0.0"

fabricApi {
    configureTests {
        createSourceSet = true
        modId = "angrybats_test"
        enableClientGameTests = false
    }
}

dependencies {
    minecraft("com.mojang:minecraft:${property("minecraft_version")}")
    implementation("net.fabricmc:fabric-loader:${property("loader_version")}")
    "gametestImplementation"(fabricApi.module("fabric-gametest-api-v1", property("fabric_version") as String))
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

tasks.processResources {
    val props = mapOf("version" to version)
    inputs.properties(props)
    filesMatching("fabric.mod.json") {
        expand(props)
    }
}

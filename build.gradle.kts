plugins {
    java
    id("com.gradleup.shadow") version "9.6.1"
    id("xyz.jpenilla.run-paper") version "3.1.0"
}

group = "com.minecraftcitiesnetwork"
version = "2.3.0"

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://maven.enginehub.org/repo/")
    maven("https://repo.codemc.io/repository/maven-releases/")
    maven("https://repo.opencollab.dev/main/")
}

// The Vehicles repository is private, so the few types used from its API are declared here by hand.
val vehiclesApi: SourceSet = sourceSets.create("vehiclesApi")

dependencies {
    "vehiclesApiCompileOnly"("io.papermc.paper:paper-api:26.3.build.222-stable")
    "vehiclesApiCompileOnly"("org.jetbrains:annotations:26.0.2")
    compileOnly(vehiclesApi.output)
    compileOnly("io.papermc.paper:paper-api:26.3.build.222-stable")
    compileOnly("org.jetbrains:annotations:26.0.2")
    compileOnly("com.sk89q.worldguard:worldguard-bukkit:7.0.12") {
        isTransitive = false
    }
    compileOnly("com.sk89q.worldguard:worldguard-core:7.0.12") {
        isTransitive = false
    }
    compileOnly("com.sk89q.worldedit:worldedit-bukkit:7.3.0") {
        isTransitive = false
    }
    compileOnly("com.sk89q.worldedit:worldedit-core:7.3.0") {
        isTransitive = false
    }
    compileOnly("com.github.retrooper:packetevents-spigot:2.14.0") {
        exclude(group = "net.kyori")
    }
    compileOnly("org.geysermc.floodgate:api:2.2.5-SNAPSHOT")
    implementation("org.spongepowered:configurate-yaml:4.2.0")
    testImplementation("io.papermc.paper:paper-api:26.3.build.222-stable")
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.11.3")
}

tasks {
    shadowJar {
        archiveClassifier.set("")
        relocate("org.spongepowered.configurate", "com.minecraftcitiesnetwork.directions.libs.configurate")
        relocate("org.yaml.snakeyaml", "com.minecraftcitiesnetwork.directions.libs.snakeyaml")
    }

    build {
        dependsOn(shadowJar)
    }

    test {
        useJUnitPlatform()
    }

    // `./gradlew runServer` starts Paper 26.3 in run/ with WorldGuard, WorldEdit and PacketEvents.
    runServer {
        minecraftVersion("26.3")
        runDirectory.set(file("run"))
        downloadPlugins {
            // Direct Bukkit builds: Modrinth publishes Fabric jars under the same version numbers.
            url("https://cdn.modrinth.com/data/1u6JkXh5/versions/YFnqiUlL/worldedit-bukkit-7.4.6.jar")
            url("https://cdn.modrinth.com/data/DKY9btbd/versions/9YdeGXiK/worldguard-bukkit-7.0.20.jar")
            url("https://cdn.modrinth.com/data/HYKaKraK/versions/m78nFxYg/packetevents-spigot-2.14.0.jar")
        }
    }
    
    processResources {
        val props = mapOf("version" to version)
        inputs.properties(props)
        filesMatching(listOf("paper-plugin.yml")) {
            expand(props)
        }
    }
}

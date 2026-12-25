plugins {
    id("directions-conventions")
    id("com.gradleup.shadow")
    id("directions-shared-relocation")
    alias(libs.plugins.run.paper)
}

repositories {
    maven("https://maven.enginehub.org/repo/")
    maven("https://repo.codemc.io/repository/maven-releases/")
    maven("https://repo.opencollab.dev/main/")
}

// The Vehicles repository is private, so the few types used from its API are declared here by hand.
val vehiclesApi: SourceSet = sourceSets.create("vehiclesApi")

dependencies {
    "vehiclesApiCompileOnly"(libs.paper.api)
    "vehiclesApiCompileOnly"(libs.annotations)
    compileOnly(vehiclesApi.output)
    compileOnly(libs.paper.api)
    compileOnly(libs.worldguard.bukkit) { isTransitive = false }
    compileOnly(libs.worldguard.core) { isTransitive = false }
    compileOnly(libs.worldedit.bukkit) { isTransitive = false }
    compileOnly(libs.worldedit.core) { isTransitive = false }
    compileOnly(libs.packetevents) { exclude(group = "net.kyori") }
    compileOnly(libs.floodgate.api)
    implementation(libs.configurate.yaml)
    implementation(libs.plugin.infrastructure)
    // Tests compile against it too: some read Adventure text.
    testImplementation(libs.paper.api)
}

tasks {
    build {
        dependsOn(shadowJar)
    }

    // The shaded jar takes the plain name, so the thin jar moves out of the way.
    jar {
        archiveClassifier = "unshaded"
    }

    shadowJar {
        archiveClassifier = ""
        // Relocations live in directions-shared-relocation.
    }

    // `./gradlew compareDrive` says how far the tests' simulated vehicle is from a drive recorded on a server.
    register<JavaExec>("compareDrive") {
        group = "verification"
        description = "Compares a recorded autopilot drive with the simulated vehicle."
        classpath = sourceSets.test.get().runtimeClasspath
        mainClass = "com.minecraftcitiesnetwork.directions.drive.DriveComparison"
        args(providers.gradleProperty("share").getOrElse("0.7"),
                file(providers.gradleProperty("drive").getOrElse("run/plugins/Directions/drives")).path)
    }

    // `./gradlew checkRoads` drives every lane and turn of a world's roads over its save, and says where vehicles stick.
    register<JavaExec>("checkRoads") {
        group = "verification"
        description = "Drives every lane and junction turn with the autopilot over a world save."
        classpath = sourceSets.test.get().runtimeClasspath
        mainClass = "com.minecraftcitiesnetwork.directions.drive.RoadCheck"
        maxHeapSize = "4g"
        val world = providers.gradleProperty("world").getOrElse("Reveille")
        args(file(providers.gradleProperty("roads").getOrElse("run/plugins/Directions/roads/$world.json")).path,
                file(providers.gradleProperty("save").getOrElse("run/$world/dimensions/minecraft/overworld/region")).path,
                layout.buildDirectory.file("reports/road-check/$world.csv").get().asFile.path,
                providers.gradleProperty("sizes").getOrElse("car,long"),
                providers.gradleProperty("area").getOrElse(""))
    }

    // `./gradlew measureLanes` finds the roads with a divider down them in a world save, and where each way's lane runs.
    register<JavaExec>("measureLanes") {
        group = "verification"
        description = "Measures each way's lane on roads with a divider, from a world save."
        classpath = sourceSets.test.get().runtimeClasspath
        mainClass = "com.minecraftcitiesnetwork.directions.drive.LaneMeasure"
        maxHeapSize = "4g"
        val world = providers.gradleProperty("world").getOrElse("Reveille")
        args(file(providers.gradleProperty("roads").getOrElse("road-network/$world.json")).path,
                file(providers.gradleProperty("save").getOrElse("run/$world/dimensions/minecraft/overworld/region")).path,
                file(providers.gradleProperty("out").getOrElse("road-network/${world.lowercase()}-lanes.json")).path)
    }

    // `./gradlew runServer` starts Paper 26.3 in run/ with WorldGuard, WorldEdit and PacketEvents.
    runServer {
        minecraftVersion(libs.versions.minecraft.get())
        runDirectory.set(file("run"))
        downloadPlugins {
            // Direct Bukkit builds: Modrinth publishes Fabric jars under the same version numbers.
            url("https://cdn.modrinth.com/data/1u6JkXh5/versions/YFnqiUlL/worldedit-bukkit-7.4.6.jar")
            url("https://cdn.modrinth.com/data/DKY9btbd/versions/9YdeGXiK/worldguard-bukkit-7.0.20.jar")
            url("https://cdn.modrinth.com/data/HYKaKraK/versions/m78nFxYg/packetevents-spigot-2.14.0.jar")
        }
    }

    processResources {
        val projectVersion = version
        // Declared as an input so a version change re-expands the descriptor.
        inputs.property("version", projectVersion)
        filesMatching("paper-plugin.yml") {
            expand("version" to projectVersion)
        }
    }
}

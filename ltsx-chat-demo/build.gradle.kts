plugins {
    id("net.fabricmc.fabric-loom") version "1.18.4"
}

group = "link.botwmcs"
version = "0.1.0"

repositories { mavenCentral() }
java { toolchain.languageVersion.set(JavaLanguageVersion.of(25)) }

val capture = providers.gradleProperty("capture").isPresent
loom {
    splitEnvironmentSourceSets()
    mods {
        create("ltsxchatdemo") {
            sourceSet("main")
            sourceSet("client")
        }
    }
    runs {
        named("client") {
            runDirectory.set(layout.projectDirectory.dir("run"))
            systemProperties.put("ltsx.demo", "true")
            systemProperties.put("ltsx.capture", capture.toString())
        }
    }
}

tasks.named("runClient") {
    doFirst {
        val options = file("run/options.txt")
        if (!options.exists()) {
            options.parentFile.mkdirs()
            file("demo/options.txt").copyTo(options)
        }
    }
}

dependencies {
    minecraft("com.mojang:minecraft:${property("minecraft_version")}")
    implementation("net.fabricmc:fabric-loader:${property("loader_version")}")
    implementation("net.fabricmc.fabric-api:fabric-api:${property("fabric_api_version")}")
}

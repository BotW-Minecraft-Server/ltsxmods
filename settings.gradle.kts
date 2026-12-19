pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/")
        gradlePluginPortal()
        mavenCentral()
    }
}

rootProject.name = "ltsx-next"
include("ltsxcore", "distribution")

file("modules").listFiles().orEmpty()
    .filter { !it.name.startsWith(".") && it.isDirectory && it.resolve("build.gradle.kts").isFile }
    .sortedBy { it.name }
    .forEach {
        require(it.name.matches(Regex("[a-z][a-z0-9_]{1,63}"))) { "Invalid module ID: ${it.name}" }
        require(it.name != "ltsxcore") { "Reserved module ID: ${it.name}" }
        include(":modules:${it.name}")
    }

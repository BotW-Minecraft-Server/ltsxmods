import net.fabricmc.loom.api.LoomGradleExtensionAPI
import java.security.MessageDigest
import java.util.HexFormat

plugins {
    id("net.fabricmc.fabric-loom") version "1.18.4"
}

val mc = property("minecraft_version").toString()
val loader = property("loader_version").toString()
val fabric = property("fabric_api_version").toString()
val permission = property("fabric_permission_version").toString()
val lp = property("luckperms_version").toString()
val lpFile = property("luckperms_file_id").toString()

allprojects {
    group = "link.botwmcs"
    version = rootProject.property("mod_version").toString()
    repositories {
        mavenCentral()
        maven("https://maven.fabricmc.net/")
    }
}

val platformMods = configurations.create("platformMods") { isTransitive = false }
repositories {
    exclusiveContent {
        forRepository {
            ivy("https://cdn.modrinth.com/data/Vebnzrzj/versions/") {
                patternLayout { artifact("[revision]/[artifact].[ext]") }
                metadataSources { artifact() }
            }
        }
        filter { includeGroup("ltsx.modrinth") }
    }
}
dependencies {
    add(platformMods.name, "net.fabricmc.fabric-api:fabric-api:$fabric")
    add(platformMods.name, "net.fabricmc.fabric-api:fabric-permission-api-v1:$permission")
    add(platformMods.name, "ltsx.modrinth:LuckPerms-Fabric-$lp:$lpFile@jar")
}

val expectedHashes = mapOf(
    "fabric-api-$fabric.jar" to property("fabric_api_sha256").toString(),
    "fabric-permission-api-v1-$permission.jar" to property("fabric_permission_sha256").toString(),
    "LuckPerms-Fabric-$lp-$lpFile.jar" to property("luckperms_sha256").toString()
)
val verifyPlatform = tasks.register("verifyPlatform") {
    group = "verification"
    inputs.files(platformMods)
    inputs.properties(expectedHashes)
    doLast {
        val artifacts = platformMods.files.associateBy { it.name }
        check(artifacts.keys == expectedHashes.keys) { "Unexpected platform artifacts: ${artifacts.keys}" }
        artifacts.forEach { (name, file) ->
            val hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file.readBytes()))
            check(hash == expectedHashes[name]) { "SHA-256 mismatch: $name" }
        }
    }
}

val stagePlatform = tasks.register<Sync>("stagePlatform") {
    dependsOn(verifyPlatform)
    from(platformMods)
    into(layout.buildDirectory.dir("platform"))
    rename("LuckPerms-Fabric-$lp-$lpFile.jar", "LuckPerms-Fabric-$lp.jar")
}

val fabricProjects = subprojects.filter { it.path == ":ltsxcore" || it.path.startsWith(":modules:") }
configure(listOf(rootProject) + fabricProjects) {
    apply(plugin = "net.fabricmc.fabric-loom")
    extensions.configure<JavaPluginExtension> {
        toolchain.languageVersion.set(JavaLanguageVersion.of(25))
    }
    extensions.configure<LoomGradleExtensionAPI> {
        splitEnvironmentSourceSets()
    }
    dependencies {
        add("minecraft", "com.mojang:minecraft:$mc")
        add("implementation", "net.fabricmc:fabric-loader:$loader")
        add("implementation", "net.fabricmc.fabric-api:fabric-api:$fabric")
    }
}

// Loom may resolve other projects during configuration, before a verification task can run.
// Detect a cycle at the point its last edge is declared.
val moduleEdges = fabricProjects.associate { it.path to mutableSetOf<String>() }
fun recordDependency(owner: String, target: String) {
    if (target !in moduleEdges || !moduleEdges.getValue(owner).add(target)) return
    val visited = mutableSetOf<String>()
    val path = mutableListOf(owner)
    fun visit(id: String) {
        path.add(id)
        check(id != owner) {
            "Module dependency cycle: " + path.joinToString(" -> ") { it.substringAfterLast(':') }
        }
        if (visited.add(id)) moduleEdges.getValue(id).forEach(::visit)
        path.removeLast()
    }
    visit(target)
}

configure(fabricProjects) {
    val modId = name
    val modPath = path
    listOf("compileClasspath", "runtimeClasspath", "clientCompileClasspath", "clientRuntimeClasspath").forEach {
        configurations.getByName(it).allDependencies.withType<ProjectDependency>().all {
            recordDependency(modPath, path)
        }
    }
    extensions.configure<LoomGradleExtensionAPI> {
        mods.create(modId) {
            sourceSet("main")
            sourceSet("client")
        }
        // Gradle selects matching subproject tasks too when launched without a leading colon.
        runs.configureEach {
            generateRunConfig.set(false)
            task {
                enabled = false
                group = null
                setDependsOn(emptyList<Any>())
            }
        }
    }
    dependencies {
        if (modId != "ltsxcore") add("implementation", project(":ltsxcore"))
    }
    tasks.withType<JavaCompile>().configureEach {
        options.release.set(25)
        options.encoding = "UTF-8"
    }
    tasks.named<Jar>("jar") { archiveFileName.set("$modId.jar") }
    tasks.named<ProcessResources>("processResources") {
        val tokens = mapOf("version" to project.version.toString(), "minecraft_version" to mc,
            "loader_version" to loader, "fabric_api_version" to fabric, "luckperms_version" to lp)
        inputs.properties(tokens)
        filesMatching("fabric.mod.json") {
            filter { line: String -> tokens.entries.fold(line) { text, (key, value) ->
                text.replace("${'$'}{$key}", value)
            } }
        }
    }
}

// The root has no classes or resources of its own. Launch with the complete mod JARs.
tasks.jar { enabled = false }
sourceSets.matching { it.name == "main" || it.name == "client" }.configureEach {
    runtimeClasspath = configurations.getByName(runtimeClasspathConfigurationName)
}
val modJars = fabricProjects.map { it.tasks.named<Jar>("jar").flatMap { jar -> jar.archiveFile } }
val serverMods = files(stagePlatform).asFileTree.matching {
    include("LuckPerms-Fabric-*.jar", "fabric-permission-api-v1-*.jar")
}
loom {
    runs {
        configureEach {
            preferGradleTask.set(true)
            runDirectory.set(layout.projectDirectory.dir("run/$name"))
            // Loom 没有发行清单。只从自有工程中补齐没有 ltsx:module 入口的模组。
            property("ltsxcore.devModules", fabricProjects.joinToString(",") { it.name })
            task { classpath(modJars) }
        }
        named("server") {
            task {
                dependsOn(stagePlatform)
                classpath(serverMods)
                standardInput = System.`in`
            }
        }
    }
}
tasks.check {
    dependsOn(verifyPlatform, fabricProjects.map { it.tasks.named("check") }, ":distribution:check")
}
tasks.assemble { dependsOn(":distribution:assembleRelease") }

apply(from = "gradle/create-module.gradle.kts")

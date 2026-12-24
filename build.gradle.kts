import net.fabricmc.loom.api.LoomGradleExtensionAPI
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.util.HexFormat
import java.util.Properties
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

plugins {
    id("net.fabricmc.fabric-loom") version "1.18.4"
}

val mc = property("minecraft_version").toString()
val loader = property("loader_version").toString()
val fabric = property("fabric_api_version").toString()
val permission = property("fabric_permission_version").toString()
val lp = property("luckperms_version").toString()
val lpFile = property("luckperms_file_id").toString()
val trinkets = property("trinkets_version").toString()
val trinketsFile = property("trinkets_file_id").toString()

allprojects {
    group = "link.botwmcs"
    version = rootProject.property("mod_version").toString()
    repositories {
        mavenCentral()
        maven("https://maven.fabricmc.net/")
    }
}

val platformMods = configurations.create("platformMods") { isTransitive = false }
val sqlitePackage = configurations.create("sqlitePackage") { isTransitive = false }
val sqlitePins = Properties().apply {
    file("ltsxcore/src/main/resources/ltsx-sqlite.properties").inputStream().use { load(it) }
}
val sqliteVersion = sqlitePins.getProperty("version")
val os = when {
    System.getProperty("os.name").startsWith("Mac") -> "osx"
    System.getProperty("os.name").startsWith("Windows") -> "win"
    else -> "linux"
}
val arch = when (val cpu = System.getProperty("os.arch")) {
    "amd64", "x86_64" -> "x64"
    "aarch64", "arm64" -> "arm64"
    else -> cpu
}
val sqliteTarget = providers.gradleProperty("sqlite_target").getOrElse("$os-$arch")
require(sqliteTarget != "version" && sqlitePins.containsKey(sqliteTarget)) { "Unsupported SQLite target: $sqliteTarget" }
val sqliteDir = layout.buildDirectory.dir("sqlite/$sqliteTarget")
repositories {
    exclusiveContent {
        forRepository {
            ivy("https://api.nuget.org/v3-flatcontainer/") {
                patternLayout { artifact("[artifact]/[revision]/[artifact].[revision].[ext]") }
                metadataSources { artifact() }
            }
        }
        filter { includeGroup("ltsx.nuget") }
    }
    exclusiveContent {
        forRepository {
            ivy("https://cdn.modrinth.com/data/Vebnzrzj/versions/") {
                patternLayout { artifact("[revision]/[artifact].[ext]") }
                metadataSources { artifact() }
            }
        }
        filter { includeGroup("ltsx.modrinth") }
    }
    exclusiveContent {
        forRepository {
            ivy("https://cdn.modrinth.com/data/XaT8sLP6/versions/") {
                patternLayout { artifact("[revision]/[artifact].[ext]") }
                metadataSources { artifact() }
            }
        }
        filter { includeGroup("ltsx.trinkets") }
    }
}
dependencies {
    add(sqlitePackage.name, "ltsx.nuget:sourcegear.sqlite3:$sqliteVersion@nupkg")
    add(platformMods.name, "net.fabricmc.fabric-api:fabric-api:$fabric")
    add(platformMods.name, "net.fabricmc.fabric-api:fabric-permission-api-v1:$permission")
    add(platformMods.name, "ltsx.modrinth:LuckPerms-Fabric-$lp:$lpFile@jar")
    add(platformMods.name, "ltsx.trinkets:trinkets-$trinkets:$trinketsFile@jar")
}

val stageSqlite = tasks.register("stageSqlite") {
    group = "distribution"
    inputs.files(sqlitePackage)
    inputs.properties(sqlitePins.stringPropertyNames().associateWith { sqlitePins.getProperty(it) })
    val packageHash = project.property("sqlite_package_sha256").toString()
    inputs.property("packageHash", packageHash)
    inputs.property("platform", sqliteTarget)
    outputs.dir(sqliteDir)
    doLast {
        fun hash(bytes: ByteArray) = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
        val pinned = sqlitePins.getProperty(sqliteTarget) ?: error("Unsupported SQLite target: $sqliteTarget")
        val archive = sqlitePackage.singleFile
        check(hash(archive.readBytes()) == packageHash) { "SQLite archive digest mismatch" }
        ZipFile(archive).use { zip ->
            val entry = zip.entries().asSequence().single { it.name.startsWith("runtimes/$sqliteTarget/native/") }
            val bytes = zip.getInputStream(entry).use { it.readBytes() }
            check(hash(bytes) == pinned) { "SQLite library digest mismatch" }
            val dest = sqliteDir.get().asFile.apply { mkdirs() }
            dest.resolve(entry.name.substringAfterLast('/')).writeBytes(bytes)
            zip.getInputStream(zip.getEntry("LICENSE.txt")).use { dest.resolve("LICENSE.txt").writeBytes(it.readBytes()) }
        }
    }
}

val expectedHashes = mapOf(
    "trinkets-$trinkets-$trinketsFile.jar" to property("trinkets_sha256").toString(),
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
    rename { if (it == "trinkets-$trinkets-$trinketsFile.jar") "trinkets-$trinkets.jar" else it }
}
val trinketsJar = files(stagePlatform).asFileTree.matching { include("trinkets-*.jar") }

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
        if (modId == "ltsxcore") {
            add("compileOnly", trinketsJar)
        } else {
            add("implementation", project(":ltsxcore"))
            // Loom splits client classes from the common project dependency.
            add("clientImplementation", rootProject.project(":ltsxcore")
                .extensions.getByType<SourceSetContainer>()["client"].output)
        }
    }
    tasks.withType<JavaCompile>().configureEach {
        options.release.set(25)
        options.encoding = "UTF-8"
    }
    tasks.named<Jar>("jar") { archiveFileName.set("$modId.jar") }
    tasks.named<ProcessResources>("processResources") {
        val tokens = mapOf("version" to project.version.toString(), "minecraft_version" to mc, "trinkets_version" to trinkets,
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

fun waitForDevServer(propertiesFile: File): String {
    val settings = Properties()
    if (propertiesFile.isFile) propertiesFile.reader().use { settings.load(it) }
    val host = when (val ip = settings.getProperty("server-ip", "").trim().removeSurrounding("[", "]")) {
        "", "0.0.0.0" -> "127.0.0.1"
        "::" -> "::1"
        else -> ip
    }
    val port = settings.getProperty("server-port", "25565").trim().toInt()
    val address = InetSocketAddress(host, port)
    val target = if (':' in host) "[$host]:$port" else "$host:$port"

    // IDEA 并行启动两个任务，等专服开始监听后再让客户端快速加入。
    logger.lifecycle("等待 Minecraft 专服 $target …")
    val deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(2)
    while (true) {
        try {
            Socket().use { it.connect(address, 1000) }
            return target
        } catch (e: java.io.IOException) {
            if (System.nanoTime() >= deadline) {
                throw GradleException("等待 $target 超时，请检查 Minecraft Server 控制台。", e)
            }
            Thread.sleep(250)
        }
    }
}

loom {
    runs {
        configureEach {
            preferGradleTask.set(true)
            runDirectory.set(layout.projectDirectory.dir("run/$name"))
            // Loom 没有发行清单。只从自有工程中补齐没有 ltsx:module 入口的模组。
            property("ltsxcore.devModules", fabricProjects.joinToString(",") { it.name })
            task { classpath(modJars, trinketsJar) }
        }
        named("server") {
            task {
                systemProperty("ltsxcore.sqliteDir", sqliteDir.get().asFile.absolutePath)
                jvmArgs("--enable-native-access=ALL-UNNAMED")
                dependsOn(stagePlatform, stageSqlite)
                classpath(serverMods)
                standardInput = System.`in`
            }
        }
        val devClient = named("client") {
            programArguments.addAll("--username", "Hwei")
        }
        create("clientAutoJoin") {
            inherit(devClient.get())
            displayName.set("Minecraft Client (Auto Join)")
            runDirectory.set(layout.projectDirectory.dir("run/client"))
            val serverProperties = layout.projectDirectory.file("run/server/server.properties").asFile
            task {
                doFirst { args("--quickPlayMultiplayer", waitForDevServer(serverProperties)) }
            }
        }
    }
}

// IDEA 会忽略尚未加载的子配置，因此等 Loom 生成两端配置后再创建复合配置。
tasks.named("ideaSyncTask") {
    val template = layout.projectDirectory.file("gradle/Both_Start.xml").asFile
    val config = layout.projectDirectory.file(".idea/runConfigurations/Both_Start.xml").asFile
    inputs.file(template)
    outputs.file(config)
    doLast { if (!config.exists()) template.copyTo(config) }
}

tasks.check {
    dependsOn(verifyPlatform, stageSqlite, fabricProjects.map { it.tasks.named("check") }, ":distribution:check")
}
tasks.assemble { dependsOn(":distribution:assembleRelease") }

apply(from = "gradle/create-module.gradle.kts")

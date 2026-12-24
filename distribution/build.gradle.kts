import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import java.security.MessageDigest
import java.util.HexFormat
import java.util.jar.JarFile
import java.util.Properties
import javax.lang.model.SourceVersion
import org.objectweb.asm.ClassReader
import org.objectweb.asm.Opcodes
import org.objectweb.asm.commons.ClassRemapper
import org.objectweb.asm.commons.Remapper
import org.objectweb.asm.tree.ClassNode

buildscript {
    repositories { mavenCentral() }
    dependencies { classpath("org.ow2.asm:asm-commons:9.10.1") }
}

plugins { base }

val mc = property("minecraft_version").toString()
val loader = property("loader_version").toString()
val mods = rootProject.subprojects.filter { it.path == ":ltsxcore" || it.path.startsWith(":modules:") }
val builtJars = files(mods.map { it.tasks.named<Jar>("jar").flatMap { task -> task.archiveFile } })
val platform = rootProject.tasks.named<Sync>("stagePlatform")
val platformDir = rootProject.layout.buildDirectory.dir("platform")
val sqlite = rootProject.tasks.named("stageSqlite")
val pins = Properties().apply {
    rootProject.file("ltsxcore/src/main/resources/ltsx-sqlite.properties").inputStream().use { load(it) }
}
val serverOnly = setOf("luckperms", "fabric-permission-api-v1")

fun sha256(bytes: ByteArray) = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))

fun metadata(file: File): Map<*, *> = JarFile(file).use { jar ->
    val json = jar.getJarEntry("fabric.mod.json") ?: error("Missing fabric.mod.json in $file")
    jar.getInputStream(json).use { JsonSlurper().parse(it) as Map<*, *> }
}

fun moduleEntrypoint(json: Map<*, *>): String? {
    val entries = json["entrypoints"] ?: return null
    check(entries is Map<*, *>) { "${json["id"]}: invalid Fabric entrypoints" }
    if ("ltsx:module" !in entries) return null
    val name = (entries["ltsx:module"] as? List<*>)?.singleOrNull() as? String
    check(name != null && '.' in name && SourceVersion.isName(name)) {
        "${json["id"]}: ltsx:module must contain exactly one fully qualified Java class name"
    }
    check((json["environment"] ?: "*") == "*") { "${json["id"]}: ltsx:module must load on both sides" }
    return name
}

// Fabric mods share a class loader. Check the actual compiled references even when
// a transitive dependency or a wider compile classpath made javac accept them.
data class Origin(val mod: String, val client: Boolean)
data class Member(val owner: String, val name: String, val descriptor: String)

// Use the same ASM traversal for descriptors, generic signatures, annotations and instructions.
class References : Remapper(Opcodes.ASM9) {
    val types = mutableSetOf<String>()
    val members = mutableSetOf<Member>()
    val visitor = ClassRemapper(ClassNode(), this)
    override fun map(internalName: String): String = internalName.also { types.add(it) }
    override fun mapMethodName(owner: String?, name: String, descriptor: String): String {
        if (owner != null) members.add(Member(owner, name, descriptor))
        return name
    }
    override fun mapFieldName(owner: String?, name: String, descriptor: String) =
        mapMethodName(owner, name, descriptor)
}

fun checkReferences(classes: Map<String, ClassReader>, origins: Map<String, Origin>, graph: Map<String, List<String>>) {
    // Only the selected signature is inherited by a caller, never another mod's method bodies.
    val signatures = mutableMapOf<Member, Set<String>>()
    val headers = mutableMapOf<String, Set<String>>()
    for ((name, reader) in classes) {
        val node = ClassNode()
        reader.accept(node, ClassReader.SKIP_CODE or ClassReader.SKIP_DEBUG)
        for (method in node.methods) {
            val refs = References()
            method.accept(refs.visitor)
            signatures[Member(name, method.name, method.desc)] = refs.types
        }
        for (field in node.fields) {
            val refs = References()
            field.accept(refs.visitor)
            signatures[Member(name, field.name, field.desc)] = refs.types
        }
        node.methods.clear()
        node.fields.clear()
        // InnerClasses also lists types that occur only inside methods.
        node.innerClasses.clear()
        node.nestMembers?.clear()
        val refs = References()
        node.accept(refs.visitor)
        headers[name] = refs.types
    }
    for ((name, reader) in classes) {
        val from = origins.getValue(name)
        fun requireType(type: String, use: String) {
            val origin = origins[type]
            if (!from.client) {
                check(origin?.client != true && !type.startsWith("net/minecraft/client/") &&
                    !type.startsWith("net/fabricmc/fabric/api/client/")) {
                    "${from.mod}: common $name uses client-only $type via $use"
                }
            }
            if (origin != null && origin.mod != from.mod) {
                check(origin.mod in graph.getValue(from.mod)) {
                    "${from.mod}: $name needs direct dependency ${origin.mod} for $type via $use"
                }
            }
        }
        val refs = References()
        reader.accept(refs.visitor, ClassReader.SKIP_DEBUG or ClassReader.SKIP_FRAMES)
        for (member in refs.members) {
            if (origins[member.owner]?.mod == from.mod) continue
            signatures[member]?.forEach { requireType(it, "${member.owner}.${member.name}${member.descriptor}") }
        }
        for (type in refs.types) {
            requireType(type, "bytecode")
            if (origins[type]?.mod != from.mod) headers[type]?.forEach { requireType(it, type) }
        }
    }
}

// Public and client sources share a JAR. The entrypoint and its declared owner must agree.
val checkMods = tasks.register("checkMods") {
    group = "verification"
    inputs.files(builtJars)
    val commonClasses = mods.associate { mod ->
        mod.name to mod.extensions.getByType<SourceSetContainer>().getByName("main").output.classesDirs
    }
    val clientClasses = mods.associate { mod ->
        mod.name to mod.extensions.getByType<SourceSetContainer>().getByName("client").output.classesDirs
    }
    inputs.files(commonClasses.values, clientClasses.values)
    val dependenciesById = mods.associate { mod ->
        mod.name to listOf("compileClasspath", "runtimeClasspath", "clientCompileClasspath", "clientRuntimeClasspath")
            .flatMap { mod.configurations.getByName(it).allDependencies.withType(ProjectDependency::class.java) }
            .map { it.path.substringAfterLast(':') }.distinct().sorted()
    }
    inputs.properties(dependenciesById)
    doLast {
        val classes = mutableMapOf<String, ClassReader>()
        val origins = mutableMapOf<String, Origin>()
        for ((client, outputs) in listOf(false to commonClasses, true to clientClasses)) {
            for ((id, dirs) in outputs) {
                dirs.asFileTree.matching { include("**/*.class") }.visit {
                    if (!isDirectory) {
                        val type = relativePath.pathString.removeSuffix(".class")
                        val old = origins.put(type, Origin(id, client))
                        check(old == null) { "Duplicate $type in $id and ${old?.mod}" }
                    }
                }
            }
        }
        for (file in builtJars) {
            val json = metadata(file)
            val id = file.nameWithoutExtension
            check(json["id"] == id) { "Expected mod ID $id in $file" }
            val declared = (json["depends"] as Map<*, *>).keys
            val required = dependenciesById.getValue(id).toSet()
            check(declared.intersect(dependenciesById.keys) == required) {
                "$id: Gradle project dependencies $required disagree with Fabric depends $declared"
            }
            if (moduleEntrypoint(json) != null) {
                check("ltsxcore" in required) { "$id: ltsx:module requires a direct ltsxcore dependency" }
            }
            JarFile(file).use { jar ->
                for (entry in jar.entries()) {
                    if (!entry.name.endsWith(".class")) continue
                    val name = entry.name.removeSuffix(".class")
                    val owner = origins[name] ?: error("$id: unexpected class $name in $file")
                    check(owner.mod == id) { "Duplicate $name in $id and ${owner.mod}" }
                    val reader = jar.getInputStream(entry).use { ClassReader(it) }
                    check(reader.className == name && classes.put(name, reader) == null) { "Invalid $name in $file" }
                }
                for ((key, values) in (json["entrypoints"] as? Map<*, *>).orEmpty()) {
                    for (entry in values as List<*>) {
                        val name = if (entry is Map<*, *>) entry["value"].toString() else entry.toString()
                        val path = name.substringBefore("::").replace('.', '/') + ".class"
                        check(jar.getJarEntry(path) != null) { "Missing $name in $id" }
                        if (key != "client") {
                            check(commonClasses.getValue(id).files.any { it.resolve(path).isFile }) {
                                "$id: $key entrypoint $name must be in src/main"
                            }
                        }
                    }
                }
            }
        }
        for ((name, origin) in origins) {
            check(name in classes) { "Missing $name in ${origin.mod}.jar" }
        }
        checkReferences(classes, origins, dependenciesById)
    }
}

tasks.check { dependsOn(checkMods) }

fun assembleDistribution(kind: String) = tasks.register<Sync>("assemble${kind.replaceFirstChar { it.uppercaseChar() }}") {
    group = "distribution"
    description = "Assemble matching Fabric client and server mod sets ($kind)"
    dependsOn(checkMods, platform, sqlite)
    inputs.property("minecraft", mc)
    inputs.property("loader", loader)
    val destination = layout.buildDirectory.dir(kind)
    into(destination)
    duplicatesStrategy = DuplicatesStrategy.FAIL
    into("server/mods") { from(builtJars, platformDir) }
    into("server/libraries/sqlite") { from(sqlite) }
    into("client/mods") {
        from(builtJars, platformDir)
        exclude("LuckPerms-Fabric-*.jar", "fabric-permission-api-v1-*.jar")
    }
    doLast {
        val output = destination.get().asFile
        val records = output.resolve("server/mods").listFiles()!!.sortedBy { it.name }.map { jar ->
            val json = metadata(jar)
            linkedMapOf(
                "id" to json["id"].toString(),
                "version" to json["version"].toString(),
                "file" to jar.name,
                "sha256" to sha256(jar.readBytes()),
            ).apply {
                moduleEntrypoint(json)?.let { put("moduleEntrypoint", it) }
            }
        }
        val ids = records.map { it.getValue("id") }
        check(ids.distinct().size == ids.size && ids.containsAll(serverOnly + "ltsxcore" + "fabric-api" + "trinkets_updated")) {
            "Incomplete or duplicate mod IDs: $ids"
        }
        // One identity for the pair, including the server-only dependencies.
        val library = output.resolve("server/libraries/sqlite").listFiles()!!.single { it.name != "LICENSE.txt" }
        val hash = sha256(library.readBytes())
        val target = pins.stringPropertyNames().single { pins.getProperty(it) == hash }
        val native = linkedMapOf("version" to pins.getProperty("version"), "platform" to target,
            "file" to "libraries/sqlite/${library.name}", "sha256" to hash)
        val releaseId = sha256(JsonOutput.toJson(listOf(kind, mc, loader, records, native)).toByteArray())
        for (side in listOf("client", "server")) {
            val selected = records.filter { side == "server" || it["id"] !in serverOnly }
            val dir = output.resolve(side)
            val files = dir.resolve("mods").listFiles()!!.associateBy { it.name }
            check(files.keys == selected.map { it.getValue("file") }.toSet()) { "Unexpected $side mods" }
            for (artifact in selected) {
                val jar = files.getValue(artifact.getValue("file"))
                check(sha256(jar.readBytes()) == artifact["sha256"]) { "Modified $side artifact: $jar" }
            }
            val manifest = linkedMapOf("releaseId" to releaseId, "side" to side,
                "minecraft" to mc, "loader" to loader, "mods" to selected)
            if (side == "server") manifest["sqlite"] = native
            dir.resolve("ltsx-release.json").writeText(JsonOutput.prettyPrint(JsonOutput.toJson(manifest)) + "\n")
        }
        logger.lifecycle("LTSX $kind $releaseId -> $output")
    }
}

assembleDistribution("release")
assembleDistribution("test")

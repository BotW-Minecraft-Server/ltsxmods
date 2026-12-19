import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardOpenOption
import javax.lang.model.SourceVersion

tasks.register("createModule") {
    group = "ltsx"
    description = "Create a Fabric module. Use -Pmodule=logica and optionally -PmoduleName=Logica"

    val idProperty = project.providers.gradleProperty("module")
    val nameProperty = project.providers.gradleProperty("moduleName")
    val modules = project.layout.projectDirectory.dir("modules").asFile.toPath()
    val template = project.layout.projectDirectory.dir("templates/module").asFile

    doLast {
        val id = idProperty.orNull ?: throw GradleException("Usage: ./gradlew createModule -Pmodule=logica")
        val reserved = setOf(
            "build", "logs", "out", "run", "distribution", "modules", "tests", "core", "ltsxcore",
            "minecraft", "fabric", "fabricloader", "java", "luckperms",
        )
        if (!id.matches(Regex("[a-z][a-z0-9_]{1,63}")) || SourceVersion.isKeyword(id) || id in reserved) {
            throw GradleException("Choose an unreserved module ID matching [a-z][a-z0-9_]{1,63} and valid as a Java package.")
        }
        val entryClass = id.split('_').joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }
        val name = nameProperty.orNull?.trim() ?: entryClass
        if (name.isBlank() || name.any { it.isISOControl() }) {
            throw GradleException("moduleName must be a non-empty single-line display name.")
        }
        // Keep JSON and Gradle resource expansion literal, including $ and <% in names.
        val displayName = buildString {
            for (c in name) {
                when (c) {
                    '"', '\\', '$', '<' -> append("\\u%04x".format(c.code))
                    else -> append(c)
                }
            }
        }

        val destination = modules.resolve(id)
        if (Files.isSymbolicLink(modules) || Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) {
            throw GradleException("Refusing to overwrite an existing module or follow a modules symlink: $destination")
        }
        val sources = template.walkTopDown().filter { it.isFile && it.extension == "template" }

        fun substitute(text: String) = text.replace("@moduleId@", id).replace("@entryClass@", entryClass)

        // Publish the complete tree in one move. Generated source never belongs to Gradle clean.
        Files.createDirectories(modules)
        val staging = Files.createTempDirectory(modules, ".create-")
        try {
            for (source in sources) {
                val relative = source.relativeTo(template).invariantSeparatorsPath.removeSuffix(".template")
                val output = staging.resolve(substitute(relative))
                val content = substitute(source.readText()).replace("@displayName@", displayName)
                Files.createDirectories(output.parent)
                Files.writeString(output, content, StandardOpenOption.CREATE_NEW)
            }
            val common = "src/main/java/link/botwmcs/$id/$entryClass"
            for (path in listOf("build.gradle.kts", "src/main/resources/fabric.mod.json",
                "${common}Mod.java", "${common}Module.java", "${common}Runtime.java",
                "src/client/java/link/botwmcs/$id/client/${entryClass}Client.java")) {
                if (!Files.isRegularFile(staging.resolve(path))) {
                    throw GradleException("Incomplete module template: missing $path")
                }
            }
            Files.move(staging, destination)
        } finally {
            staging.toFile().deleteRecursively()
        }
        logger.lifecycle("Created modules/$id. Build it with ./gradlew :modules:$id:build")
    }
}

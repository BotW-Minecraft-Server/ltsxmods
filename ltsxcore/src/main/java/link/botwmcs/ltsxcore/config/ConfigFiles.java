package link.botwmcs.ltsxcore.config;

import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Optional;
import java.util.regex.Pattern;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static java.nio.file.StandardOpenOption.TRUNCATE_EXISTING;
import static java.nio.file.StandardOpenOption.WRITE;

/** 只使用 Fabric 配置目录下的受控路径。只有明确不存在才允许调用默认工厂。 */
class ConfigFiles {
    private static final Pattern ID = Pattern.compile("[a-z][a-z0-9_-]*");

    record Key(String module, String name) {
        Key {
            if (!ID.matcher(module).matches() || name == null || !ID.matcher(name).matches()) {
                throw new IllegalArgumentException("Invalid configuration identifier for " + module);
            }
        }
    }

    private final Path configDir;

    ConfigFiles(Path configDir) {
        this.configDir = configDir;
    }

    private static BasicFileAttributes attributes(Path path) throws IOException {
        try {
            return Files.readAttributes(path, BasicFileAttributes.class, NOFOLLOW_LINKS);
        } catch (NoSuchFileException missing) {
            return null;
        }
    }

    private Path target(Key key, boolean create) throws IOException {
        Path root = configDir.resolve("ltsx");
        Path owner = root.resolve(key.module());
        for (Path directory : new Path[]{configDir, root, owner}) {
            var attrs = attributes(directory);
            if (attrs == null && create) {
                try {
                    Files.createDirectory(directory);
                } catch (FileAlreadyExistsException concurrent) {
                    // 同时创建的对象也要重新核验。
                }
                attrs = Files.readAttributes(directory, BasicFileAttributes.class, NOFOLLOW_LINKS);
            }
            if (attrs != null && !attrs.isDirectory()) throw new ConfigProblem("$", "UNSAFE_DIRECTORY");
        }
        return owner.resolve(key.name() + ".json");
    }

    Optional<String> read(Key key) throws IOException {
        Path file = target(key, false);
        var attrs = attributes(file);
        if (attrs == null) return Optional.empty();
        if (!attrs.isRegularFile()) throw new ConfigProblem("$", "NOT_REGULAR_FILE");
        try (var input = Files.newInputStream(file, NOFOLLOW_LINKS)) {
            return Optional.of(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(input.readAllBytes())).toString());
        }
    }

    void save(Key key, String json, boolean create) throws IOException {
        Path file = target(key, create);
        Path temp = Files.createTempFile(file.getParent(), ".ltsx-", ".tmp");
        boolean moved = false;
        try {
            write(temp, json);
            target(key, false);
            if (create) {
                // ATOMIC_MOVE 在目标已存在时可能覆盖它。以硬链接发布已关闭的完整文件，冲突即失败。
                Files.createLink(file, temp);
            } else {
                var attrs = attributes(file);
                if (attrs == null || !attrs.isRegularFile()) throw new ConfigProblem("$", "NOT_REGULAR_FILE");
                replace(temp, file);
                moved = true;
            }
        } finally {
            try {
                if (!moved) Files.deleteIfExists(temp);
            } catch (IOException | SecurityException failure) {
                // 已提交的内容仍应切换到内存，清理故障独立报告。
                LoggerFactory.getLogger("ltsxcore/config").warn("module={} key={} stage=cleanup reason={}",
                        key.module(), key.name(), failure.getClass().getSimpleName());
            }
        }
    }

    void write(Path temp, String json) throws IOException {
        Files.writeString(temp, json, StandardCharsets.UTF_8, WRITE, TRUNCATE_EXISTING, NOFOLLOW_LINKS);
    }

    void replace(Path temp, Path file) throws IOException {
        Files.move(temp, file, ATOMIC_MOVE, REPLACE_EXISTING);
    }
}

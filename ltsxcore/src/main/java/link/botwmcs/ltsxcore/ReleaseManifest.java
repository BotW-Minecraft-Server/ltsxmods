package link.botwmcs.ltsxcore;

import com.google.gson.Gson;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;

/** Only top-level distribution JARs have their own file on disk. */
record ReleaseManifest(String releaseId, String side, String minecraft, String loader, List<Mod> mods, SqliteRuntime sqlite) {
    record Mod(String id, String version, String file, String sha256, String moduleEntrypoint) {}
    record Verified(String releaseId, Optional<Map<String, String>> moduleEntrypoints,
                    Map<String, String> modVersions, Path library) {}

    record SqliteRuntime(String version, String platform, String file, String sha256) {
        static SqliteRuntime expected() {
            String os = System.getProperty("os.name");
            String arch = switch (System.getProperty("os.arch")) {
                case "amd64", "x86_64" -> "x64";
                case "aarch64", "arm64" -> "arm64";
                default -> throw new IllegalStateException("Unsupported SQLite architecture");
            };
            String system = os.startsWith("Mac") ? "osx" : os.startsWith("Windows") ? "win" :
                    os.startsWith("Linux") ? "linux" : "unsupported";
            String target = system + "-" + arch;
            String name = switch (system) {
                case "osx" -> "libe_sqlite3.dylib";
                case "linux" -> "libe_sqlite3.so";
                case "win" -> "e_sqlite3.dll";
                default -> throw new IllegalStateException("Unsupported SQLite platform");
            };
            var pins = new Properties();
            try (var in = ReleaseManifest.class.getResourceAsStream("/ltsx-sqlite.properties")) {
                pins.load(in);
            } catch (IOException error) {
                throw new UncheckedIOException(error);
            }
            if (!pins.containsKey(target)) throw new IllegalStateException("Unsupported SQLite platform " + target);
            return new SqliteRuntime(pins.getProperty("version"), target, "libraries/sqlite/" + name, pins.getProperty(target));
        }

        Path verify(Path directory) {
            var path = directory.resolve(Path.of(file).getFileName()).toAbsolutePath();
            try {
                if (Files.isSymbolicLink(path) || !Files.isRegularFile(path) || !digest(path).equals(sha256)) {
                    throw new IllegalStateException("Missing or modified SQLite runtime for " + platform);
                }
            } catch (IOException error) {
                throw new IllegalStateException("Unreadable SQLite runtime");
            }
            return path;
        }
    }

    static Verified load(FabricLoader fabric) {
        Path game = fabric.getGameDir();
        Path file = game.resolve("ltsx-release.json");
        if (fabric.isDevelopmentEnvironment() && Files.notExists(file)) {
            // No deployment manifest in a Loom workspace. A deployed empty set is still enforced.
            var version = fabric.getModContainer(LtsxCore.MOD_ID).orElseThrow()
                    .getMetadata().getVersion().getFriendlyString();
            var library = fabric.getEnvironmentType() == net.fabricmc.api.EnvType.SERVER
                    ? SqliteRuntime.expected().verify(Path.of(System.getProperty("ltsxcore.sqliteDir"))) : null;
            return new Verified("dev-" + version, Optional.empty(), Map.of(), library);
        }

        try (var reader = Files.newBufferedReader(file)) {
            ReleaseManifest manifest = new Gson().fromJson(reader, ReleaseManifest.class);
            if (manifest == null) throw new IllegalStateException("Empty LTSX release manifest");
            manifest.verify(game.resolve("mods"), fabric.getEnvironmentType().name().toLowerCase(Locale.ROOT));
            requireVersion(fabric, "minecraft", manifest.minecraft);
            requireVersion(fabric, "fabricloader", manifest.loader);
            for (Mod mod : manifest.mods) requireVersion(fabric, mod.id, mod.version);
            var entrypoints = manifest.mods.stream().filter(mod -> mod.moduleEntrypoint != null)
                    .collect(Collectors.toUnmodifiableMap(Mod::id, Mod::moduleEntrypoint));
            var versions = manifest.mods.stream().collect(Collectors.toUnmodifiableMap(Mod::id, Mod::version));
            Path library = manifest.verifySqlite(game);
            return new Verified(manifest.releaseId, Optional.of(entrypoints), versions, library);
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot verify LTSX release " + file, failure);
        }
    }

    Path verifySqlite(Path game) {
        if (side.equals("client")) {
            if (sqlite != null) throw new IllegalStateException("SQLite runtime in client manifest");
            return null;
        }
        if (!SqliteRuntime.expected().equals(sqlite)) throw new IllegalStateException("Unexpected SQLite runtime metadata");
        return sqlite.verify(game.resolve("libraries/sqlite"));
    }

    static void requireVersion(FabricLoader fabric, String id, String expected) {
        var mod = fabric.getModContainer(id).orElseThrow(() ->
                new IllegalStateException("Missing required mod " + id + " " + expected));
        var actual = mod.getMetadata().getVersion().getFriendlyString();
        if (!actual.equals(expected)) {
            throw new IllegalStateException("Expected " + id + " " + expected + ", got " + actual);
        }
    }

    void verify(Path directory, String expectedSide) throws IOException {
        if (!expectedSide.equals(side) || releaseId == null || !releaseId.matches("[a-f0-9]{64}")) {
            throw new IllegalStateException("Invalid LTSX release or wrong side, expected " + expectedSide);
        }
        Set<String> files = new HashSet<>();
        Set<String> ids = new HashSet<>();
        for (Mod mod : mods) {
            if (!mod.file.matches("[A-Za-z0-9_.+~-]+\\.jar") || !files.add(mod.file) || !ids.add(mod.id)) {
                throw new IllegalStateException("Invalid or duplicate LTSX artifact: " + mod.file);
            }
            Path jar = directory.resolve(mod.file);
            if (!Files.isRegularFile(jar) || !digest(jar).equals(mod.sha256)) {
                throw new IllegalStateException("Missing or modified LTSX artifact: " + mod.file);
            }
        }
        boolean server = side.equals("server");
        if (!ids.containsAll(Set.of("ltsxcore", "fabric-api", "trinkets_updated"))
                || ids.contains("luckperms") != server || ids.contains("fabric-permission-api-v1") != server) {
            throw new IllegalStateException("Wrong LTSX mod set for " + side);
        }
        try (var listing = Files.list(directory)) {
            var unexpected = listing.map(path -> path.getFileName().toString())
                    .filter(name -> name.endsWith(".jar") && !files.contains(name)).collect(Collectors.toSet());
            if (!unexpected.isEmpty()) {
                throw new IllegalStateException("Unexpected LTSX artifacts: " + unexpected);
            }
        }
    }

    private static String digest(Path file) throws IOException {
        try {
            var hash = MessageDigest.getInstance("SHA-256");
            try (var input = Files.newInputStream(file)) {
                byte[] buffer = new byte[65536];
                int count;
                while ((count = input.read(buffer)) != -1) hash.update(buffer, 0, count);
            }
            return HexFormat.of().formatHex(hash.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}

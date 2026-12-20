package link.botwmcs.ltsxcore.client.chat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

/** Local settings for future reminders. Zero is a steady highlight. */
record FlashSettings(int urgent, int critical) {
    static final FlashSettings DEFAULT = new FlashSettings(
            Highlight.Urgency.URGENT.defaultFlashes, Highlight.Urgency.CRITICAL.defaultFlashes);
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("ltsx-chat-demo.properties");

    FlashSettings {
        if (urgent < 0 || critical < 0) throw new IllegalArgumentException("Negative flash count");
    }

    static FlashSettings load() {
        if (Files.notExists(FILE)) return DEFAULT;
        try (var in = Files.newInputStream(FILE)) {
            Properties props = new Properties();
            props.load(in);
            return new FlashSettings(Integer.parseInt(props.getProperty("urgentFlashes", "" + DEFAULT.urgent)),
                    Integer.parseInt(props.getProperty("criticalFlashes", "" + DEFAULT.critical)));
        } catch (IOException | IllegalArgumentException e) {
            LoggerFactory.getLogger("LTSX-Chat").warn("Cannot load flash settings, using defaults", e);
            return DEFAULT;
        }
    }

    void save() throws IOException {
        Files.createDirectories(FILE.getParent());
        Properties props = new Properties();
        props.setProperty("urgentFlashes", Integer.toString(urgent));
        props.setProperty("criticalFlashes", Integer.toString(critical));
        try (var out = Files.newOutputStream(FILE)) {
            props.store(out, "LTSX Chat Demo. 0 = steady highlight");
        }
    }
}

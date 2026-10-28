package dev.garon.laidtorest.client;

import dev.garon.laidtorest.LaidToRest;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Client-only presentation settings. Never affect custody or recovery. */
public final class ClientSettings {
    private static boolean loaded;
    private static boolean deathScenes = true;
    private static boolean reducedMotion;

    private ClientSettings() {
    }

    public static boolean deathScenes() {
        load();
        return deathScenes;
    }

    public static boolean reducedMotion() {
        load();
        return reducedMotion;
    }

    private static void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        Path file = LaidToRest.configDir().resolve(LaidToRest.MOD_ID + "-client.properties");
        Properties p = new Properties();
        if (Files.exists(file)) {
            try (Reader r = Files.newBufferedReader(file)) {
                p.load(r);
            } catch (IOException e) {
                LaidToRest.LOG.warn("Could not read {}", file, e);
            }
            deathScenes = Boolean.parseBoolean(p.getProperty("deathScenes", "true").trim());
            reducedMotion = Boolean.parseBoolean(p.getProperty("reducedMotion", "false").trim());
            return;
        }
        try {
            Files.createDirectories(file.getParent());
            try (Writer w = Files.newBufferedWriter(file)) {
                w.write("""
                    # Laid to Rest client settings.
                    # Show how each body died (charred, waterlogged, frosted, ...). false draws a plain body.
                    deathScenes=true
                    # Remove floating bob and other cosmetic motion.
                    reducedMotion=false
                    """);
            }
        } catch (IOException e) {
            LaidToRest.LOG.warn("Could not write {}", file, e);
        }
    }
}

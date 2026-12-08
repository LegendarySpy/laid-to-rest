package dev.garon.laidtorest.config;

import dev.garon.laidtorest.LaidToRest;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;

/** Server policy. Read once at startup from a commented properties file; missing keys keep defaults. */
public record LaidToRestConfig(
    Access access,
    boolean operatorAccess,
    int emptyBodySeconds,
    int skeletonAfterMinutes,
    boolean burialMarkerAccess,
    double reach,
    boolean fallbackToLastSafePosition,
    boolean replaceOtherCorpseMods
) {
    public enum Access { OWNER, TEAM, PUBLIC }

    public static LaidToRestConfig defaults() {
        return new LaidToRestConfig(Access.OWNER, true, 300, 60, true, 4.5, true, true);
    }

    public static LaidToRestConfig load(Path file) {
        LaidToRestConfig d = defaults();
        Properties p = new Properties();
        if (Files.exists(file)) {
            try (Reader r = Files.newBufferedReader(file)) {
                p.load(r);
            } catch (IOException e) {
                LaidToRest.LOG.warn("Could not read {}, using defaults", file, e);
                return d;
            }
        }
        LaidToRestConfig c = new LaidToRestConfig(
            parseEnum(p.getProperty("access"), d.access),
            parseBool(p.getProperty("operatorAccess"), d.operatorAccess),
            parseInt(p.getProperty("emptyBodySeconds"), d.emptyBodySeconds, 1, 3600),
            parseInt(p.getProperty("skeletonAfterMinutes"), d.skeletonAfterMinutes, 0, 100_000),
            parseBool(p.getProperty("burialMarkerAccess"), d.burialMarkerAccess),
            parseDouble(p.getProperty("reach"), d.reach, 2.0, 8.0),
            parseBool(p.getProperty("fallbackToLastSafePosition"), d.fallbackToLastSafePosition),
            parseBool(p.getProperty("replaceOtherCorpseMods"), d.replaceOtherCorpseMods)
        );
        if (!Files.exists(file)) {
            c.write(file);
        }
        return c;
    }

    private void write(Path file) {
        String text = """
            # Laid to Rest server settings. Restart the server after editing.
            # Who may open and loot a body: OWNER, TEAM (owner's scoreboard team), or PUBLIC.
            access=%s
            # Operators (permission level 2) may always open bodies.
            operatorAccess=%s
            # Loaded seconds an emptied body takes to pale, turn to bones, sink and crumble. Players can also punch an empty body to clear it.
            emptyBodySeconds=%d
            # Loaded minutes before a body turns to a skeleton (cosmetic only). 0 disables.
            skeletonAfterMinutes=%d
            # Allow recovery through the small marker above a shallow sand/gravel burial.
            burialMarkerAccess=%s
            # Interaction distance for bodies, in blocks.
            reach=%s
            # Place void/unsafe deaths at the player's last safe position in the same dimension.
            fallbackToLastSafePosition=%s
            # Turn bodies and graves from Corpse, GraveStone and Universal Graves into Laid to Rest bodies.
            replaceOtherCorpseMods=%s
            """.formatted(access.name(), operatorAccess, emptyBodySeconds, skeletonAfterMinutes, burialMarkerAccess,
            reach, fallbackToLastSafePosition, replaceOtherCorpseMods);
        try {
            Files.createDirectories(file.getParent());
            try (Writer w = Files.newBufferedWriter(file)) {
                w.write(text);
            }
        } catch (IOException e) {
            LaidToRest.LOG.warn("Could not write default config {}", file, e);
        }
    }

    private static Access parseEnum(String v, Access d) {
        if (v == null) {
            return d;
        }
        try {
            return Access.valueOf(v.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return d;
        }
    }

    private static boolean parseBool(String v, boolean d) {
        return v == null ? d : Boolean.parseBoolean(v.trim());
    }

    private static int parseInt(String v, int d, int min, int max) {
        try {
            return v == null ? d : Math.clamp(Integer.parseInt(v.trim()), min, max);
        } catch (NumberFormatException e) {
            return d;
        }
    }

    private static double parseDouble(String v, double d, double min, double max) {
        try {
            return v == null ? d : Math.clamp(Double.parseDouble(v.trim()), min, max);
        } catch (NumberFormatException e) {
            return d;
        }
    }
}

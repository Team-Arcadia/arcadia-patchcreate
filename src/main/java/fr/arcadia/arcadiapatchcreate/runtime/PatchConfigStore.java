package fr.arcadia.arcadiapatchcreate.runtime;

import fr.arcadia.arcadiapatchcreate.ArcadiaPatchCreate;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import net.neoforged.fml.loading.FMLPaths;

public final class PatchConfigStore {

    private static final String FILE_NAME = "arcadia-patch-create.properties";
    // Modules removed in 1.4.2, 1.4.3 and 1.5.2, kept explicitly off so a rollback stays safe.
    private static final List<String> REMOVED_KEYS = List.of("arm.enabled", "chute.enabled", "behaviourDispatch.enabled");

    private PatchConfigStore() {
    }

    public static void loadIntoRuntime() {
        loadFrom(getConfigPath());
    }

    static void loadFrom(Path path) {
        if (!Files.exists(path)) {
            applyDefaults();
            saveTo(path);
            return;
        }

        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(path)) {
            properties.load(input);
        } catch (IOException | IllegalArgumentException e) {
            // Properties.load rejects a malformed unicode escape with an IllegalArgumentException.
            applyDefaults();
            ArcadiaPatchCreate.LOGGER.warn(
                "[ArcadiaPatchCreate] Could not read the settings in {}. Using defaults; a copy is kept as {}.",
                path,
                keepUnreadableCopy(path),
                e
            );
            return;
        }

        boolean migrationRequired = REMOVED_KEYS.stream()
            .anyMatch(key -> !"false".equalsIgnoreCase(properties.getProperty(key)));
        Map<PatchModule, Boolean> modules = new EnumMap<>(PatchModule.class);
        for (PatchModule module : PatchModule.values()) {
            migrationRequired |= !properties.containsKey(module.configKey());
            modules.put(module, getBoolean(properties, module.configKey(), module.isEnabledByDefault()));
        }
        PatchRuntime.applyPersistedState(
            getBoolean(properties, "master.enabled", true),
            modules,
            getMode(properties.getProperty("throttle.mode", "OFF")),
            getInt(properties, "throttle.staticInterval", 2),
            getInt(properties, "createDrops.despawnTicks", 1_200)
        );
        if (migrationRequired) {
            saveTo(path);
        }
    }

    private static void applyDefaults() {
        Map<PatchModule, Boolean> modules = new EnumMap<>(PatchModule.class);
        for (PatchModule module : PatchModule.values()) {
            modules.put(module, module.isEnabledByDefault());
        }
        PatchRuntime.applyPersistedState(true, modules, PatchRuntime.ThrottleMode.OFF, 2, 1_200);
    }

    public static void saveFromRuntime() {
        saveTo(getConfigPath());
    }

    static void saveTo(Path path) {
        Properties properties = new Properties();
        properties.setProperty("master.enabled", Boolean.toString(PatchRuntime.isMasterPatchEnabled()));
        for (PatchModule module : PatchModule.values()) {
            properties.setProperty(module.configKey(), Boolean.toString(module.isConfigured()));
        }
        REMOVED_KEYS.forEach(key -> properties.setProperty(key, "false"));
        properties.setProperty("throttle.mode", PatchRuntime.getGlobalThrottleMode().name());
        properties.setProperty("throttle.staticInterval", Integer.toString(PatchRuntime.getGlobalStaticInterval()));
        properties.setProperty(
            "createDrops.despawnTicks",
            Integer.toString(PatchRuntime.getCreatePhysicalItemsDespawnTicks())
        );

        // Written beside the real file then swapped in, so a crash never leaves it half written.
        Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
        try {
            Files.createDirectories(path.getParent());
            try (OutputStream output = Files.newOutputStream(temporary)) {
                properties.store(output, "Arcadia Patch Create runtime settings");
            }
            try {
                Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            ArcadiaPatchCreate.LOGGER.warn("[ArcadiaPatchCreate] Could not save settings to {}.", path, e);
        }
    }

    private static String keepUnreadableCopy(Path path) {
        Path copy = path.resolveSibling(path.getFileName() + ".invalid");
        try {
            Files.copy(path, copy, StandardCopyOption.REPLACE_EXISTING);
            return copy.getFileName().toString();
        } catch (IOException e) {
            return "(copy failed)";
        }
    }

    private static Path getConfigPath() {
        return FMLPaths.CONFIGDIR.get().resolve(FILE_NAME);
    }

    private static boolean getBoolean(Properties properties, String key, boolean fallback) {
        String value = properties.getProperty(key);
        return value == null ? fallback : Boolean.parseBoolean(value.trim());
    }

    /** Ranges are enforced by {@link PatchRuntime}. */
    private static int getInt(Properties properties, String key, int fallback) {
        try {
            return Integer.parseInt(properties.getProperty(key, "").trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static PatchRuntime.ThrottleMode getMode(String raw) {
        try {
            return PatchRuntime.ThrottleMode.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return PatchRuntime.ThrottleMode.OFF;
        }
    }
}

package cloudy.autume.addition.config;

import cloudy.autume.addition.i18n.ModText;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class ConfigManager {
    private static final Logger LOGGER = LoggerFactory.getLogger(ModText.DISPLAY_NAME + "/Config");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    // Keep the QCA path for upgrades and downgrades. The branding change needs no file migration.
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("qcloudy_addition.json");
    private static final Path LEGACY_FILE = FabricLoader.getInstance().getConfigDir().resolve("autumecloudyaddition.json");
    private static ModConfig config = new ModConfig();
    private static boolean backupBeforeSave;

    private ConfigManager() {
    }

    public static ModConfig get() {
        return config;
    }

    public static void load() {
        tryLoad();
    }

    static boolean tryLoad() {
        Path source = Files.isRegularFile(FILE) ? FILE : LEGACY_FILE;
        if (!Files.isRegularFile(source)) {
            return trySave();
        }
        try {
            ModConfig loaded = GSON.fromJson(Files.readString(source, StandardCharsets.UTF_8), ModConfig.class);
            if (loaded != null) {
                int previousVersion = loaded.configVersion;
                loaded.normalize();
                config = loaded;
                backupBeforeSave = false;
                if (!source.equals(FILE) || previousVersion < loaded.configVersion) save();
                return true;
            }
            LOGGER.warn("Empty configuration in {}; using safe defaults", source);
        } catch (Exception exception) {
            LOGGER.error("Could not read {}; using safe defaults", source, exception);
        }
        // An automatic save (e.g. a pet change) must not destroy the only copy.
        backupBeforeSave = source.equals(FILE);
        config = new ModConfig();
        return false;
    }

    public static void save() {
        trySave();
    }

    static boolean trySave() {
        try {
            config.normalize();
            saveFile(FILE, GSON.toJson(config), backupBeforeSave);
            backupBeforeSave = false;
            return true;
        } catch (IOException | RuntimeException exception) {
            LOGGER.error("Could not save {}", FILE, exception);
            return false;
        }
    }

    static void saveFile(Path file, String json, boolean preserveOriginal) throws IOException {
        Path directory = file.toAbsolutePath().getParent();
        Files.createDirectories(directory);
        Path temporary = Files.createTempFile(directory, "qca-settings-", ".tmp");
        try {
            Files.writeString(temporary, json, StandardCharsets.UTF_8);
            if (preserveOriginal && !Files.notExists(file)) {
                Path backup = Files.createTempFile(directory, file.getFileName() + ".unreadable-", ".bak");
                try {
                    Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException failure) {
                    Files.deleteIfExists(backup);
                    throw failure;
                }
                LOGGER.warn("Preserved unreadable settings in {}", backup);
            }
            try {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}

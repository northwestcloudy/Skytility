package cloudy.autume.addition.config;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

final class SkytilityConfigCompatibilityTest {
    @Test
    void qcaSettingsSurviveLoadingAndSavingWithoutANewSchema() {
        var gson = new Gson();
        var previous = gson.fromJson("""
                {"configVersion":33,"language":"zh_cn","manualReconnectButton":false,
                 "wolfSlayer":{"enabled":true,"hideExtraTags":true},
                 "weather":{"hud":false},"combat":{"hideOrdinaryMobTags":true},
                 "keybinds":{"openConfigModifiers":5,"playerVisualKeysImported":true},
                 "dungeons":{"terminalMiddleClick":true,"playerQuickView":false},
                 "playerVisuals":{"modelEnabled":true,"bodyPercent":68},
                 "hudStyle":{"showOwnNameTag":true,"animations":false}}
                """, ModConfig.class);
        previous.normalize();
        var restored = gson.fromJson(gson.toJson(previous), ModConfig.class);
        restored.normalize();
        assertEquals(33, restored.configVersion);
        assertEquals("zh_cn", restored.language);
        assertFalse(restored.manualReconnectButton);
        assertTrue(restored.wolfSlayer.enabled && restored.wolfSlayer.hideExtraTags);
        assertFalse(restored.weather.hud);
        assertTrue(restored.combat.hideOrdinaryMobTags);
        assertEquals(5, restored.keybinds.openConfigModifiers);
        assertTrue(restored.keybinds.playerVisualKeysImported);
        assertTrue(restored.dungeons.terminalMiddleClick);
        assertFalse(restored.dungeons.playerQuickView);
        assertTrue(restored.playerVisuals.modelEnabled);
        assertEquals(68, restored.playerVisuals.bodyPercent);
        assertTrue(restored.hudStyle.showOwnNameTag);
        assertFalse(restored.hudStyle.animations);
    }

    @Test
    void allSchemaMigrationsAndMissingSectionsReachAStableConfiguration() {
        Gson gson = new Gson();
        var defaults = gson.toJsonTree(new ModConfig()).getAsJsonObject();
        var current = new ModConfig();
        current.normalize();
        for (int version = 0; version <= current.configVersion; version++) {
            var raw = new com.google.gson.JsonObject();
            raw.addProperty("configVersion", version);
            raw.addProperty("language", "zh_cn");
            for (String field : defaults.keySet()) {
                if (defaults.get(field).isJsonObject()) raw.add(field, com.google.gson.JsonNull.INSTANCE);
            }
            var migrated = gson.fromJson(raw, ModConfig.class);
            migrated.normalize();
            var once = gson.toJsonTree(migrated);
            var twice = gson.fromJson(once, ModConfig.class);
            twice.normalize();
            assertEquals(current.configVersion, twice.configVersion);
            assertEquals("zh_cn", twice.language);
            assertEquals(once, gson.toJsonTree(twice), "schema " + version);
        }
    }

    @Test
    void firstSaveAfterAReadFailureKeepsTheOriginalBytes(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("qcloudy_addition.json");
        byte[] broken = {'{', '"', (byte) 0xff};
        Files.write(file, broken);
        ConfigManager.saveFile(file, "{}", true);
        ConfigManager.saveFile(file, "{\"language\":\"zh_cn\"}", false);
        assertTrue(Files.readString(file).contains("zh_cn"));
        try (var files = Files.list(directory)) {
            var remaining = files.filter(path -> !path.equals(file)).toList();
            assertEquals(1, remaining.size());
            assertTrue(remaining.getFirst().toString().endsWith(".bak"));
            assertArrayEquals(broken, Files.readAllBytes(remaining.getFirst()));
        }
    }
}

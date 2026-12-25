package cloudy.autume.addition.config;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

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
}

package cloudy.autume.addition.inventory;

import cloudy.autume.addition.tracker.LocationTracker;
import net.minecraft.client.Minecraft;

import java.util.Locale;
import java.util.regex.Pattern;

public final class ProfileContext {
    private static final Pattern INVALID_PROFILE_CHAR = Pattern.compile("[^a-z0-9_-]");

    private ProfileContext() {
    }

    public static String key(Minecraft client) {
        String account = client.player == null ? "offline" : client.player.getUUID().toString();
        String profile = normalize(LocationTracker.profileName());
        return account + "_" + profile;
    }

    static String dimensionKey() {
        return LocationTracker.isRift() ? "rift" : "overworld";
    }

    private static String normalize(String value) {
        return INVALID_PROFILE_CHAR.matcher(value.toLowerCase(Locale.ROOT)).replaceAll("_");
    }
}

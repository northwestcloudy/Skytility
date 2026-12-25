package cloudy.autume.addition.update;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.util.Optional;
import java.util.regex.Pattern;

/** Strict parser for Skytility and pre-rename stable releases. */
public final class ReleaseManifest {
    public static final int SCHEMA_VERSION = 1;
    private static final Pattern VERSION = Pattern.compile("[0-9]+(?:\\.[0-9]+){2}");
    private static final Pattern SHA_256 = Pattern.compile("sha256:[0-9a-f]{64}");
    private static final String RELEASE_PATH = "/northwestcloudy/Skytility/releases/download/";
    private static final String LEGACY_PATH = "/northwestcloudy/QCloudy-Addition/releases/download/";

    private ReleaseManifest() {
    }

    public static Optional<AvailableRelease> findUpdate(String json, ReleaseBuildInfo build) {
        if (json == null || build == null || !build.checksStableReleases()) return Optional.empty();
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (integer(root, "schemaVersion") != SCHEMA_VERSION) return Optional.empty();
            if (!"Release".equals(string(root, "channel"))) return Optional.empty();

            long sequence = longInteger(root, "releaseSequence");
            if (sequence <= build.releaseBaselineSequence()) return Optional.empty();

            String version = string(root, "version");
            if (!VERSION.matcher(version).matches()) return Optional.empty();
            if (!("v" + version).equals(string(root, "tag"))) return Optional.empty();

            String suffix = version + "+" + build.minecraftVersion() + "-Release.jar";
            String currentName = "Skytility-" + suffix;
            String legacyName = "QCloudy_Addition-" + suffix;
            JsonElement assetsElement = root.get("assets");
            if (assetsElement == null || !assetsElement.isJsonArray()) return Optional.empty();
            String currentDigest = null;
            String legacyDigest = null;
            for (JsonElement element : assetsElement.getAsJsonArray()) {
                if (!element.isJsonObject()) continue;
                JsonObject asset = element.getAsJsonObject();
                if (!build.minecraftVersion().equals(string(asset, "minecraft"))) continue;
                String name = string(asset, "name");
                boolean legacy = legacyName.equals(name);
                if (!legacy && !currentName.equals(name)) continue;
                String digest = string(asset, "digest");
                if (!SHA_256.matcher(digest).matches()
                        || !officialReleaseAsset(string(asset, "url"), name, "v" + version, legacy)) {
                    return Optional.empty();
                }
                if (legacy) {
                    if (legacyDigest != null) return Optional.empty();
                    legacyDigest = digest;
                } else {
                    if (currentDigest != null) return Optional.empty();
                    currentDigest = digest;
                }
            }
            // Old clients require the old filename and repository path. An alias
            // represents one build only if its digest matches the canonical JAR.
            if (currentDigest == null && legacyDigest == null) return Optional.empty();
            if (currentDigest != null && legacyDigest != null && !currentDigest.equals(legacyDigest)) {
                return Optional.empty();
            }
            return Optional.of(new AvailableRelease(version, sequence));
        } catch (RuntimeException ignored) {
            // Malformed or incomplete remote data must fail closed.
        }
        return Optional.empty();
    }

    private static boolean officialReleaseAsset(String value, String expectedName, String tag, boolean legacy) {
        try {
            URI uri = URI.create(value);
            if (!"https".equalsIgnoreCase(uri.getScheme())) return false;
            if (!"github.com".equalsIgnoreCase(uri.getRawAuthority())) return false;
            if (uri.getRawQuery() != null || uri.getRawFragment() != null) return false;
            String path = uri.getRawPath().replace("%2B", "+").replace("%2b", "+");
            String suffix = tag + "/" + expectedName;
            return (RELEASE_PATH + suffix).equals(path) || legacy && (LEGACY_PATH + suffix).equals(path);
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    private static String string(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                ? value.getAsString() : "";
    }

    private static int integer(JsonObject object, String key) {
        long value = longInteger(object, key);
        return value >= Integer.MIN_VALUE && value <= Integer.MAX_VALUE ? (int) value : Integer.MIN_VALUE;
    }

    private static long longInteger(JsonObject object, String key) {
        JsonElement value = object.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            return Long.MIN_VALUE;
        }
        String raw = value.getAsString();
        if (!raw.matches("-?[0-9]+")) return Long.MIN_VALUE;
        return Long.parseLong(raw);
    }

    public record AvailableRelease(String version, long sequence) {
    }
}

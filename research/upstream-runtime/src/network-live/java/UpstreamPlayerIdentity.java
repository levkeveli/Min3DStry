import arc.Core;
import arc.Settings;
import arc.files.Fi;
import arc.util.serialization.Base64Coder;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import mindustry.Vars;
import mindustry.core.NetClient;
import mindustry.core.Platform;

/** Stock v160.8 settings and identities used by the native ConnectPacket encoder. */
record UpstreamPlayerIdentity(byte[] name, byte[] locale, byte[] usid, byte[] uuid, int color) {
    private static final String DEFAULT_NAME = "Min3DStry ARM11";
    private static final String NAME_EDITED = "m3ds-player-name-edited";

    static UpstreamPlayerIdentity load(Fi directory, String host) throws IOException {
        String graphicalLocale = Core.settings.getString("locale", "default");
        var settings = new Settings();
        settings.setDataDirectory(directory);
        settings.load();
        Core.settings = settings;
        String name = preferredName(settings);
        var language = Core.settings.getString("locale", graphicalLocale);
        if (language.equals("default")) language = Locale.getDefault().toString();
        String usid = NetClient.forSnapshotDispatch().getUsid(host);
        byte[] uuid;
        try {
            uuid = Base64Coder.decode(new Platform() {}.getUUID());
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid stock UUID in settings", invalid);
        }
        if (uuid.length != 8) throw new IOException("Expected an eight-byte UUID in stock settings");
        settings.forceSave();
        return new UpstreamPlayerIdentity(wireString(name), wireString(language), wireString(usid),
            uuid, preferredColor(settings));
    }

    static String preferredName(Settings settings) {
        var nameFile = settings.getDataDirectory().child("player-name.txt");
        String name = settings.getString("name", DEFAULT_NAME);
        if (!settings.getBool(NAME_EDITED, false)
                && nameFile.exists() && !nameFile.isDirectory() && nameFile.length() <= 256) {
            name = nameFile.readString("UTF-8");
        }
        String cleaned = validName(name);
        return cleaned == null ? DEFAULT_NAME : cleaned;
    }

    static boolean saveName(Settings settings, String name) {
        if (name == null) return false;
        String cleaned = validName(name);
        if (cleaned == null) return false;
        settings.put("name", cleaned);
        // Keep legacy files intact. An explicit edit makes the stock setting authoritative.
        settings.put(NAME_EDITED, true);
        settings.forceSave();
        return true;
    }

    static int preferredColor(Settings settings) {
        return settings.getInt("color-0", 0xffffffff);
    }

    static void saveColor(Settings settings, int paletteIndex) {
        settings.put("color-0", Vars.playerColors[paletteIndex].rgba8888());
        settings.forceSave();
    }

    private static String validName(String name) {
        var cleaned = name.trim();
        if (cleaned.indexOf('\0') >= 0) return null;
        while (cleaned.getBytes(StandardCharsets.UTF_8).length > Vars.maxNameLength) {
            cleaned = cleaned.substring(0, cleaned.offsetByCodePoints(cleaned.length(), -1));
        }
        cleaned = cleaned.trim();
        return cleaned.isEmpty() || cleaned.equals("[") || cleaned.equals("]") ? null : cleaned;
    }

    // TypeIO uses DataOutput.writeUTF. Feed the existing C serializer its
    // modified UTF-8 payload and a terminator, excluding the Java length prefix.
    private static byte[] wireString(String value) throws IOException {
        var buffer = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(buffer)) {
            out.writeUTF(value);
            out.writeByte(0);
        }
        return Arrays.copyOfRange(buffer.toByteArray(), 2, buffer.size());
    }
}

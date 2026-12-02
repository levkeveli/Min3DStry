import arc.Core;
import arc.Settings;
import arc.files.Fi;
import arc.struct.Seq;
import arc.util.io.Writes;
import arc.util.serialization.Base64Coder;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import mindustry.Vars;
import mindustry.core.NetClient;
import mindustry.core.Platform;
import mindustry.core.Version;
import mindustry.net.Packets.ConnectPacket;

/** Stock v160.8 settings and identities used by the ConnectPacket writer. */
record UpstreamPlayerIdentity(String name, String locale, String usid, byte[] uuid, int color) {
    private static final String DEFAULT_NAME = "Min3DStry ARM11";

    static UpstreamPlayerIdentity load(Fi directory, String host) throws IOException {
        String graphicalLocale = Core.settings.getString("locale", "default");
        var settings = new Settings();
        settings.setDataDirectory(directory);
        settings.load();
        Core.settings = settings;
        var nameFile = directory.child("player-name.txt");
        String name = settings.getString("name", DEFAULT_NAME);
        if (nameFile.exists() && nameFile.length() <= 256) name = nameFile.readString("UTF-8").trim();
        name = usableName(name);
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
        return new UpstreamPlayerIdentity(name, language, usid, uuid, settings.getInt("color-0", 0xffffffff));
    }

    private static String usableName(String name) {
        var cleaned = name.trim();
        if (cleaned.isEmpty() || cleaned.equals("[") || cleaned.equals("]") || cleaned.indexOf('\0') >= 0) {
            return DEFAULT_NAME;
        }
        while (cleaned.getBytes(StandardCharsets.UTF_8).length > Vars.maxNameLength) {
            cleaned = cleaned.substring(0, cleaned.offsetByCodePoints(cleaned.length(), -1));
        }
        return cleaned;
    }

    byte[] connectPayload(int version, Seq<String> mods) throws IOException {
        if (mods.size > Byte.MAX_VALUE) throw new IOException("Too many mods for the stock ConnectPacket");
        var packet = new ConnectPacket();
        packet.versionType = "official";
        packet.name = name;
        packet.locale = locale;
        packet.usid = usid;
        packet.uuid = new String(Base64Coder.encode(uuid));
        packet.color = color;
        packet.mods = mods;
        packet.mobile = Vars.mobile;
        var buffer = new ByteArrayOutputStream();
        int previousBuild = Version.build;
        try {
            Version.build = version;
            packet.write(Writes.get(new DataOutputStream(buffer)));
        } finally {
            Version.build = previousBuild;
        }
        return buffer.toByteArray();
    }
}

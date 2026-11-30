import arc.Core;
import arc.Settings;
import arc.files.Fi;
import arc.struct.Seq;
import arc.util.io.Reads;
import arc.util.serialization.Base64Coder;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.zip.CRC32;
import mindustry.core.Version;
import mindustry.net.Packets.ConnectPacket;

/** Verify stock settings reuse, profile separation and the original ConnectPacket payload. */
public final class UpstreamPlayerIdentityReference {
    public static void main(String[] args) throws Exception {
        Fi root = new Fi(Files.createTempDirectory("m3ds-identity-").toFile());
        try {
            var a = root.child("profile-a");
            var b = root.child("profile-b");
            a.mkdirs();
            b.mkdirs();
            var settings = new Settings();
            settings.setDataDirectory(a);
            settings.load();
            settings.put("name", "Stock name");
            settings.put("locale", "de");
            settings.put("color-0", 0x123456ff);
            settings.forceSave();
            Core.settings = settings;
            var first = UpstreamPlayerIdentity.load(a, "127.0.0.1");
            if (!first.name().equals("Stock name") || !first.locale().equals("de")
                    || first.color() != 0x123456ff || first.uuid().length != 8) throw new AssertionError("Stock settings");
            String unicodeName = "\u00c9toile-\ud83d\ude80";
            a.child("player-name.txt").writeString(unicodeName, false, "UTF-8");
            var reopened = UpstreamPlayerIdentity.load(a, "127.0.0.1");
            if (!reopened.name().equals(unicodeName) || !Arrays.equals(first.uuid(), reopened.uuid())
                    || !first.usid().equals(reopened.usid())) throw new AssertionError("Reopened identity");
            var otherServer = UpstreamPlayerIdentity.load(a, "192.0.2.1");
            if (!Arrays.equals(first.uuid(), otherServer.uuid()) || first.usid().equals(otherServer.usid())) {
                throw new AssertionError("Per-server user ID");
            }
            var secondProfile = UpstreamPlayerIdentity.load(b, "127.0.0.1");
            if (!secondProfile.name().equals("Min3DStry ARM11") || Arrays.equals(first.uuid(), secondProfile.uuid())
                    || first.usid().equals(secondProfile.usid())) throw new AssertionError("Separate profiles");
            checkPacket(reopened);
            System.out.println("UPSTREAM_PLAYER_IDENTITY_REFERENCE persisted=ok servers=2 profiles=2 utf=ok");
        } finally {
            root.deleteDirectory();
        }
    }

    private static void checkPacket(UpstreamPlayerIdentity identity) throws Exception {
        var mods = new Seq<String>();
        for (int index = 0; index < 40; index++) mods.add("fixture-mod-" + index + ":1");
        mods.add("fixture-\u00e9:2");
        int previousBuild = Version.build;
        byte[] payload = identity.connectPayload(159, mods);
        var decoded = new ConnectPacket();
        try (var data = new DataInputStream(new ByteArrayInputStream(payload))) {
            decoded.read(Reads.get(data));
            // Stock ConnectPacket.write appends the CRC in an eight-byte long.
            // Its reader base64-encodes the entire identity and checksum field.
            byte[] uuid = identity.uuid();
            var expectedCrc = new CRC32();
            expectedCrc.update(uuid);
            byte[] networkUuid = Base64Coder.decode(decoded.uuid);
            if (networkUuid.length != uuid.length + Long.BYTES
                    || !Arrays.equals(uuid, Arrays.copyOf(networkUuid, uuid.length))
                    || ByteBuffer.wrap(networkUuid).getLong(uuid.length) != expectedCrc.getValue()) {
                throw new AssertionError("The stock ConnectPacket UUID or CRC differs");
            }
            if (Version.build != previousBuild || decoded.version != 159
                    || !decoded.name.equals(identity.name()) || !decoded.locale.equals(identity.locale())
                    || !decoded.usid.equals(identity.usid()) || decoded.color != identity.color()
                    || !mods.equals(decoded.mods) || data.read() != -1) {
                throw new AssertionError("The stock server decoded a different ConnectPacket");
            }
        }
        System.out.println("UPSTREAM_CONNECT_PAYLOAD mods=41 identity=stock version=159 crc=stock");
    }
}

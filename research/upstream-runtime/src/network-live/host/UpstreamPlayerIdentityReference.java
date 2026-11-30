import arc.Core;
import arc.Settings;
import arc.files.Fi;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.nio.file.Files;
import java.util.Arrays;
import mindustry.Vars;

/** Verify stock settings reuse, profile separation and the native UTF payload. */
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
            if (!wire(first.name()).equals("Stock name") || !wire(first.locale()).equals("de")
                    || first.color() != 0x123456ff || first.uuid().length != 8) throw new AssertionError("Stock settings");
            String legacyName = "\u00c9toile-\ud83d\ude80";
            a.child("player-name.txt").writeString(legacyName, false, "UTF-8");
            var reopened = UpstreamPlayerIdentity.load(a, "127.0.0.1");
            if (!wire(reopened.name()).equals(legacyName) || !Arrays.equals(first.uuid(), reopened.uuid())
                    || !Arrays.equals(first.usid(), reopened.usid())) throw new AssertionError("Reopened identity");
            var legacy = a.child("player-name.txt");
            if (UpstreamPlayerIdentity.saveName(Core.settings, null)
                    || UpstreamPlayerIdentity.saveName(Core.settings, "   ")
                    || !UpstreamPlayerIdentity.preferredName(Core.settings).equals(legacyName)) {
                throw new AssertionError("Cancel or blank input changed the profile");
            }
            String editedName = "Couleur-\u00e9\ud83d\ude80";
            if (!UpstreamPlayerIdentity.saveName(Core.settings, "  " + editedName + "  ")) {
                throw new AssertionError("The name editor rejected UTF-8");
            }
            UpstreamPlayerIdentity.saveColor(Core.settings, 15);
            int editedColor = Vars.playerColors[15].rgba8888();
            var edited = UpstreamPlayerIdentity.load(a, "127.0.0.1");
            if (!wire(edited.name()).equals(editedName) || edited.color() != editedColor
                    || !Arrays.equals(first.uuid(), edited.uuid()) || !Arrays.equals(first.usid(), edited.usid())
                    || !legacy.readString("UTF-8").equals(legacyName)
                    || !Core.settings.getString("name").equals(editedName)
                    || Core.settings.getInt("color-0") != editedColor) {
                throw new AssertionError("The stock settings, legacy name, or original IDs changed unexpectedly");
            }
            String boundaryName = "\u00e9".repeat(Vars.maxNameLength / 2);
            if (!UpstreamPlayerIdentity.saveName(Core.settings, boundaryName + "\ud83d\ude80")
                    || !wire(UpstreamPlayerIdentity.load(a, "127.0.0.1").name()).equals(boundaryName)) {
                throw new AssertionError("The stock name length must preserve UTF-8 code points");
            }
            var otherServer = UpstreamPlayerIdentity.load(a, "192.0.2.1");
            if (!Arrays.equals(first.uuid(), otherServer.uuid()) || Arrays.equals(first.usid(), otherServer.usid())) {
                throw new AssertionError("Per-server user ID");
            }
            var secondProfile = UpstreamPlayerIdentity.load(b, "127.0.0.1");
            if (!wire(secondProfile.name()).equals("Min3DStry ARM11") || Arrays.equals(first.uuid(), secondProfile.uuid())
                    || Arrays.equals(first.usid(), secondProfile.usid())) throw new AssertionError("Separate profiles");
            System.out.println("UPSTREAM_PLAYER_IDENTITY_REFERENCE persisted=ok servers=2 profiles=2 utf=ok");
            System.out.println("UPSTREAM_PLAYER_PROFILE_REFERENCE edit=ok color=stock ids=unchanged legacy=preserved");
        } finally {
            root.deleteDirectory();
        }
    }

    private static String wire(byte[] payload) throws Exception {
        var utf = new byte[payload.length + 1];
        int length = payload.length - 1;
        if (payload[length] != 0) throw new AssertionError("Native string terminator");
        utf[0] = (byte)(length >>> 8);
        utf[1] = (byte)length;
        System.arraycopy(payload, 0, utf, 2, length);
        try (var data = new DataInputStream(new ByteArrayInputStream(utf))) {
            return data.readUTF();
        }
    }
}

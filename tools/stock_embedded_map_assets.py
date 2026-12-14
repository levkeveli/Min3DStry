#!/usr/bin/env python3
"""Write an embedded map asset with the stock game and verify a port save."""

import argparse
from pathlib import Path
import shutil
import struct
import tempfile
import time
import zipfile
import zlib

from campaign_settings_fixture import stock_console
from verify_azahar import inspect_png


MARKER = "STOCK_EMBEDDED_MAP_ASSET"
DRAW_COLORS = ((247, 36, 198), (29, 221, 186), (250, 185, 29), (98, 60, 245))


def sprite_fixture():
    """An asymmetric 32-pixel test pattern for checking color and orientation."""
    def chunk(name, payload):
        return struct.pack(">I", len(payload)) + name + payload + struct.pack(">I", zlib.crc32(name + payload))

    def row(y):
        return b"\0" + b"".join(bytes((*DRAW_COLORS[2 * (y >= 16) + (x >= 16)], 255)) for x in range(32))

    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 32, 32, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(b"".join(row(y) for y in range(32)))) + chunk(b"IEND", b""))


def has_map_sprite(pixels):
    def matches(actual, expected):
        # The native tint pass can round an 8-bit component down by one.
        return actual is not None and all(abs(a - b) <= 1 for a, b in zip(actual, expected))

    for (x, y), color in pixels.items():
        if not matches(color, DRAW_COLORS[0]):
            continue
        for step in (2, 4, 6, 8, 12, 16):
            if (matches(pixels.get((x + step, y)), DRAW_COLORS[1])
                    and matches(pixels.get((x, y + step)), DRAW_COLORS[2])
                    and matches(pixels.get((x + step, y + step)), DRAW_COLORS[3])):
                return True
    return False


def capture_map_sprite(rpc, destination, *, present=True, timeout=12):
    points = tuple((x, y) for y in range(70, 180, 2) for x in range(122, 294, 2))
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        screenshot = rpc.screenshot(res_scale=1)
        frame = inspect_png(screenshot, points)
        if (frame["width"], frame["height"]) == (400, 480) and frame["top_distinct_colors"] >= 8:
            if has_map_sprite(frame["samples"]) == present:
                destination.write_bytes(screenshot)
                return
        time.sleep(0.3)
    raise AssertionError(f"Unexpected embedded sprite visibility in {destination.name}")


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--java", default="java")
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--directory", type=Path, required=True)
    parser.add_argument("--stock-bundle", type=Path, help="Original English bundle.properties for the fixture")
    parser.add_argument("--sprite-block", action="store_true",
                        help="Add a stock-authored Router with a distinct visual test sprite")
    parser.add_argument("--readback", action="store_true")
    args = parser.parse_args(argv)
    if not args.readback and args.stock_bundle is None:
        parser.error("--stock-bundle is required when generating the fixture")
    args.directory.mkdir(parents=True, exist_ok=True)

    with tempfile.TemporaryDirectory(prefix="m3ds-embedded-map-") as temporary:
        root = Path(temporary)
        if args.readback:
            shutil.copyfile(args.directory / "roundtrip.msav", root / "roundtrip.msav")
            shutil.copytree(args.directory / "profile/assetCache", root / "assetCache")
            shutil.copyfile(args.directory / "expected.png", root / "expected.png")
            script = """
                const Fi = Packages.arc.files.Fi, SaveIO = Packages.mindustry.io.SaveIO;
                Vars.assetCacheDirectory = Fi.get('assetCache');
                Vars.assetCache = new Packages.mindustry.mod.DataAssetCache();
                Vars.assetCache.load();
                SaveIO.load(Fi.get('roundtrip.msav'));
                const image = Vars.state.data.getImages().first();
                if (image.path !== 'fixture.png' || !image.isCached()
                    || !Packages.java.util.Arrays.equals(image.getCacheFile().readBytes(), Fi.get('expected.png').readBytes()))
                    throw 'Stock Java lost the cached image';
            """
            if args.sprite_block:
                script += """
                    if (String(Vars.world.tile(76, 125).block().name) !== 'dp-fixture')
                        throw 'Stock Java lost the authored Router';
                """
        else:
            with zipfile.ZipFile(args.server) as archive:
                (root / "glacier.msav").write_bytes(archive.read("maps/default/glacier.msav"))
                (root / "expected.png").write_bytes(sprite_fixture() if args.sprite_block else archive.read("icons/icon.png"))
            shutil.copyfile(args.stock_bundle, root / "stock.properties")
            (root / "map.properties").write_text(
                "stats.wave=Embedded Glacier wave\nfixture.map=Glacier\n", encoding="ascii")
            script = """
                const Fi = Packages.arc.files.Fi, SaveIO = Packages.mindustry.io.SaveIO;
                Vars.world.loadMap(Packages.mindustry.io.MapIO.createMap(Fi.get('glacier.msav'), false));
                Vars.logic.play();
                const image = new Packages.mindustry.mod.data.ImageAsset();
                image.readOverride('fixture.png', Fi.get('expected.png'));
                const bundle = new Packages.mindustry.mod.data.BundleAsset();
                bundle.readOverride('bundle.properties', Fi.get('map.properties'));
                const assets = Packages.arc.struct.Seq.with(image, bundle);
                __ASSETS__
                const options = new Packages.mindustry.io.SaveOptions();
                options.embedAssets = true;
                options.extraTags = Vars.state.map.tags;
                SaveIO.save(Fi.get('embedded.msav'), options);
            """
            install = "Vars.state.data.load(assets);"
            if args.sprite_block:
                install = """
                    const blockType = Packages.mindustry.ctype.ContentType.block;
                    const fixture = new Packages.mindustry.mod.data.ContentAsset('fixture.json', blockType,
                        '{"type":"Router","name":"Fixture Router","health":80,"size":1,"requirements":[]}');
                    assets.add(fixture);
                    Vars.state.data.load(assets);
                    const router = Vars.content.getByName(blockType, 'dp-fixture');
                    if (router === null || router.getClass().getSimpleName() !== 'Router')
                        throw 'Stock Java did not load the fixture Router';
                    Vars.world.tile(76, 125).setBlock(router, Packages.mindustry.game.Team.sharded);
                    const core = Vars.state.rules.defaultTeam.core();
                    const nearSpawn = Vars.world.tile(core.tile.x + 3, core.tile.y);
                    nearSpawn.setBlock(router, Vars.state.rules.defaultTeam);
                """
            script = script.replace("__ASSETS__", install)
        stock_console(args.java, args.server, root, " ".join(script.splitlines()) + f" return '{MARKER}';", MARKER)
        if not args.readback:
            for name in ("embedded.msav", "expected.png", "stock.properties", "glacier.msav"):
                shutil.copyfile(root / name, args.directory / name)
    print(f"{MARKER} {'stock-readback' if args.readback else 'stock-source'}=ok")


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Paint both stock Canvas sizes in New 3DS Azahar and check their saved pixels in Java."""

import argparse
from pathlib import Path
import shutil
import time

from campaign_settings_fixture import stock_console
from verify_upstream_factory_plans import start_server, stock_command, write_movie
from verify_upstream_live_net import stop, wait_for
import verify_upstream_singleplayer as sp


def create_fixture(args):
    root = args.output / "stock-fixture"
    root.mkdir()
    log = root / "server.log"
    server = start_server(args, root, log)
    try:
        wait_for(log, server, r"Server loaded\.", 30)
        stock_command(server, log, f"config port {args.port}\nhost Glacier sandbox",
                      rf"Opened a server on port {args.port}\.")
        stock_command(server, log,
                      'js (() => { Vars.state.rules.waves = false; const team = Vars.state.rules.defaultTeam; '
                      'Vars.world.tile(86, 26).setBlock(Blocks.canvas, team); '
                      'Vars.world.tile(76, 26).setBlock(Blocks.largeCanvas, team); '
                      'return "STOCK_CANVASES_READY"; })()', "STOCK_CANVASES_READY")
        stock_command(server, log, "save native-canvases", r"Saved to .*native-canvases\.msav")
        if args.jpeg:
            script = """
                const Image = Packages.java.awt.image.BufferedImage;
                const photo = new Image(3, 3, Image.TYPE_INT_RGB);
                for (let y = 0; y < 3; y++) for (let x = 0; x < 3; x++) photo.setRGB(x, y, 0x2c5e3b);
                if (!Packages.javax.imageio.ImageIO.write(photo, "jpeg", Packages.arc.files.Fi.get("incoming.jpeg").file()))
                    throw "Could not generate JPEG fixture";
                return "CANVAS_JPEG_READY";
            """
            stock_command(server, log, "js (() => { " + " ".join(script.splitlines()) + " })()", "CANVAS_JPEG_READY")
    finally:
        stop(server)
    return root / "config/saves/native-canvases.msav"


def check_stock(args, save):
    root = args.output / "stock-readback"
    root.mkdir()
    shutil.copyfile(save, root / "native-canvases.msav")
    imported = "if (large.getPixel(275) !== 5) throw 'The large Canvas lost its imported JPEG center';" if args.jpeg else ""
    script = """
        SaveIO.load(Packages.arc.files.Fi.get("native-canvases.msav"));
        const small = Vars.world.tile(86, 26).build, large = Vars.world.tile(76, 26).build;
        if (small.block !== Blocks.canvas || large.block !== Blocks.largeCanvas) throw "Wrong canvas blocks";
        if (small.getPixel(0) !== 1 || small.getPixel(1) !== 1 || small.getPixel(2) !== 0)
            throw "The small Canvas lost its two painted pixels";
        if (large.getPixel(575) !== 15 || large.getPixel(574) !== 0)
            throw "The large Canvas lost its sixteenth palette color";
    """ + imported + """
        return "STOCK_CANVASES_REOPENED";
    """
    stock_console(args.java, args.server, root, " ".join(script.splitlines()), "STOCK_CANVASES_REOPENED")


def capture_palette(rpc, destination, size):
    samples = tuple((218 + col * 36, 303 + row * 18) for row in range(size // 6) for col in range(4))
    deadline = time.monotonic() + 8
    while True:
        png = rpc.screenshot(res_scale=1)
        info = sp.az.inspect_png(png, samples)
        palette = info["samples"]
        if (info["width"], info["height"]) == (400, 480) and len(set(palette.values())) == len(samples):
            destination.write_bytes(png)
            return
        if time.monotonic() >= deadline:
            destination.write_bytes(png)
            raise AssertionError(f"Expected every stock {size}×{size} palette color on the lower display")
        time.sleep(0.15)


def replay(args, fixture):
    sd = (args.output / "sdmc").resolve()
    app = sd / "3ds/min3dstry"
    app.mkdir(parents=True)
    sp.stage_direct_startup(sd)
    (app / "native-view.txt").touch()
    save = app / "singleplayer-save.msav"
    shutil.copyfile(fixture, save)
    if args.jpeg:
        shutil.copyfile(args.output / "stock-fixture/incoming.jpeg", app / "incoming.jpeg")
    movie = args.output / "canvas.ctm"
    buttons = {
        63: sp.KEY_X, 70: sp.KEY_RIGHT, 103: sp.KEY_RIGHT | sp.KEY_A, 111: sp.KEY_START,
        120: sp.KEY_B, 128: sp.KEY_B, 144: sp.KEY_X, 151: sp.KEY_RIGHT,
    }
    taps = {
        55: (240, 120), 77: (160, 140), 90: (222, 63), 97: (10, 57),
        136: (80, 120), 158: (160, 140),
    }
    if args.jpeg:
        # CTM records the regular PAD service, which does not deliver ZL via New 3DS extended input.
        buttons.update({217: sp.KEY_A, 239: sp.KEY_B, 247: sp.KEY_B, 255: sp.KEY_START})
        # This isolated fixture shows incoming.jpeg directly below Parent directory.
        taps.update({167: (40, 227), 175: (160, 86), 184: (290, 117), 191: (151, 197), 199: (120, 227),
                     207: (160, 86), 231: (280, 227), 266: (160, 86)})
    else:
        buttons.update({190: sp.KEY_B, 198: sp.KEY_B, 206: sp.KEY_START})
        taps.update({170: (290, 117), 177: (151, 197), 184: (280, 227), 214: (160, 86)})
    write_movie(movie, "new3ds", seconds=285 if args.jpeg else 245, buttons=buttons, taps=taps)
    azahar = sp.az.resolve_azahar_bin(args.azahar)
    if args.portable_profile is None:
        config, log = sp.az.resolve_azahar_paths(azahar)
    else:
        config = args.portable_profile / "config/qt-config.ini"
        log = args.portable_profile / "log/azahar_log.txt"
    originals = {path: path.read_bytes() if path.is_file() else None for path in (config, log)}
    emulator = rpc = None
    try:
        config.parent.mkdir(parents=True, exist_ok=True)
        storage = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"}}
        config.write_text(sp.az.patch_qt_config_text((originals[config] or b"").decode("utf-8"), storage),
                          encoding="utf-8")
        emulator, rpc = sp._launch_azahar("new3ds", args.rom, azahar, config, log, movie)
        for x, size, length in ((86, 12, 54), (76, 24, 288)):
            sp._wait_for_log(log, emulator, rf"UPSTREAM_NATIVE_CANVAS_OPEN x={x} y=26 size={size}\b", 130)
            image = args.output / f"canvas-{size}.png"
            capture_palette(rpc, image, size)
            sp._wait_for_log(log, emulator, rf"UPSTREAM_NATIVE_CANVAS_APPLY x={x} y=26 bytes={length}\b", 110)
        sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_SESSION saved=true", 50)
    finally:
        if rpc is not None:
            rpc.close()
        if emulator is not None:
            sp._stop_proc(emulator, azahar)
        if log.is_file():
            shutil.copyfile(log, args.output / "azahar.log")
        for path, data in originals.items():
            if data is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(data)
    check_stock(args, save)
    if args.jpeg:
        exported = app / "canvas.png"
        points = ((11, 11), (23, 23))
        info = sp.az.inspect_png(exported.read_bytes(), points)
        if (info["width"], info["height"]) != (24, 24) or info["samples"] != {
            (11, 11): (44, 94, 59), (23, 23): (235, 108, 152),
        }:
            raise AssertionError(f"PNG did not contain the imported JPEG center and the new corner: {info['samples']}")
        print("[PASS] ARM11 imported JPEG and exported the edited draft as stock PNG", flush=True)
    print("[PASS] New 3DS painted both stock Canvas sizes and Java reopened the saved pixels", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--java", default="java")
    parser.add_argument("--azahar")
    parser.add_argument("--portable-profile", type=Path)
    parser.add_argument("--port", type=int, default=16737)
    parser.add_argument("--jpeg", action="store_true", help="Also verify JPEG import and native PNG export")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    args.output.mkdir(parents=True)
    replay(args, create_fixture(args))


if __name__ == "__main__":
    main()

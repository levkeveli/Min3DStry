#!/usr/bin/env python3
"""Replay the stock ARM11 map editor and inspect its export in unmodified Java."""

import argparse
from pathlib import Path
import re
import shutil
import struct
import tempfile
import time
import zipfile
import zlib

from campaign_settings_fixture import stock_console
from stock_embedded_map_assets import capture_map_sprite
from verify_native_linked_camera import capture
from verify_upstream_campaign_launch import write_input_replay
from verify_upstream_factory_plans import write_movie
import verify_upstream_singleplayer as sp


def stage_map_assets(args, root):
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    row = b"\x00" + b"\xc6\x73\x42\xff" * 128 + b"\x24\xa8\xdd\xff" * 128
    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">2I5B", 256, 128, 8, 6, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(row * 128)) + chunk(b"IEND", b"")
    entries = {
        "patches/duct.json": (b'{"block":{"duct":{"speed":7.5,"hasLiquids":true}},'
                              b'"unit":{"dagger":{"weapons.0.shoot.shots":3}}}'),
        "bundles/bundle.properties": b"fixture=Map preview\n",
        "content/blocks/fixture-router.json": b'{"type":"Router","name":"Fixture Router","health":80,"size":1,"requirements":[]}',
        "sprites/preview.png": png,
        "sounds/preview.ogg": args.asset_ogg.read_bytes(),
        "music/preview.mp3": args.asset_mp3.read_bytes(),
    }
    with zipfile.ZipFile(root / "preview-assets.zip", "w", zipfile.ZIP_DEFLATED) as archive:
        for name, data in entries.items():
            archive.writestr(name, data)


def capture_editor_keyboard(rpc, destination, timeout):
    # Sample the inside of all ten top-row key cells, in native stacked mode.
    keys = tuple((42 + 32 * column, 306) for column in range(10))
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        screenshot = rpc.screenshot(res_scale=1)
        colors = sp.az.inspect_png(screenshot, keys)
        if (colors["width"], colors["height"]) == (400, 480) and all(
            pixel == (38, 45, 52) for pixel in colors["samples"].values()
        ):
            destination.write_bytes(screenshot)
            return
        time.sleep(0.3)
    raise AssertionError("The editor keyboard did not appear on the bottom screen")


def compare_stock(args, exported, x, y, original, replacement, line_end=None):
    with tempfile.TemporaryDirectory(prefix="m3ds-editor-readback-") as temp:
        directory = Path(temp)
        shutil.copyfile(args.map, directory / "original.msav")
        shutil.copyfile(exported, directory / "edited.msav")
        if args.native_waves:
            shutil.copyfile(exported.parents[1] / "waves-clipboard.json", directory / "waves-clipboard.json")
        author = " + '3'" if args.native_ui else ""
        width_delta = 10 if args.native_resize else 0
        edited_x = x + 3 if args.native_resize else x
        new_floor = "if (floorAt(0, 0) !== 'stone') throw 'Missing stock stone fill';" if args.native_resize else ""
        check_waves = """
            const checkGroups = groups => {
                if (groups.size !== 1) throw 'Expected one edited group';
                const group = groups.first();
                if (String(group.type.name) !== 'dagger' || group.begin !== 2
                    || group.spacing !== 2 || group.unitAmount !== 4)
                    throw 'Unexpected imported and edited stock wave group';
            };
            checkGroups(edited.rules().spawns);
            checkGroups(Vars.maps.readWaves(Fi.get('waves-clipboard.json').readString('UTF-8')));
        """ if args.native_waves else ""
        check_assets = ""
        if args.native_assets:
            source = exported.parents[1] / "preview-assets.zip"
            with zipfile.ZipFile(source) as archive:
                clipboard = exported.parents[1] / "asset-clipboard.txt"
                if clipboard.read_bytes() != archive.read("bundles/bundle.properties"):
                    raise AssertionError("Native asset clipboard changed the stock bundle bytes")
                with zipfile.ZipFile(exported.parents[1] / "images.zip") as sprites:
                    if sprites.namelist() != ["preview.png"] or sprites.read("preview.png") != archive.read("sprites/preview.png"):
                        raise AssertionError("Native sprite ZIP must retain only the original PNG")
                archive.extractall(directory / "original-assets")
            check_assets = """
                const assets = Vars.state.data.getAllAssets();
                const duct = Vars.content.block('duct');
                const shots = Vars.content.unit('dagger').weapons.first().shoot.shots;
                const router = Vars.content.block('dp-fixture-router');
                if (assets.size !== 6 || duct.speed !== 7.5 || duct.hasLiquids || shots !== 3
                    || router == null || router.health !== 80)
                    throw 'Stock Java missed the assets, speed patch, or protected field';
                for (let index = 0; index < assets.size; index++) {
                    const asset = assets.get(index);
                    const expected = Fi.get('original-assets/' + asset.getFullPath()).readBytes();
                    const bytes = asset.isAlwaysEmbedded() ? asset.getData() : asset.getCacheFileNoNull().readBytes();
                    if (!Packages.java.util.Arrays.equals(expected, bytes))
                        throw 'Stock save changed ' + asset.getFullPath();
                }
            """
        line_before = line_after = ""
        sprite_before = sprite_after = ""
        if args.native_map_sprite:
            sprite_before = "const originalImage = Vars.state.data.getImages().first().getCacheFile().readBytes();"
            sprite_after = """
                const tile = Vars.world.tile(76, 125);
                const image = Vars.state.data.getImages().first();
                if (String(tile.block().name) !== 'dp-fixture' || String(image.path) !== 'fixture.png'
                    || !Packages.java.util.Arrays.equals(image.getCacheFile().readBytes(), originalImage))
                    throw 'Embedded Router or PNG bytes changed';
            """
        if line_end is not None:
            end_x, end_y = line_end
            line_before = f"""
                const offAxisFloor = floorAt({end_x}, {end_y});
                let changedBeyondCenter = false;
                for (let tx = {x + 1}; tx <= {end_x}; tx++) {{
                    if (floorAt(tx, {y}) !== '{replacement}') changedBeyondCenter = true;
                }}
                if (!changedBeyondCenter) throw 'Glacier fixture has no distinct floor along the line';
            """
            line_after = f"""
                for (let tx = {x + 1}; tx <= {end_x}; tx++) {{
                    if (floorAt(tx, {y}) !== '{replacement}') throw 'Missing orthogonal line tile ' + tx;
                }}
                if (floorAt({end_x}, {end_y}) !== offAxisFloor) throw 'Line painted the off-axis endpoint';
            """
        script = f"""
            const Fi = Packages.arc.files.Fi, MapIO = Packages.mindustry.io.MapIO,
                  SaveIO = Packages.mindustry.io.SaveIO;
            const load = name => {{
                Vars.logic.reset();
                const map = MapIO.createMap(Fi.get(name), true);
                SaveIO.load(map.file);
                return map;
            }};
            const floorAt = (x, y) => String(Vars.world.tile(x, y).floor().name);
            const original = load('original.msav');
            if (String(Vars.world.tile({x},{y}).floor().name) !== '{original}')
                throw 'Unexpected original floor';
            {line_before}
            {sprite_before}
            const edited = load('edited.msav');
            if (edited.width !== original.width + {width_delta} || edited.height !== original.height)
                throw 'Unexpected exported map dimensions';
            if (String(edited.name()) !== String(original.name()))
                throw 'Unexpected exported name: ' + edited.name();
            if (String(edited.tags.get("author", "")) !== String(original.tags.get("author", "")){author})
                throw 'Unexpected exported author: ' + edited.tags.get("author", "");
            if (String(edited.tags.get("genfilters", "")) !== String(original.tags.get("genfilters", "")))
                throw 'Unexpected exported generation metadata';
            if (floorAt({edited_x}, {y}) !== '{replacement}')
                throw 'Unexpected exported floor: ' + floorAt({edited_x}, {y});
            {new_floor}
            {check_waves}
            {check_assets}
            {line_after}
            {sprite_after}
            return 'STOCK_EDITOR_EXPORT_REOPENED';
        """
        stock_console(args.java, args.server, directory, " ".join(script.splitlines()), "STOCK_EDITOR_EXPORT_REOPENED")


def hidden_grid_matches(png, half_tile_pixels):
    column_centres = (200, 301)
    row_centres = (100, 360)
    # Avoid the map-centre guides and tile cursor. A true grid repeats in both directions.
    vertical = [tuple((200 + cell * half_tile_pixels + offset, 301) for offset in (-1, 0, 1))
                for cell in (-5, -3, 3, 5)]
    horizontal = [tuple((100, 360 + cell * half_tile_pixels + offset) for offset in (-1, 0, 1))
                  for cell in (-5, -3, 3, 5)]
    lines = vertical + horizontal
    points = (column_centres, row_centres, *(point for line in lines for point in line))
    info = sp.az.inspect_png(png, points)
    pixels = info["samples"]
    clear = pixels[column_centres]
    return (info["width"], info["height"]) == (400, 480) and info["top_distinct_colors"] == 1 and (
        pixels[row_centres] == clear
        and all(any(pixels[point] != clear for point in line) for line in lines)
    )


def capture_hidden_grid(rpc, output, half_tile_pixels):
    deadline = time.monotonic() + 8
    while time.monotonic() < deadline:
        png = rpc.screenshot(res_scale=1)
        if hidden_grid_matches(png, half_tile_pixels):
            output.write_bytes(png)
            return
        time.sleep(0.2)
    raise AssertionError(f"Missing bottom-only grid with all map layers hidden: {half_tile_pixels * 2}px/tile")


def verify_editor_display(emulator, rpc, log, output):
    sp._wait_for_log(log, emulator,
        r"(?s)UPSTREAM_NATIVE_EDITOR_DISPLAY grid=true floor=true terrain=true buildings=true.*?"
        r"UPSTREAM_NATIVE_EDITOR_DISPLAY grid=true floor=false terrain=true buildings=true.*?"
        r"UPSTREAM_NATIVE_EDITOR_DISPLAY grid=true floor=false terrain=false buildings=true.*?"
        r"UPSTREAM_NATIVE_EDITOR_DISPLAY grid=true floor=false terrain=false buildings=false", 105)
    capture_hidden_grid(rpc, output / "editor-grid-1x.png", 8)
    sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_CAMERA zoom=2\.0\b", 25)
    capture_hidden_grid(rpc, output / "editor-grid-2x.png", 16)
    sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_EXIT discard=false", 35)


def verify_picker(proc, rpc, log, output):
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_EDITOR_PICKER bundled=[1-9]\d*", 95)
    deadline = time.monotonic() + 8
    header, first_choice = (50, 270), (50, 300)
    while True:
        png = rpc.screenshot(res_scale=1)
        colors = sp.az.inspect_png(png, (header, first_choice))
        if (colors["width"], colors["height"]) == (400, 480) and (
            colors["samples"][header], colors["samples"][first_choice]
        ) == ((38, 45, 52), (208, 170, 101)):
            (output / "editor-picker.png").write_bytes(png)
            break
        if time.monotonic() >= deadline:
            raise AssertionError("The bottom-screen editor chooser did not render")
        time.sleep(0.15)
    sp._wait_for_log(log, proc, r"UPSTREAM_EDITOR_OPEN source=(?!Glacier-SD\.msav )[^\r\n]+\.msav width=[1-9]\d*", 65)
    sp._wait_for_log(log, proc, r"UPSTREAM_TITLE_RETURN\b", 75)
    sp._wait_for_log(log, proc, r"(?s)UPSTREAM_TITLE_RETURN\b.*?UPSTREAM_NATIVE_TITLE_ACTION row=2 input=touch", 85)
    sp._wait_for_log(log, proc, r"UPSTREAM_EDITOR_OPEN source=Glacier-SD\.msav width=150 height=250", 100)
    paint = r"UPSTREAM_EDITOR_STROKE action=pencil x=75 y=125 floor=(?!ice\b)([\w-]+)"
    report = sp._wait_for_log(log, proc, paint, 30)
    sp._wait_for_log(log, proc, r"UPSTREAM_EDITOR_EXPORTED file=Edited-1\.msav", 50)
    sp._wait_for_log(log, proc, r"(?s)UPSTREAM_EDITOR_EXPORTED file=Edited-1\.msav.*?UPSTREAM_TITLE_RETURN", 30)
    return re.search(paint, report).group(1)


def replay(args, model, azahar, config, log):
    output = args.output / model
    sd = (output / "virtual-sd").resolve()
    root = sd / "3ds/min3dstry"
    root.mkdir(parents=True)
    if args.native_ui or args.native_picker:
        source = root / "maps/imports/Glacier-SD.msav"
        source.parent.mkdir(parents=True, exist_ok=True)
    else:
        sp.az.stage_legacy_controls(sd)
        source = root / "editor-map.msav"
    shutil.copyfile(args.map, source)
    if args.trace_undo:
        (root / "editor-undo-diagnostics.txt").touch()
    movie = output / "editor.ctm"
    if args.native_display:
        (root / "native-view.txt").touch()
        write_movie(movie, model, seconds=114,
                    buttons={0: (1 << 8) | (1 << 9), 80: sp.KEY_B, 92: sp.KEY_SELECT | (1 << 8),
                             101: sp.KEY_START}, button_durations={0: 24},
                    taps={44: (160, 225), 50: (280, 225), 56: (150, 110),
                          62: (150, 136), 68: (150, 162), 74: (150, 188), 108: (150, 190)})
    elif args.native_picker:
        (root / "native-view.txt").touch()
        write_movie(movie, model, seconds=230,
                    buttons={110: sp.KEY_START, 179: sp.KEY_A, 194: sp.KEY_START},
                    taps={50: (160, 118), 80: (160, 112), 117: (160, 190), 139: (160, 118),
                          148: (160, 86), 155: (160, 86), 162: (160, 86), 201: (160, 112),
                          211: (160, 190)})
    elif args.native_ui:
        (root / "native-view.txt").touch()
        import_delay = 50 if args.native_assets else 32
        import_taps = {34: (160, 118), 58: (160, 86), 65: (160, 86), 72: (160, 86)}
        delay = 52 if args.native_tools else 0
        if args.native_overview:
            delay += 65
        buttons = {62: 1 << 8, 71: sp.KEY_A, 87: sp.KEY_X, 101: sp.KEY_Y,
                   113 + delay: sp.KEY_START, 146 + delay: sp.KEY_B, 161 + delay: sp.KEY_A}
        durations = {}
        taps = {119 + delay: (160, 86), 124 + delay: (160, 112),
                132 + delay: (75, 80), 139 + delay: (260, 224), 154 + delay: (160, 190),
                170 + delay: (160, 112), 182 + delay: (160, 190)}
        circle = {}
        if args.native_tools:
            taps.update({114: (160, 226), 124: (160, 86), 134: (160, 112)})
            buttons.update({141: sp.KEY_A, 146: 1 << 4, 151: 1 << 6, 157: sp.KEY_A})
            durations.update({146: 0.8, 151: 0.34})
        if args.native_overview:
            del buttons[157]  # Keep the controller line staged across both overview visits.
            buttons.update({161: sp.KEY_SELECT | (1 << 9), 169: sp.KEY_SELECT, 176: 1 << 8,
                            183: 1 << 4, 190: sp.KEY_A, 197: sp.KEY_SELECT,
                            204: sp.KEY_B, 211: sp.KEY_A})
            taps[217] = (280, 12)
        if args.native_resize:
            buttons[108] = sp.KEY_SELECT | (1 << 9)
            buttons[146 + delay + 78] = buttons.pop(146 + delay)
            buttons[161 + delay + 78] = buttons.pop(161 + delay)
            for moment in (154, 170, 182):
                taps[moment + delay + 78] = taps.pop(moment + delay)
            taps.update({145: (160, 138), 153: (160, 60), 159: (138, 224), 165: (138, 224),
                         171: (176, 80), 177: (304, 80), 183: (260, 224),
                         189: (160, 112), 195: (138, 224), 201: (304, 154),
                         207: (48, 80), 213: (260, 224), 219: (160, 164)})
            buttons[227] = sp.KEY_B
            delay += 78
        if args.native_assets:
            stage_map_assets(args, root)
            del buttons[146], buttons[161]
            for moment in (154, 170, 182):
                del taps[moment]
            buttons.update({167: 1 << 6, 174: sp.KEY_A, 182: sp.KEY_B,
                            222: sp.KEY_B, 229: sp.KEY_B, 264: sp.KEY_B, 271: sp.KEY_B,
                            305: sp.KEY_B, 312: sp.KEY_B, 346: sp.KEY_B, 353: sp.KEY_B,
                            395: sp.KEY_B, 402: sp.KEY_B, 409: sp.KEY_B, 416: sp.KEY_A,
                            423: sp.KEY_B, 427: sp.KEY_B, 441: sp.KEY_A})
            taps.update({146: (280, 224), 150: (160, 58), 153: (160, 138), 160: (160, 58),
                         189: (160, 190), 196: (160, 112), 203: (160, 138), 210: (160, 58),
                         236: (160, 112), 243: (160, 86), 250: (160, 58), 257: (260, 224),
                         278: (160, 138), 285: (160, 112), 292: (160, 164),
                         319: (160, 164), 326: (160, 112), 333: (160, 164),
                         360: (160, 86), 367: (160, 112), 374: (160, 164),
                         381: (160, 86), 388: (160, 112),
                         434: (160, 190), 448: (160, 112), 478: (160, 190)})
            delay += 295
        if args.native_playtest:
            del buttons[146], buttons[161], taps[154], taps[170], taps[182]
            buttons.update({159: sp.KEY_A, 208: sp.KEY_START, 236: sp.KEY_START, 252: sp.KEY_B})
            taps.update({146: (160, 165), 216: (160, 112), 225: (240, 125),
                         244: (160, 194), 260: (160, 112), 272: (160, 194)})
            circle = {second: (115, 0) for second in range(186, 191)}
            delay += 92
        if args.native_waves:
            # A stock clipboard group with settings distinct from Glacier's stock default groups.
            (root / "waves-clipboard.json").write_text(
                '[{"type":"dagger","spacing":2,"amount":4}]', encoding="utf-8")
            del buttons[146], buttons[161], taps[154], taps[170], taps[182]
            buttons.update({160: 1 << 4, 215: sp.KEY_B, 229: 1 << 4, 243: sp.KEY_X,
                            250: sp.KEY_B, 257: 1 << 4, 278: sp.KEY_B, 292: sp.KEY_B, 307: sp.KEY_A})
            taps.update({146: (160, 188), 153: (160, 112), 167: (160, 112), 174: (240, 125),
                         181: (160, 138), 188: (160, 86), 195: (138, 224), 202: (80, 80),
                         208: (260, 224), 222: (160, 112), 236: (160, 86), 264: (160, 138),
                         271: (240, 125), 285: (160, 58), 300: (160, 190), 316: (160, 112),
                         328: (160, 190)})
            delay += 146
        write_movie(movie, model, seconds=196 + delay + import_delay,
                    buttons={when + import_delay: button for when, button in buttons.items()},
                    button_durations={when + import_delay: length for when, length in durations.items()},
                    taps={**import_taps, **{when + import_delay: point for when, point in taps.items()}},
                    circle={when + import_delay: axes for when, axes in circle.items()})
    else:
        write_input_replay(movie, model, [
            (0, 24, (1 << 8) | (1 << 9)),
            (44, 46, 1 << 8),
            (53, 55, 1),
            (69, 71, 1 << 10),
            (83, 85, 1 << 11),
            (95, 97, sp.KEY_SELECT),
            (105, 107, sp.KEY_START),
        ], 109, b"Min3DStry Map Editor")
    originals = {path: path.read_bytes() if path.is_file() else None for path in (config, log)}
    try:
        config.parent.mkdir(parents=True, exist_ok=True)
        storage = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"}}
        config.write_text(sp.az.patch_qt_config_text((originals[config] or b"").decode("utf-8"), storage),
                          encoding="utf-8")
        emulator, rpc = sp._launch_azahar(model, args.rom, azahar, config, log, movie)
        line_end = None
        try:
            if args.native_ui or args.native_picker:
                sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_TITLE_ACTION row=2 input=touch", 90)
            if args.native_picker:
                replacement = verify_picker(emulator, rpc, log, output)
                if source.read_bytes() != args.map.read_bytes():
                    raise AssertionError("Export wrote over the nested SD source map")
                compare_stock(args, root / "maps/Edited-1.msav", 75, 125, "ice", replacement)
                print(f"[PASS] {model}: bundled map, nested SD map, title return and stock export", flush=True)
                return
            sp._wait_for_log(log, emulator,
                             rf"UPSTREAM_EDITOR_OPEN source={re.escape(source.name)} width=150 height=250", 150)
            sp._wait_for_log(log, emulator, r"UPSTREAM_INTERFACE_GRAPHICS ready", 150)
            (output / "before.png").write_bytes(rpc.screenshot())
            if args.native_map_sprite:
                capture_map_sprite(rpc, output / "map-sprite-editor.png")
            if args.native_display:
                verify_editor_display(emulator, rpc, log, output)
                if source.read_bytes() != args.map.read_bytes():
                    raise AssertionError("Editor display options changed the source map")
                print(f"[PASS] {model}: independent editor layers and bottom grid at 1x and 2x", flush=True)
                return
            undo = sp._wait_for_log(log, emulator,
                                   r"UPSTREAM_EDITOR_STROKE action=undo x=75 y=125 floor=([\w-]+)", 190)
            redo = sp._wait_for_log(log, emulator,
                                   r"UPSTREAM_EDITOR_STROKE action=redo x=75 y=125 floor=([\w-]+)", 110)
            (output / "edited.png").write_bytes(rpc.screenshot())
            if args.native_overview:
                sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_CAMERA zoom=0\.5\b", 85)
                sp._wait_for_log(log, emulator, r"UPSTREAM_LINKED_MAP open=true factor=1\.0\b", 25)
                sp._wait_for_log(log, emulator, r"UPSTREAM_LINKED_MAP_ZOOM factor=1\.5\b", 25)
                overview_image = output / "editor-overview.png"
                capture(rpc, overview_image, (45, 460), 12, top_color_count=8)
                unused_footer = (200, 460)
                colors = sp.az.inspect_png(overview_image.read_bytes(), (unused_footer,))
                if colors["samples"][unused_footer] != (21, 25, 29):
                    raise AssertionError("Expected the editor overview's empty middle footer")
                reopen = (r"(?s)UPSTREAM_NATIVE_EDITOR_OVERVIEW view=\d+,\d+ canvasZoom=0\.5\b.*?"
                          r"UPSTREAM_LINKED_MAP open=true factor=1\.5\b.*?UPSTREAM_LINKED_MAP open=false factor=1\.5\b")
                visit = sp._wait_for_log(log, emulator, reopen, 50)
                if "UPSTREAM_EDITOR_STROKE action=line" in visit[:re.search(reopen, visit).end()]:
                    raise AssertionError("The editor overview committed the staged line")
            if args.native_tools:
                edited_line = r"UPSTREAM_EDITOR_STROKE action=line x=(\d+) y=(\d+) "
                line_log = sp._wait_for_log(log, emulator, edited_line, 140)
                match = re.search(edited_line, line_log)
                line_end = tuple(int(value) for value in match.groups())
                if not 0 < line_end[1] - 125 < line_end[0] - 75:
                    raise AssertionError(f"Expected a right-dominant diagonal gesture, cursor finished at {line_end}")
                capture(rpc, output / "orthogonal-line.png", (50, 460))
            if args.native_overview:
                sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_CAMERA zoom=1\.0\b", 25)
            if args.native_ui:
                capture_editor_keyboard(rpc, output / "metadata-keyboard.png", 85)
                if args.native_assets:
                    sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_SPRITE_PREVIEW width=128 height=64", 120)
                    preview = output / "map-asset-sprite.png"
                    capture(rpc, preview, (49, 271), 6)
                    samples = sp.az.inspect_png(preview.read_bytes(), ((150, 400), (250, 400)))["samples"]
                    if samples[(150, 400)][0] <= samples[(150, 400)][2] or samples[(250, 400)][0] >= samples[(250, 400)][2]:
                        raise AssertionError("Sprite preview did not draw the brown and blue halves")
                    sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_AUDIO_PREVIEW format=ogg .*frames=[1-9]\d*", 100)
                    sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_AUDIO_PREVIEW format=mp3 .*frames=[1-9]\d*", 65)
                    patch_log = sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_PATCHES applied=1 warnings=\d+", 100)
                    sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_CONTENT loaded=1 total=1\b", 15)
                    only_protected = re.search(r"UPSTREAM_NATIVE_EDITOR_PATCHES applied=1 warnings=1\b", patch_log)
                    protected = re.search(r"\[ContentPatcher\] Field '[^'\n]*\bhasLiquids\b[^'\n]*' cannot be edited", patch_log)
                    if not only_protected or not protected:
                        raise AssertionError("ARM11 must apply speed and reject only the protected Duct field")
                if args.native_resize:
                    sp._wait_for_log(log, emulator,
                                     r"UPSTREAM_NATIVE_EDITOR_RESIZED width=160 height=250 "
                                     r"shift=-2,0 cursor=78,125 zoom=0\.5\b", 120)
                    (output / "resized.png").write_bytes(rpc.screenshot())
                if args.native_playtest:
                    sp._wait_for_log(log, emulator, r"UPSTREAM_EDITOR_PLAYTEST_READY", 45)
                    capture(rpc, output / "playtest-mode.png", (49, 271), 6)
                    sp._wait_for_log(log, emulator, r"UPSTREAM_EDITOR_PLAYTEST_START mode=sandbox\b", 80)
                    sp._wait_for_log(log, emulator, r"UPSTREAM_SP_READY unit=\d+", 40)
                    if args.native_map_sprite:
                        sp._wait_for_log(log, emulator, r"UPSTREAM_LINKED_WORLD_PRESENT factor=1\.0\b", 25)
                        capture_map_sprite(rpc, output / "map-sprite-playtest.png")
                    sp._wait_for_log(log, emulator, r"UPSTREAM_SP_STOPPED unit=\d+ input=circle", 50)
                    sp._wait_for_log(log, emulator, r"UPSTREAM_EDITOR_PLAYTEST_RESTORED width=150 height=250", 65)
                    if args.native_map_sprite:
                        capture_map_sprite(rpc, output / "map-sprite-restored.png")
                if args.native_waves:
                    sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_WAVES_OPEN groups=27", 28)
                    sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_WAVE_GRAPH groups=1", 125)
                    graph = output / "wave-graph.png"
                    capture(rpc, graph, (49, 271), 6)
                    plot = [(x, y) for y in range(300, 390, 2) for x in range(54, 346, 2)]
                    colors = sp.az.inspect_png(graph.read_bytes(), plot)["samples"]
                    peaks = {x for (x, y), color in colors.items() if color == (250, 213, 107) and y < 335}
                    if len(peaks) < 8:
                        raise AssertionError("Imported wave groups did not draw visible peaks")
                    sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_WAVES_APPLIED groups=1", 70)
                sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_DISCARD open=true", 35)
                sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_DISCARD canceled=true", 30)
            sp._wait_for_log(log, emulator, r"UPSTREAM_EDITOR_EXPORTED file=Edited-1\.msav", 90)
            if args.native_ui:
                sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_EXIT discard=false", 35)
        except (AssertionError, RuntimeError, TimeoutError):
            if emulator.poll() is None:
                try:
                    (output / "editor-failure.png").write_bytes(rpc.screenshot(res_scale=1))
                except (OSError, RuntimeError, TimeoutError):
                    pass
            raise
        finally:
            rpc.close()
            sp._stop_proc(emulator, azahar)
            (output / "editor.log").write_bytes(log.read_bytes())
        original = re.search(r"floor=([\w-]+)", undo.split("action=undo x=75 y=125")[-1]).group(1)
        replacement = re.search(r"floor=([\w-]+)", redo.split("action=redo x=75 y=125")[-1]).group(1)
        if original == replacement:
            raise AssertionError(f"Undo and Redo both left the Glacier centre floor as {replacement}")
        if source.read_bytes() != args.map.read_bytes():
            raise AssertionError("Export wrote over the input map")
        if args.native_playtest and list(root.glob("editor-playtest-*.msav")):
            raise AssertionError("Playtest left its private map on the SD card")
        compare_stock(args, root / "maps/Edited-1.msav", 75, 125, original, replacement, line_end)
        if args.native_resize:
            print(f"[PASS] {model}: stock export resized to 160 by 250 with the edit shifted to (78, 125)",
                  flush=True)
        if line_end is not None:
            print(f"[PASS] {model}: stock export contains the orthogonal line from (75, 125) to "
                  f"({line_end[0]}, 125) and preserves the off-axis endpoint {line_end}", flush=True)
        print(f"[PASS] {model}: stock Glacier floor {original} -> {replacement}, undo/redo and Java export",
              flush=True)
    finally:
        for path, data in originals.items():
            if data is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(data)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--map", type=Path, required=True, help="original Glacier .msav")
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--java", default="java")
    parser.add_argument("--azahar")
    parser.add_argument("--portable-profile", type=Path, help="Azahar portable user directory")
    parser.add_argument("--model", action="append", choices=("new3ds",))
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--native-picker", action="store_true", help="Open bundled and SD maps through the title")
    parser.add_argument("--native-ui", action="store_true", help="Use the native dual-screen editor session")
    parser.add_argument("--native-tools", action="store_true", help="Also select and draw an orthogonal line")
    parser.add_argument("--native-overview", action="store_true", help="Also verify independent editor map and canvas zoom")
    parser.add_argument("--native-display", action="store_true", help="Verify the editor grid and layers in a focused replay")
    parser.add_argument("--native-resize", action="store_true", help="Resize and shift the map before export")
    parser.add_argument("--native-assets", action="store_true", help="Import assets, preview both audio formats and export the map")
    parser.add_argument("--asset-ogg", type=Path, help="Ogg Vorbis fixture for the asset preview replay")
    parser.add_argument("--asset-mp3", type=Path, help="MP3 fixture for the asset preview replay")
    parser.add_argument("--native-playtest", action="store_true", help="Play the edited draft and return before export")
    parser.add_argument("--native-map-sprite", action="store_true",
                        help="Check an embedded Router sprite in the editor and playtest")
    parser.add_argument("--native-waves", action="store_true", help="Import, edit, plot and export stock map waves")
    parser.add_argument("--trace-undo", action="store_true", help="Record native history operations at the centre tile")
    args = parser.parse_args()
    if args.native_map_sprite:
        args.native_playtest = True
    if args.native_assets:
        if args.native_waves:
            parser.error("--native-assets and --native-waves use separate editor replays")
        if args.asset_ogg is None or args.asset_mp3 is None:
            parser.error("--native-assets requires --asset-ogg and --asset-mp3")
        if args.native_tools or args.native_overview or args.native_resize or args.native_playtest or args.native_display:
            parser.error("--native-assets uses a separate editor replay")
        args.native_ui = True
    if args.native_display and (args.native_tools or args.native_overview or args.native_resize):
        parser.error("--native-display uses a separate editor replay")
    if args.native_resize and (args.native_tools or args.native_overview):
        parser.error("--native-resize uses a different replay from --native-tools and --native-overview")
    if args.native_playtest and (args.native_tools or args.native_overview or args.native_resize):
        parser.error("--native-playtest uses a separate editor replay")
    if args.native_waves and (args.native_tools or args.native_overview or args.native_resize or args.native_playtest):
        parser.error("--native-waves uses a separate editor replay")
    if args.native_overview:
        args.native_tools = True
    if args.native_tools or args.native_resize or args.native_playtest or args.native_waves:
        args.native_ui = True
    if args.native_ui and args.native_picker:
        parser.error("Choose either the editor canvas replay or --native-picker")
    azahar = sp.az.resolve_azahar_bin(args.azahar)
    if args.portable_profile:
        config = args.portable_profile / "config/qt-config.ini"
        log = args.portable_profile / "log/azahar_log.txt"
    else:
        config, log = sp.az.resolve_azahar_paths(azahar)
    for model in args.model or ("new3ds",):
        replay(args, model, azahar, config, log)


if __name__ == "__main__":
    main()

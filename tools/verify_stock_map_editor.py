#!/usr/bin/env python3
"""Replay the stock ARM11 map editor and inspect its export in unmodified Java."""

import argparse
import json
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


def capture_editor_palette(rpc, destination):
    # The first catalog icon is centered at x=64 on the stacked lower screen.
    # Rows 3 through 6 are unselected and share the same background. Their artwork must differ.
    rows = [tuple((x, y + 26 * row) for x in range(55, 74) for y in range(297, 316)) for row in range(2, 6)]
    samples = tuple(point for row in rows for point in row)
    deadline = time.monotonic() + 6
    while time.monotonic() < deadline:
        screenshot = rpc.screenshot(res_scale=1)
        colors = sp.az.inspect_png(screenshot, samples)
        pixels = colors["samples"]
        patterns = {tuple(pixels[point] for point in row) for row in rows}
        if (colors["width"], colors["height"]) == (400, 480) and len(patterns) == len(rows):
            destination.write_bytes(screenshot)
            return
        time.sleep(0.1)
    raise AssertionError("The stock block icons were not visible in the editor palette")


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
        if args.native_rule_clipboard:
            shutil.copyfile(exported.parents[1] / "rules-clipboard.json", directory / "rules-clipboard.json")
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
        check_rules = """
            const rules = edited.rules();
            if (rules.fog === initialFog || String(rules.waveTeam.name) !== 'malis')
                throw 'Unexpected authored fog or enemy team';
            if (String(Vars.maps.writeWaves(rules.spawns)) !== originalGroups)
                throw 'Editing fog and teams changed stock wave groups';
        """ if args.native_rules else ""
        initial_rules = """
            const initialFog = original.rules().fog;
            const originalGroups = String(Vars.maps.writeWaves(original.rules().spawns));
        """ if args.native_rules else ""
        if args.native_rule_clipboard:
            initial_rules += """
                const JsonIO = Packages.mindustry.io.JsonIO;
                const originalObjectives = String(JsonIO.write(original.rules().objectives));
            """
            check_rules = """
                const rules = edited.rules();
                const copied = JsonIO.read(Packages.mindustry.game.Rules,
                    Fi.get('rules-clipboard.json').readString('UTF-8'));
                if (!rules.attackMode || rules.unitCap !== 321 || !copied.attackMode || copied.unitCap !== 321)
                    throw 'Stock editor did not read the imported and exported rules';
                if (String(Vars.maps.writeWaves(rules.spawns)) !== originalGroups || copied.spawns.size !== 0
                    || String(JsonIO.write(rules.objectives)) !== originalObjectives)
                    throw 'Rules clipboard changed the destination waves or objectives';
            """
        check_objectives = """
            const objectives = edited.rules().objectives;
            const timer = objectives.get(0), item = objectives.get(1);
            if (objectives.all.size !== 2 || !timer.hidden || timer.duration !== 1800
                || timer.markers.length !== 1 || timer.markers[0].minimap !== 1
                || String(timer.markers[0].getClass().getSimpleName()) !== 'PointMarker'
                || String(item.getClass().getSimpleName()) !== 'CoreItemObjective'
                || item.amount !== 2 || !item.parents.contains(timer, true))
                throw 'Stock readback missed the objective fields, point marker, or dependency';
        """ if args.native_objectives else ""
        check_generation = """
            const filters = Vars.maps.readFilters(edited.tags.get("genfilters", ""));
            if (filters.size !== 1 || String(filters.first().getClass().getSimpleName()) !== 'MirrorFilter'
                || !filters.first().rotate || filters.first().seed !== 0)
                throw 'Stock readback missed the authored generation filter';
        """ if args.native_generation else """
            if (String(edited.tags.get("genfilters", "")) !== String(original.tags.get("genfilters", "")))
                throw 'Unexpected exported generation metadata';
        """
        check_locales = """
            const localized = Vars.state.mapLocales;
            if (String(localized.get('en').get('welcome')) !== 'Ready3'
                || String(localized.get('de').get('welcome')) !== 'Bereit'
                || String(localized.get('fr').get('welcome')) !== 'Ready3')
                throw 'Stock save loading missed the three map translations';
        """ if args.native_locales else ""
        if args.native_locales:
            clipboard = (exported.parents[1] / "map-locales.txt").read_text(encoding="utf-8")
            for code, value in (("en", "Ready3"), ("de", "Bereit"), ("fr", "Ready3")):
                if f"{code}:\nwelcome = {value}\n" not in clipboard:
                    raise AssertionError(f"Stock clipboard export missed {code}")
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
            sprite_before = """
                if (String(Vars.world.tile(76, 125).block().name) !== 'dp-fixture')
                    throw 'Missing original authored Router';
                const originalImage = Vars.state.data.getImages().first().getCacheFile().readBytes();
            """
            sprite_after = """
                const tile = Vars.world.tile(76, 125);
                const image = Vars.state.data.getImages().first();
                if (String(tile.block().name) !== 'dp-fixture' || String(image.path) !== 'fixture.png'
                    || !Packages.java.util.Arrays.equals(image.getCacheFile().readBytes(), originalImage))
                    throw 'Embedded Router or PNG bytes changed';
            """
            if args.remove_map_sprite:
                sprite_after = """
                    if (String(Vars.world.tile(76, 125).block().name) !== 'air'
                        || !Vars.state.data.getAllAssets().isEmpty()
                        || Vars.content.block('dp-fixture') != null)
                        throw 'Removing map assets left the authored Router or its definition';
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
        check_paint = f"""
            for (let dy = -1; dy <= 1; dy++) {{
                for (let dx = -1; dx <= 1; dx++) {{
                    if (floorAt({x} + dx, {y} + dy) !== '{replacement}')
                        throw 'Missing brush tile ' + dx + ',' + dy;
                }}
            }}
        """ if args.native_paint else ""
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
            {initial_rules}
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
            {check_generation}
            if (floorAt({edited_x}, {y}) !== '{replacement}')
                throw 'Unexpected exported floor: ' + floorAt({edited_x}, {y});
            {new_floor}
            {check_waves}
            {check_rules}
            {check_objectives}
            {check_locales}
            {check_assets}
            {line_after}
            {check_paint}
            {sprite_after}
            return 'STOCK_EDITOR_EXPORT_REOPENED';
        """
        stock_console(args.java, args.server, directory, " ".join(script.splitlines()), "STOCK_EDITOR_EXPORT_REOPENED")


PROCESSOR_PROGRAM = "set value 7\nend"


def verify_world_processors(args, proc, rpc, log, output, root):
    sp._wait_for_log(log, proc, r"UPSTREAM_EDITOR_OPEN source=new width=200 height=200", 150)
    sp._wait_for_log(log, proc, r"UPSTREAM_EDITOR_WORLD_PROCESSOR_ICONS open=true", 160)
    sp._wait_for_log(log, proc, r"UPSTREAM_CAMPAIGN_MARKER_ASSET kind=-1 id=\d+", 12)
    (output / "processor-icons.png").write_bytes(rpc.screenshot(res_scale=1))
    icon_pattern = r"UPSTREAM_EDITOR_WORLD_PROCESSOR_ICON code=([1-9]\d*)"
    icon_log = sp._wait_for_log(log, proc, icon_pattern, 20)
    icon = int(re.search(icon_pattern, icon_log).group(1))
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_LOGIC_APPLY x=0 y=0", 35)
    sp._wait_for_log(log, proc, r"UPSTREAM_EDITOR_EXPORTED file=Edited-1\.msav", 85)
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_EDITOR_EXIT discard=false", 30)

    compare_world_processors(args.java, args.server, root / "maps/Edited-1.msav", icon)
    print(f"[PASS] New 3DS World Processors name, icon {icon}, program and canceled delete reopened in stock Java",
          flush=True)


def compare_world_processors(java, server, exported, icon, map_size=200, program=PROCESSOR_PROGRAM):
    with tempfile.TemporaryDirectory(prefix="m3ds-editor-processors-readback-") as temp:
        directory = Path(temp)
        shutil.copyfile(exported, directory / "edited.msav")
        script = f"""
            const file = Packages.arc.files.Fi.get('edited.msav');
            const map = Packages.mindustry.io.MapIO.createMap(file, true);
            Packages.mindustry.io.SaveIO.load(map.file);
            const tile = Vars.world.tile(0, 0);
            if (map.width !== {map_size} || map.height !== {map_size} || String(tile.block().name) !== 'world-processor')
                throw 'PC did not reopen the new map with the stock processor';
            const build = tile.build;
            const savedIcon = String(build.iconTag);
            const iconCode = savedIcon.length === 1 ? savedIcon.charCodeAt(0) : Number(savedIcon);
            if (String(build.tag) !== '3' || iconCode !== {icon}
                || String(build.code) !== {json.dumps(program)})
                throw 'Name, icon or program differs after PC readback: ' + build.tag + ' ' + build.iconTag;
            return 'STOCK_EDITOR_PROCESSORS_REOPENED';
        """
        stock_console(java, server, directory, " ".join(script.splitlines()), "STOCK_EDITOR_PROCESSORS_REOPENED")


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


def hidden_grid_matches(png, half_tile_pixels):
    clear = (21, 25, 29)
    top = (200, 120)
    column_centres = (200, 301)
    row_centres = (100, 360)
    # Avoid the map-centre guides and tile cursor. A true grid repeats in both directions.
    vertical = [tuple((200 + cell * half_tile_pixels + offset, 301) for offset in (-1, 0, 1))
                for cell in (-5, -3, 3, 5)]
    horizontal = [tuple((100, 360 + cell * half_tile_pixels + offset) for offset in (-1, 0, 1))
                  for cell in (-5, -3, 3, 5)]
    lines = vertical + horizontal
    points = (top, column_centres, row_centres, *(point for line in lines for point in line))
    info = sp.az.inspect_png(png, points)
    pixels = info["samples"]
    return (info["width"], info["height"]) == (400, 480) and info["top_distinct_colors"] == 1 and (
        pixels[top] == (24, 27, 32) and pixels[column_centres] == clear and pixels[row_centres] == clear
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


def replay(args, model, azahar, config, log):
    output = args.output / model
    sd = (output / "virtual-sd").resolve()
    root = sd / "3ds/min3dstry"
    root.mkdir(parents=True)
    if not (args.native_ui or args.native_picker or args.native_world_processors or args.native_display or args.native_paint):
        sp.az.stage_legacy_controls(sd)
    source = root / "maps/imports/Glacier-SD.msav" if args.native_ui or args.native_picker or args.native_display or args.native_paint else root / "editor-map.msav"
    source.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(args.map, source)
    if args.trace_undo:
        (root / "editor-undo-diagnostics.txt").touch()
    movie = output / "editor.ctm"
    if args.native_paint:
        write_movie(movie, model, seconds=218,
                    buttons={108: 1 << 7, 117: sp.KEY_A, 145: sp.KEY_B, 152: sp.KEY_B,
                             172: sp.KEY_X, 181: sp.KEY_Y, 192: sp.KEY_START},
                    taps={34: (160, 118), 58: (160, 86), 65: (160, 86), 72: (160, 86),
                          94: (160, 225), 98: (280, 225), 102: (280, 225), 105: (160, 60),
                          127: (160, 86), 137: (160, 112), 162: (160, 120), 202: (160, 112)})
    elif args.native_display:
        write_movie(movie, model, seconds=164,
                    buttons={130: sp.KEY_B, 142: sp.KEY_SELECT | (1 << 8), 151: sp.KEY_START},
                    taps={34: (160, 118), 58: (160, 86), 65: (160, 86), 72: (160, 86),
                          94: (160, 225), 100: (280, 225), 106: (150, 110), 112: (150, 136),
                          118: (150, 162), 124: (150, 188), 158: (150, 190)})
    elif args.native_world_processors:
        (root / "native-view.txt").touch()
        (root / "logic-clipboard.mlog").write_bytes(PROCESSOR_PROGRAM.encode("utf-8"))
        write_movie(movie, model, seconds=272,
                    buttons={102: sp.KEY_START, 216: sp.KEY_B, 224: sp.KEY_B, 232: sp.KEY_B, 240: sp.KEY_B},
                    taps={34: (160, 118), 55: (160, 61), 110: (160, 86), 116: (280, 225), 120: (160, 138),
                          126: (160, 86), 134: (160, 112), 142: (160, 60), 150: (75, 80),
                          158: (260, 224), 166: (160, 86), 174: (160, 86), 182: (160, 138),
                          190: (160, 138), 198: (160, 60), 208: (160, 112), 248: (160, 112),
                          256: (160, 190)})
    elif args.native_picker:
        (root / "native-view.txt").touch()
        write_movie(movie, model, seconds=230,
                    buttons={110: sp.KEY_START, 179: sp.KEY_A, 194: sp.KEY_START},
                    taps={50: (160, 118), 80: (160, 112), 117: (160, 190), 139: (160, 118),
                          148: (160, 86), 155: (160, 86), 162: (160, 86), 201: (160, 112),
                          211: (160, 190)})
    elif args.native_ui:

        (root / "native-view.txt").touch()
        import_delay = 50
        import_taps = {34: (160, 118), 58: (160, 86), 65: (160, 86), 72: (160, 86)}
        delay = 52 if args.native_tools else 0
        if args.native_overview:
            delay += 65
        buttons = {44: 1 << 8, 53: sp.KEY_A, 69: sp.KEY_X, 83: sp.KEY_Y,
                   95 + delay: sp.KEY_START, 128 + delay: sp.KEY_B, 143 + delay: sp.KEY_A}
        durations = {}
        circle = {}
        taps = {101 + delay: (160, 86), 106 + delay: (160, 112), 114 + delay: (75, 80),
                121 + delay: (260, 224), 136 + delay: (160, 190), 152 + delay: (160, 112),
                164 + delay: (160, 190)}
        if args.native_tools:
            taps.update({96: (160, 226), 106: (160, 86), 116: (160, 112)})
            buttons.update({123: sp.KEY_A, 128: 1 << 4, 133: 1 << 6, 139: sp.KEY_A})
            durations.update({128: 0.8, 133: 0.34})
        if args.native_overview:
            del buttons[139]  # Leave the controller line staged across both overview visits.
            buttons.update({143: sp.KEY_SELECT | (1 << 9), 151: sp.KEY_SELECT, 158: 1 << 8,
                            165: 1 << 4, 172: sp.KEY_A, 179: sp.KEY_SELECT,
                            186: sp.KEY_B, 193: sp.KEY_A})
            taps[199] = (280, 12)
        if args.native_resize:
            buttons[90] = sp.KEY_SELECT | (1 << 9)
            buttons[128 + delay + 78] = buttons.pop(128 + delay)
            buttons[143 + delay + 78] = buttons.pop(143 + delay)
            for moment in (136, 152, 164):
                taps[moment + delay + 78] = taps.pop(moment + delay)
            taps.update({127: (160, 138), 135: (160, 60), 141: (138, 224), 147: (138, 224),
                         153: (176, 80), 159: (304, 80), 165: (260, 224),
                         171: (160, 112), 177: (138, 224), 183: (304, 154),
                         189: (48, 80), 195: (260, 224), 201: (160, 164)})
            buttons[209] = sp.KEY_B
            delay += 78
        if args.native_playtest:
            del buttons[128], buttons[143], taps[136], taps[152], taps[164]
            buttons.update({141: sp.KEY_A, 190: sp.KEY_START, 218: sp.KEY_START, 234: sp.KEY_B})
            taps.update({128: (160, 165), 198: (160, 112), 207: (240, 125),
                         226: (160, 190), 242: (160, 112), 254: (160, 190)})
            circle = {second: (115, 0) for second in range(168, 173)}
            delay += 92
            if args.remove_map_sprite:
                del buttons[234], taps[226], taps[242], taps[254]
                # Go through both metadata pages, then clear and apply the ZIP assets.
                taps.update({226: (160, 86), 234: (280, 228), 242: (280, 228), 250: (160, 60),
                             258: (160, 138), 266: (160, 112), 274: (240, 130),
                             322: (160, 190), 338: (160, 112), 350: (160, 190)})
                buttons.update({282: sp.KEY_A, 290: sp.KEY_B, 298: sp.KEY_B, 306: sp.KEY_B, 330: sp.KEY_B})
                delay += 96
        if args.native_waves:
            # A stock clipboard group with settings distinct from Glacier's stock default groups.
            (root / "waves-clipboard.json").write_text(
                '[{"type":"dagger","spacing":2,"amount":4}]', encoding="utf-8")
            del buttons[128], buttons[143], taps[136], taps[152], taps[164]
            buttons.update({142: 1 << 4, 197: sp.KEY_B, 211: 1 << 4, 225: sp.KEY_X,
                            232: sp.KEY_B, 239: 1 << 4, 260: sp.KEY_B, 274: sp.KEY_B, 289: sp.KEY_A})
            taps.update({128: (160, 188), 135: (160, 112), 149: (160, 112), 156: (240, 125),
                         163: (160, 138), 170: (160, 86), 177: (138, 224), 184: (80, 80),
                         190: (260, 224), 204: (160, 112), 218: (160, 86), 246: (160, 138),
                         253: (240, 125), 267: (160, 58), 282: (160, 190), 298: (160, 112),
                         310: (160, 190)})
            delay += 146
        if args.native_locales:
            (root / "map-locales.txt").write_text("en:\nwelcome = Ready\nde:\nwelcome = Bereit\nfr:\n",
                                                 encoding="utf-8")
            del buttons[128], buttons[143]
            for moment in (136, 152, 164):
                del taps[moment]
            buttons.update({128: sp.KEY_RIGHT, 205: sp.KEY_B, 212: sp.KEY_B, 219: sp.KEY_RIGHT,
                            226: sp.KEY_A, 247: sp.KEY_B, 254: sp.KEY_A, 261: sp.KEY_B,
                            268: sp.KEY_B, 282: sp.KEY_A})
            taps.update({135: (160, 190), 142: (160, 112), 149: (160, 58),
                         156: (240, 130), 163: (160, 164), 170: (160, 190),
                         177: (160, 58), 184: (75, 80), 191: (260, 224),
                         198: (160, 138), 233: (160, 86), 240: (240, 130),
                         275: (160, 190), 290: (160, 112), 302: (160, 190)})
            delay += 138
        if args.native_rules:
            del buttons[128], buttons[143], taps[136], taps[152], taps[164]
            buttons.update({128: 1 << 4, 135: sp.KEY_A, 156: sp.KEY_B, 163: 1 << 4,
                            170: sp.KEY_A, 191: sp.KEY_B, 198: 1 << 5, 212: sp.KEY_B,
                            219: sp.KEY_B, 233: sp.KEY_A})
            taps.update({142: (160, 190), 149: (160, 58), 177: (160, 86), 184: (160, 138),
                         205: (160, 58), 226: (160, 190), 242: (160, 112), 254: (160, 190)})
            delay += 90
            if args.native_rule_clipboard:
                (root / "rules-clipboard.json").write_text('{"attackMode":true,"unitCap":321}', encoding="utf-8")
                for moment in (156, 163, 170, 191, 198, 212, 219, 233):
                    del buttons[moment]
                for moment in (142, 149, 177, 184, 205, 226, 242, 254):
                    del taps[moment]
                buttons.update({142: sp.KEY_RIGHT, 194: sp.KEY_B, 201: sp.KEY_B, 208: 1 << 5,
                                215: sp.KEY_A, 222: sp.KEY_B, 229: sp.KEY_B, 243: sp.KEY_A})
                taps.update({149: (160, 112), 156: (160, 58), 164: (240, 130),
                             172: (160, 86), 180: (240, 130), 187: (160, 112),
                             236: (160, 190), 252: (160, 112), 264: (160, 190)})
                delay += 12
        if args.native_objectives:
            del buttons[128], buttons[143], taps[136], taps[152], taps[164]
            buttons.update({128: 1 << 4, 149: 1 << 4, 167: 1 << 4, 197: sp.KEY_B, 203: sp.KEY_B,
                            209: sp.KEY_B, 227: 1 << 4, 239: sp.KEY_A, 245: sp.KEY_B, 251: sp.KEY_B,
                            263: sp.KEY_B, 269: sp.KEY_B, 281: sp.KEY_A})
            taps.update({135: (160, 86), 142: (160, 86), 155: (160, 86), 161: (160, 112),
                         173: (160, 112), 179: (160, 58), 185: (160, 86), 191: (160, 86),
                         215: (160, 86), 221: (160, 138), 233: (160, 86), 257: (160, 58),
                         275: (160, 190), 288: (160, 112), 300: (160, 190)})
            delay += 136
        if args.native_generation:
            del buttons[128], buttons[143], taps[136], taps[152], taps[164]
            buttons.update({128: 1 << 4, 170: 1 << 4, 191: sp.KEY_B, 212: sp.KEY_B, 219: sp.KEY_B,
                            233: sp.KEY_B, 240: sp.KEY_B, 254: sp.KEY_A})
            taps.update({135: (160, 112), 142: (160, 112), 149: (160, 112), 156: (240, 125),
                         163: (160, 86), 177: (160, 138), 184: (160, 86), 198: (160, 112),
                         205: (160, 164), 226: (160, 58), 247: (160, 190), 262: (160, 112),
                         274: (160, 190)})
            delay += 110
        if args.native_bindings:
            del buttons[128], buttons[143], taps[136], taps[152], taps[164]
            buttons.update({128: 1 << 4, 149: sp.KEY_B, 156: sp.KEY_B, 163: sp.KEY_B, 170: sp.KEY_B,
                            177: sp.KEY_Y, 184: sp.KEY_X, 191: sp.KEY_START, 205: sp.KEY_A})
            taps.update({135: (160, 164), 142: (160, 112), 198: (160, 190),
                         214: (160, 112), 226: (160, 190)})
            delay += 72
        if args.native_assets:
            stage_map_assets(args, root)
            del buttons[128], buttons[143], taps[136], taps[152], taps[164]
            buttons.update({163: 1 << 6, 170: sp.KEY_A, 178: sp.KEY_B,
                            218: sp.KEY_B, 225: sp.KEY_B, 260: sp.KEY_B, 267: sp.KEY_B,
                            301: sp.KEY_B, 308: sp.KEY_B, 342: sp.KEY_B, 349: sp.KEY_B,
                            391: sp.KEY_B, 398: sp.KEY_B, 405: sp.KEY_B, 412: sp.KEY_A,
                            419: sp.KEY_B, 426: sp.KEY_B, 433: sp.KEY_B, 447: sp.KEY_A})
            taps.update({128: (280, 226), 135: (280, 226), 142: (160, 58),
                         149: (160, 138), 156: (160, 58),
                         185: (160, 190), 192: (160, 112), 199: (160, 138), 206: (160, 58),
                         232: (160, 112), 239: (160, 86), 246: (160, 58), 253: (260, 224),
                         274: (160, 138), 281: (160, 112), 288: (160, 164),
                         315: (160, 164), 322: (160, 112), 329: (160, 164),
                         356: (160, 86), 363: (160, 112), 370: (160, 164),
                         377: (160, 86), 384: (160, 112),
                         440: (160, 190), 454: (160, 112), 484: (160, 190)})
            delay += 321
        write_movie(movie, model, seconds=174 + delay + import_delay,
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
            if args.native_ui or args.native_picker or args.native_world_processors or args.native_display or args.native_paint:
                sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_TITLE_ACTION row=2 input=touch", 90)
            if args.native_world_processors:
                verify_world_processors(args, emulator, rpc, log, output, root)
                return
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
            if args.native_paint:
                sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_PALETTE open=true", 120)
                capture_editor_palette(rpc, output / "editor-palette.png")
                replacement = "crater-stone"
                sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_BLOCK block=crater-stone\b", 30)
                sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_BRUSH radius=2\.0\b", 35)
                sp._wait_for_log(log, emulator, r"UPSTREAM_EDITOR_STROKE action=undo x=75 y=125 floor=ice\b", 60)
                sp._wait_for_log(log, emulator, rf"UPSTREAM_EDITOR_STROKE action=redo x=75 y=125 floor={re.escape(replacement)}\b", 30)
                sp._wait_for_log(log, emulator, r"UPSTREAM_EDITOR_EXPORTED file=Edited-1\.msav", 40)
                if source.read_bytes() != args.map.read_bytes():
                    raise AssertionError("Brush replay changed the source map")
                compare_stock(args, root / "maps/Edited-1.msav", 75, 125, "ice", replacement)
                print(f"[PASS] {model}: stock brush selection, undo, redo and nine-tile export", flush=True)
                return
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
            original = re.search(r"action=undo x=75 y=125 floor=([\w-]+)", undo).group(1)
            replacement = re.search(r"action=redo x=75 y=125 floor=([\w-]+)", redo).group(1)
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
                capture_editor_keyboard(rpc, output / "metadata-keyboard.png", 55)
                if args.native_locales:
                    sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_LOCALES open=0", 50)
                    capture(rpc, output / "map-locales.png", (49, 271), 6)
                    sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_LOCALES export=map-locales\.txt", 140)
                    sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_LOCALES applied=3", 40)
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
                    if args.remove_map_sprite:
                        sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_PATCHES applied=0 warnings=0", 100)
                        capture_map_sprite(rpc, output / "map-sprite-cleared.png", present=False)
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
                if args.native_rules:
                    sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_RULES_OPEN", 45)
                    capture(rpc, output / "map-rules.png", (49, 271), 6)
                    if args.native_rule_clipboard:
                        sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_RULE_CLIPBOARD action=export", 75)
                        capture(rpc, output / "map-rules-clipboard.png", (49, 271), 6)
                    team = r"\w+" if args.native_rule_clipboard else "malis"
                    sp._wait_for_log(log, emulator, rf"UPSTREAM_NATIVE_EDITOR_RULES_APPLIED fog=\w+ waveTeam={team}", 100)
                if args.native_objectives:
                    sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_OBJECTIVES_OPEN count=0", 45)
                    capture(rpc, output / "map-objectives.png", (49, 271), 6)
                    sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_OBJECTIVES_APPLIED count=2", 155)
                if args.native_generation:
                    sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_GENERATION_PREVIEW filters=1", 135)
                    capture(rpc, output / "generation-preview.png", (49, 271), 6)
                    sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_GENERATION_APPLIED count=1", 55)
                if args.native_bindings:
                    binding = r"UPSTREAM_NATIVE_BINDING context=EDITOR mapping=180\b"
                    sp._wait_for_log(log, emulator, binding, 50)
                    capture(rpc, output / "editor-bindings.png", (49, 271), 6)
                    sp._wait_for_log(log, emulator, r"(?s)" + binding
                        + rf".*?UPSTREAM_EDITOR_STROKE action=undo x=75 y=125 floor={original}\b"
                        + rf".*?UPSTREAM_EDITOR_STROKE action=redo x=75 y=125 floor={replacement}\b", 70)
                sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_DISCARD open=true",
                                 90 if args.remove_map_sprite else 35)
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
    parser.add_argument("--native-world-processors", action="store_true", help="Edit a processor in a new stock map")
    parser.add_argument("--native-picker", action="store_true", help="Open bundled and SD maps through the title")
    parser.add_argument("--native-ui", action="store_true", help="Use the native dual-screen editor session")
    parser.add_argument("--native-tools", action="store_true", help="Also select and draw an orthogonal line")
    parser.add_argument("--native-overview", action="store_true", help="Also verify independent editor map and canvas zoom")
    parser.add_argument("--native-resize", action="store_true", help="Resize and shift the map before export")
    parser.add_argument("--native-playtest", action="store_true", help="Play the edited draft and return before export")
    parser.add_argument("--native-waves", action="store_true", help="Import, edit, plot and export stock map waves")
    parser.add_argument("--native-rules", action="store_true", help="Edit stock fog and the enemy team before export")
    parser.add_argument("--native-rule-clipboard", action="store_true", help="Import and export stock rules JSON")
    parser.add_argument("--native-objectives", action="store_true", help="Edit a stock objective graph before export")
    parser.add_argument("--native-generation", action="store_true", help="Edit and preview a stock generator filter")
    parser.add_argument("--native-display", action="store_true", help="Verify the editor grid and layers in a focused replay")
    parser.add_argument("--native-paint", action="store_true", help="Select a floor and brush, paint, and reopen the exported map")
    parser.add_argument("--native-bindings", action="store_true", help="Swap Undo and Redo on the editor canvas")
    parser.add_argument("--native-locales", action="store_true", help="Edit and exchange stock map translations")
    parser.add_argument("--native-assets", action="store_true", help="Import assets, preview both audio formats and export the map")
    parser.add_argument("--asset-ogg", type=Path, help="Ogg Vorbis fixture for the asset preview replay")
    parser.add_argument("--asset-mp3", type=Path, help="MP3 fixture for the asset preview replay")
    parser.add_argument("--native-map-sprite", action="store_true",
                        help="Check an embedded Router sprite in the editor and playtest")
    parser.add_argument("--remove-map-sprite", action="store_true",
                        help="Remove the authored Router and its sprite after returning from playtest")
    parser.add_argument("--trace-undo", action="store_true", help="Record native history operations at the centre tile")
    args = parser.parse_args()
    if args.remove_map_sprite and not args.native_map_sprite:
        parser.error("--remove-map-sprite requires --native-map-sprite")
    if args.native_map_sprite:
        args.native_playtest = True
    if args.native_display and (args.native_tools or args.native_overview or args.native_resize):
        parser.error("--native-display uses a separate editor replay")
    if args.native_locales and any((args.native_tools, args.native_overview, args.native_resize, args.native_playtest,
                                   args.native_waves, args.native_rules, args.native_objectives,
                                   args.native_generation, args.native_bindings)):
        parser.error("--native-locales uses a separate editor replay")
    if args.native_locales:
        args.native_ui = True
    if args.native_rule_clipboard:
        args.native_rules = True
    if args.native_assets:
        if args.asset_ogg is None or args.asset_mp3 is None:
            parser.error("--native-assets requires --asset-ogg and --asset-mp3")
        if any((args.native_tools, args.native_overview, args.native_resize, args.native_playtest,
                args.native_waves, args.native_rules, args.native_objectives, args.native_generation,
                args.native_bindings, args.native_locales)):
            parser.error("--native-assets uses a separate editor replay")
        args.native_ui = True
    if args.native_resize and (args.native_tools or args.native_overview):
        parser.error("--native-resize uses a different replay from --native-tools and --native-overview")
    if args.native_playtest and (args.native_tools or args.native_overview or args.native_resize):
        parser.error("--native-playtest uses a separate editor replay")
    if args.native_waves and (args.native_tools or args.native_overview or args.native_resize or args.native_playtest):
        parser.error("--native-waves uses a separate editor replay")
    if args.native_rules and (args.native_tools or args.native_overview or args.native_resize or args.native_playtest or args.native_waves):
        parser.error("--native-rules uses a separate editor replay")
    if args.native_objectives and (args.native_tools or args.native_overview or args.native_resize or args.native_playtest
                                   or args.native_waves or args.native_rules):
        parser.error("--native-objectives uses a separate editor replay")
    if args.native_generation and (args.native_tools or args.native_overview or args.native_resize or args.native_playtest
                                   or args.native_waves or args.native_rules or args.native_objectives):
        parser.error("--native-generation uses a separate editor replay")
    if args.native_bindings and (args.native_tools or args.native_overview or args.native_resize or args.native_playtest
                                 or args.native_waves or args.native_rules or args.native_objectives
                                 or args.native_generation):
        parser.error("--native-bindings uses a separate editor replay")
    if args.native_overview:
        args.native_tools = True
    if (args.native_tools or args.native_resize or args.native_playtest or args.native_waves
            or args.native_rules or args.native_objectives or args.native_generation or args.native_bindings):
        args.native_ui = True
    if sum((args.native_ui, args.native_picker, args.native_world_processors, args.native_display, args.native_paint)) > 1:
        parser.error("Choose one editor replay")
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

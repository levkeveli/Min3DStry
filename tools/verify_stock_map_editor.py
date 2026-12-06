#!/usr/bin/env python3
"""Replay the stock ARM11 map editor and inspect its export in unmodified Java."""

import argparse
from pathlib import Path
import re
import shutil
import tempfile
import time

from campaign_settings_fixture import stock_console
from verify_native_linked_camera import capture
from verify_upstream_campaign_launch import write_input_replay
from verify_upstream_factory_plans import write_movie
import verify_upstream_singleplayer as sp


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
        check_music = """
            if (rules.ambientMusic.size !== 1 || String(rules.ambientMusic.first().name) !== 'game2'
                || rules.darkMusic.size !== 1 || String(rules.darkMusic.first().name) !== 'game3')
                throw 'Stock readback missed the two authored music lists';
        """ if args.native_rule_music else ""
        check_environment = """
            const Attribute = Packages.mindustry.world.meta.Attribute;
            if (String(rules.planet.name) !== 'sun' || rules.env !== Vars.defaultEnv
                || rules.attributes.get(Attribute.heat) !== 0 || rules.lighting || !rules.onlyDepositCore)
                throw 'Stock readback missed the Erekir rules or the unrestricted environment reset';
        """ if args.native_rule_search else ""
        check_rules = """
            const rules = edited.rules();
            if (rules.fog === initialFog || String(rules.waveTeam.name) !== 'malis')
                throw 'Unexpected authored fog or enemy team';
            if (String(Vars.maps.writeWaves(rules.spawns)) !== originalGroups)
                throw 'Editing fog and teams changed stock wave groups';
        """ + check_music + check_environment if args.native_rules else ""
        initial_rules = """
            const initialFog = original.rules().fog;
            const originalGroups = String(Vars.maps.writeWaves(original.rules().spawns));
        """ if args.native_rules else ""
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
        line_before = line_after = ""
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
            {initial_rules}
            if (String(Vars.world.tile({x},{y}).floor().name) !== '{original}')
                throw 'Unexpected original floor';
            {line_before}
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
            {line_after}
            return 'STOCK_EDITOR_EXPORT_REOPENED';
        """
        stock_console(args.java, args.server, directory, " ".join(script.splitlines()), "STOCK_EDITOR_EXPORT_REOPENED")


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
    if args.native_picker:
        (root / "native-view.txt").touch()
        write_movie(movie, model, seconds=230,
                    buttons={110: sp.KEY_START, 179: sp.KEY_A, 194: sp.KEY_START},
                    taps={50: (160, 118), 80: (160, 112), 117: (160, 190), 139: (160, 118),
                          148: (160, 86), 155: (160, 86), 162: (160, 86), 201: (160, 112),
                          211: (160, 190)})
    elif args.native_ui:
        (root / "native-view.txt").touch()
        import_delay = 32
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
        if args.native_playtest:
            del buttons[146], buttons[161], taps[154], taps[170], taps[182]
            buttons.update({159: sp.KEY_A, 208: sp.KEY_START, 236: sp.KEY_START, 252: sp.KEY_B})
            taps.update({146: (160, 165), 216: (160, 112), 225: (240, 125),
                         244: (160, 208), 260: (160, 112), 272: (160, 208)})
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
        if args.native_rules:
            del buttons[146], buttons[161], taps[154], taps[170], taps[182]
            buttons.update({146: 1 << 4, 153: sp.KEY_A, 174: sp.KEY_B, 181: 1 << 4,
                            188: sp.KEY_A, 209: sp.KEY_B, 216: 1 << 5, 230: sp.KEY_B,
                            237: sp.KEY_B, 251: sp.KEY_A})
            taps.update({160: (160, 190), 167: (160, 58), 195: (160, 86), 202: (160, 138),
                         223: (160, 58), 244: (160, 190), 260: (160, 112), 272: (160, 190)})
            delay += 90
            if args.native_rule_clipboard:
                (root / "rules-clipboard.json").write_text('{"attackMode":true,"unitCap":321}', encoding="utf-8")
                for moment in (174, 181, 188, 209, 216, 230, 237, 251):
                    del buttons[moment]
                for moment in (160, 167, 195, 202, 223, 244, 260, 272):
                    del taps[moment]
                buttons.update({160: sp.KEY_RIGHT, 212: sp.KEY_B, 219: sp.KEY_B, 226: 1 << 5,
                                233: sp.KEY_A, 240: sp.KEY_B, 247: sp.KEY_B, 261: sp.KEY_A})
                taps.update({167: (160, 112), 174: (160, 58), 182: (240, 130),
                             190: (160, 86), 198: (240, 130), 205: (160, 112),
                             254: (160, 190), 270: (160, 112), 282: (160, 190)})
                delay += 12
            if args.native_rule_search:
                for moment in (174, 181, 188, 209, 216, 230, 237, 251):
                    del buttons[moment]
                for moment in (160, 167, 195, 202, 223, 244, 260, 272):
                    del taps[moment]
                buttons.update({160: sp.KEY_RIGHT, 219: sp.KEY_A, 226: sp.KEY_A, 233: sp.KEY_A,
                                240: sp.KEY_UP, 247: sp.KEY_A, 254: sp.KEY_B, 261: sp.KEY_B,
                                268: 1 << 5, 275: sp.KEY_A, 282: sp.KEY_B, 289: sp.KEY_B, 303: sp.KEY_A})
                taps.update({167: (160, 86), 174: (160, 58), 180: (304, 116), 184: (272, 152),
                             188: (16, 152), 192: (176, 190), 196: (80, 116), 200: (144, 116),
                             205: (260, 224), 212: (160, 86), 296: (160, 190), 310: (160, 112),
                             321: (160, 190)})
                delay += 50
            if args.native_rule_music:
                for moment in (230, 237, 251):
                    del buttons[moment]
                for moment in (223, 244, 260, 272):
                    del taps[moment]
                buttons.update({230: sp.KEY_RIGHT, 237: sp.KEY_RIGHT, 307: sp.KEY_B, 321: sp.KEY_B,
                                328: sp.KEY_B, 342: sp.KEY_A})
                taps.update({223: (160, 190), 244: (160, 112), 248: (144, 152), 252: (16, 152),
                             256: (208, 190), 260: (80, 116), 264: (48, 80), 269: (260, 224),
                             275: (160, 138), 279: (144, 152), 283: (16, 152), 287: (208, 190),
                             291: (80, 116), 295: (80, 80), 300: (260, 224), 314: (160, 58),
                             335: (160, 190), 351: (160, 112), 363: (160, 190)})
                delay += 92
        if args.native_objectives:
            del buttons[146], buttons[161], taps[154], taps[170], taps[182]
            buttons.update({146: 1 << 4, 167: 1 << 4, 185: 1 << 4, 215: sp.KEY_B, 221: sp.KEY_B,
                            227: sp.KEY_B, 245: 1 << 4, 257: sp.KEY_A, 263: sp.KEY_B, 269: sp.KEY_B,
                            281: sp.KEY_B, 287: sp.KEY_B, 299: sp.KEY_A})
            taps.update({153: (160, 86), 160: (160, 86), 173: (160, 86), 179: (160, 112),
                         191: (160, 112), 197: (160, 58), 203: (160, 86), 209: (160, 86),
                         233: (160, 86), 239: (160, 138), 251: (160, 86), 275: (160, 58),
                         293: (160, 190), 306: (160, 112), 318: (160, 190)})
            delay += 136
        if args.native_generation:
            del buttons[146], buttons[161], taps[154], taps[170], taps[182]
            buttons.update({146: 1 << 4, 188: 1 << 4, 209: sp.KEY_B, 230: sp.KEY_B, 237: sp.KEY_B,
                            251: sp.KEY_B, 258: sp.KEY_B, 272: sp.KEY_A})
            taps.update({153: (160, 112), 160: (160, 112), 167: (160, 112), 174: (240, 125),
                         181: (160, 86), 195: (160, 138), 202: (160, 86), 216: (160, 112),
                         223: (160, 164), 244: (160, 58), 265: (160, 190), 280: (160, 112),
                         292: (160, 190)})
            delay += 110
        if args.native_bindings:
            del buttons[146], buttons[161], taps[154], taps[170], taps[182]
            buttons.update({146: 1 << 4, 167: sp.KEY_B, 174: sp.KEY_B, 181: sp.KEY_B, 188: sp.KEY_B,
                            195: sp.KEY_Y, 202: sp.KEY_X, 209: sp.KEY_START, 223: sp.KEY_A})
            taps.update({153: (160, 138), 160: (160, 112), 216: (160, 190),
                         232: (160, 112), 244: (160, 190)})
            delay += 72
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
                capture_editor_keyboard(rpc, output / "metadata-keyboard.png", 85)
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
                    sp._wait_for_log(log, emulator, r"UPSTREAM_SP_STOPPED unit=\d+ input=circle", 50)
                    sp._wait_for_log(log, emulator, r"UPSTREAM_EDITOR_PLAYTEST_RESTORED width=150 height=250", 65)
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
                    if args.native_rule_music:
                        capture_editor_keyboard(rpc, output / "map-music-keyboard.png", 110)
                    if args.native_rule_search:
                        capture_editor_keyboard(rpc, output / "map-rule-search-keyboard.png", 45)
                    if args.native_rule_clipboard:
                        sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_RULE_CLIPBOARD action=export", 75)
                        capture(rpc, output / "map-rules-clipboard.png", (49, 271), 6)
                    team = r"\w+" if args.native_rule_clipboard else "malis"
                    sp._wait_for_log(log, emulator, rf"UPSTREAM_NATIVE_EDITOR_RULES_APPLIED fog=\w+ waveTeam={team}",
                                     125 if args.native_rule_search else 100)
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
    parser.add_argument("--native-resize", action="store_true", help="Resize and shift the map before export")
    parser.add_argument("--native-playtest", action="store_true", help="Play the edited draft and return before export")
    parser.add_argument("--native-waves", action="store_true", help="Import, edit, plot and export stock map waves")
    parser.add_argument("--native-rules", action="store_true", help="Edit stock fog and the enemy team before export")
    rule_mode = parser.add_mutually_exclusive_group()
    rule_mode.add_argument("--native-rule-music", action="store_true", help="Also author the two stock music lists")
    rule_mode.add_argument("--native-rule-search", action="store_true", help="Find the planet rules and reset the environment")
    rule_mode.add_argument("--native-rule-clipboard", action="store_true", help="Import and export stock rules JSON")
    parser.add_argument("--native-objectives", action="store_true", help="Edit a stock objective graph before export")
    parser.add_argument("--native-generation", action="store_true", help="Edit and preview a stock generator filter")
    parser.add_argument("--native-bindings", action="store_true", help="Swap Undo and Redo on the editor canvas")
    parser.add_argument("--trace-undo", action="store_true", help="Record native history operations at the centre tile")
    args = parser.parse_args()
    if args.native_rule_music or args.native_rule_search or args.native_rule_clipboard:
        args.native_rules = True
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

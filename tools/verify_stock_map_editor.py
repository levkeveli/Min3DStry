#!/usr/bin/env python3
"""Replay the stock ARM11 map editor and inspect its export in unmodified Java."""

import argparse
from pathlib import Path
import re
import shutil
import tempfile
import time

from campaign_settings_fixture import stock_console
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


def compare_stock(args, exported, x, y, original, replacement):
    with tempfile.TemporaryDirectory(prefix="m3ds-editor-readback-") as temp:
        directory = Path(temp)
        shutil.copyfile(args.map, directory / "original.msav")
        shutil.copyfile(exported, directory / "edited.msav")
        author = " + '3'" if args.native_ui else ""
        script = f"""
            const Fi = Packages.arc.files.Fi, MapIO = Packages.mindustry.io.MapIO,
                  SaveIO = Packages.mindustry.io.SaveIO;
            const load = name => {{
                Vars.logic.reset();
                const map = MapIO.createMap(Fi.get(name), true);
                SaveIO.load(map.file);
                return map;
            }};
            const original = load('original.msav');
            if (String(Vars.world.tile({x},{y}).floor().name) !== '{original}')
                throw 'Unexpected original floor';
            const edited = load('edited.msav');
            if (edited.width !== original.width || edited.height !== original.height ||
                String(edited.name()) !== String(original.name()) ||
                String(edited.tags.get("author", "")) !== String(original.tags.get("author", "")){author} ||
                String(edited.tags.get("genfilters", "")) !== String(original.tags.get("genfilters", "")) ||
                String(Vars.world.tile({x},{y}).floor().name) !== '{replacement}')
                throw 'Unexpected exported map';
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
    source = root / "maps/imports/Glacier-SD.msav" if args.native_ui or args.native_picker else root / "editor-map.msav"
    source.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(args.map, source)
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
        write_movie(movie, model, seconds=228,
                    buttons={94: 1 << 8, 103: sp.KEY_A, 119: sp.KEY_X, 133: sp.KEY_Y,
                             145: sp.KEY_START, 178: sp.KEY_B, 193: sp.KEY_A},
                    taps={34: (160, 118), 58: (160, 86), 65: (160, 86), 72: (160, 86),
                          151: (160, 86), 156: (160, 112), 164: (75, 80), 171: (260, 224),
                          186: (160, 190), 202: (160, 112), 214: (160, 190)})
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
            (output / "edited.png").write_bytes(rpc.screenshot())
            if args.native_ui:
                capture_editor_keyboard(rpc, output / "metadata-keyboard.png", 85)
                sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_DISCARD open=true", 30)
                sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_DISCARD canceled=true", 30)
            sp._wait_for_log(log, emulator, r"UPSTREAM_EDITOR_EXPORTED file=Edited-1\.msav", 90)
            if args.native_ui:
                sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_EDITOR_EXIT discard=false", 35)
        finally:
            rpc.close()
            sp._stop_proc(emulator, azahar)
            (output / "editor.log").write_bytes(log.read_bytes())
        original = re.search(r"floor=([\w-]+)", undo.split("action=undo x=75 y=125")[-1]).group(1)
        replacement = re.search(r"floor=([\w-]+)", redo.split("action=redo x=75 y=125")[-1]).group(1)
        if original == replacement:
            raise AssertionError("The pencil left the stock Glacier floor unchanged")
        if source.read_bytes() != args.map.read_bytes():
            raise AssertionError("Export wrote over the input map")
        compare_stock(args, root / "maps/Edited-1.msav", 75, 125, original, replacement)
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
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--native-ui", action="store_true", help="Use the native dual-screen editor session")
    mode.add_argument("--native-picker", action="store_true", help="Open bundled and SD maps through the title")
    args = parser.parse_args()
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

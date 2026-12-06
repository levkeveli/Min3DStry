#!/usr/bin/env python3
"""Replay campaign research on Azahar in New 3DS mode by default and reopen the results in stock Mindustry."""

from __future__ import annotations

import argparse
import re
import shutil
import time
from pathlib import Path

import verify_upstream_singleplayer as sp
from campaign_research_fixture import CASES, check
from verify_native_linked_camera import capture
from verify_upstream_campaign_launch import write_input_replay
from verify_upstream_factory_plans import write_movie


def verify(model: str, planet: str, rom: Path, azahar: str, config: Path, log: Path,
           fixtures: Path, output: Path, *, globe: bool = False, native_session: bool = False,
           reload_sector: bool = False, native_globe: bool = False) -> tuple[Path, Path]:
    _, name, _, _, block, _, _, unlocked = CASES[planet]
    prefix = f"{model}-{planet}"
    if native_session:
        prefix += "-session"
    elif native_globe:
        prefix += "-native-globe"
    elif globe:
        prefix += "-globe"
    sd = (output / "virtual-sd" / prefix).resolve()
    root = sd / "3ds/min3dstry"
    saves = root / "saves"
    slot = saves / name
    settings = root / "settings.bin"
    replay = output / f"{prefix}.ctm"
    window = [
        (65, 67, (1 << 9) | sp.KEY_SELECT),
        (80, 82, 1 << 7),
        (86, 88, 1),
        (101, 103, 1),
        (108, 110, 1 << 1),
        (115, 117, 1 << 1),
        (129, 131, sp.KEY_START),
    ]
    if native_session:
        taps = {73: (160, 191), 101: (204, 226)}
        buttons = {65: sp.KEY_START, 80: sp.KEY_DOWN, 87: sp.KEY_A,
                   113: sp.KEY_B, 120: sp.KEY_B, 127: sp.KEY_B}
        if reload_sector:
            buttons.update({138: sp.KEY_START, 154: sp.KEY_A, 162: sp.KEY_B, 170: sp.KEY_A})
            taps.update({146: (160, 112), 178: (240, 125)})
        # Azahar pauses when the movie ends. Keep supplying idle input while the 512-tile sector reopens.
        write_movie(replay, model, seconds=310 if reload_sector else 145, taps=taps, buttons=buttons)
    elif native_globe:
        write_movie(replay, model, seconds=225,
                    taps={94: (160, 86), 120: (160, 138), 147: (204, 226)},
                    buttons={65: sp.KEY_START, 73: sp.KEY_RIGHT, 81: sp.KEY_A, 108: sp.KEY_A,
                             130: sp.KEY_DOWN, 137: sp.KEY_A, 159: sp.KEY_B, 168: sp.KEY_Y,
                             178: sp.KEY_B, 188: sp.KEY_B, 198: sp.KEY_A, 208: sp.KEY_B})
    elif globe:
        window = [
            (0, 24, 1 << 8),
            (44, 49, sp.KEY_X),
            (112, 116, 1 << 8),
            (159, 161, sp.KEY_X),
            (178, 180, sp.KEY_X),
            (193, 195, 1 << 7),
            (200, 202, 1),
            (215, 217, 1),
            (224, 226, 1 << 1),
            (233, 235, sp.KEY_Y),
            (245, 247, sp.KEY_B),
            (256, 258, sp.KEY_B),
            (268, 270, sp.KEY_B),
        ]
        write_movie(replay, model, taps={143: (160, 222)}, buttons={start: key for start, _, key in window},
                    button_durations={start: end - start for start, end, _ in window}, seconds=284)
    else:
        write_input_replay(replay, model, window, 129, b"Min3DStry Campaign Research")

    config_snapshot = config.read_bytes() if config.is_file() else None
    saves.mkdir(parents=True)
    # The legacy fixture uses UpstreamPauseMenu, whose Research action still opens the legacy tree.
    native_research = native_session or native_globe
    sp.stage_direct_startup(sd, legacy_controls=not native_research)
    if native_research:
        (root / "native-view.txt").touch()
    try:
        shutil.copyfile(fixtures / name, slot)
        fixture_settings = "serpulo-globe-settings.bin" if globe else f"{planet}-settings.bin"
        shutil.copyfile(fixtures / fixture_settings, settings)
        storage = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"}}
        config.parent.mkdir(parents=True, exist_ok=True)
        config.write_text(sp.az.patch_qt_config_text((config_snapshot or b"").decode("utf-8"), storage),
                          encoding="utf-8")
        proc, rpc = sp._launch_azahar(model, rom, azahar, config, log, replay)
        try:
            if native_session:
                verify_session_frames(model, planet, block, unlocked, name, output, prefix, proc, rpc, log)
                if reload_sector:
                    verify_sector_reload(output, prefix, proc, rpc, log, name)
                return slot, settings
            if native_globe:
                verify_native_globe_frames(planet, block, unlocked, name, output, prefix, proc, rpc, log)
                return slot, settings
            if globe:
                sp._wait_for_log(log, proc, r"UPSTREAM_CAMPAIGN_GLOBE_RESEARCH planet=serpulo\b", 200)
            else:
                sp._wait_for_log(log, proc, r"UPSTREAM_SP_LOADED source=campaign\b", 120)
            sp._wait_for_log(log, proc, rf"UPSTREAM_CAMPAIGN_RESEARCH_OPEN tree={planet}\b", 160)
            sp._wait_for_log(log, proc, rf"UPSTREAM_CAMPAIGN_RESEARCH_TREE_FRAME tree={planet}\b", 30)
            tree = rpc.screenshot()
            (output / f"{prefix}-tree.png").write_bytes(tree)
            # The selected root starts centered. Sample well inside its frame,
            # where the stock icon must cover the plain background.
            icon_points = tuple((x, y) for y in range(110, 131, 5) for x in range(190, 211, 5))
            image = sp.az.inspect_png(tree, icon_points)
            if image["top_distinct_colors"] < 8 or len(set(image["samples"].values())) < 4:
                raise AssertionError(f"{prefix}: the research tree or its centered stock icon did not render")
            if globe:
                sp._wait_for_log(log, proc, r"UPSTREAM_CAMPAIGN_RESEARCH_ZOOM tree=serpulo percent=90\b", 90)
                time.sleep(1)
                (output / f"{prefix}-zoom.png").write_bytes(rpc.screenshot())
                sp._wait_for_log(log, proc, r"UPSTREAM_CAMPAIGN_RESEARCH_SWITCH tree=erekir\b", 100)
                sp._wait_for_log(log, proc, r"UPSTREAM_CAMPAIGN_RESEARCH_SWITCH tree=serpulo\b", 90)
            sp._wait_for_log(log, proc, rf"UPSTREAM_CAMPAIGN_RESEARCH_SELECTED node={block} selectable=true\b", 90)
            screenshot = rpc.screenshot()
            if sp.az.inspect_png(screenshot)["top_distinct_colors"] < 8:
                raise AssertionError(f"{prefix}: research details did not render")
            (output / f"{prefix}-research.png").write_bytes(screenshot)
            sp._wait_for_log(log, proc,
                             rf"UPSTREAM_CAMPAIGN_RESEARCH_CHANGED node={block} unlocked={str(unlocked).lower()}\b", 90)
            if not globe:
                sp._wait_for_log(log, proc, rf"UPSTREAM_CAMPAIGN_SAVED slot={name}\b", 90)
            else:
                sp._wait_for_log(log, proc, r"UPSTREAM_DATABASE_OPEN tab=sun rows=[1-9][0-9]*", 35)
                (output / f"{prefix}-database.png").write_bytes(rpc.screenshot())
                sp._wait_for_log(log, proc, r"UPSTREAM_DATABASE_CLOSE\b", 30)
            transcript = sp._wait_for_log(log, proc, r"UPSTREAM_SP_EXIT\b", 90 if globe else 20)
            if globe and ("UPSTREAM_SP_LOADED" in transcript or slot.read_bytes() != (fixtures / name).read_bytes()):
                raise AssertionError("Research from the globe opened or rewrote the stored sector world")
            result = output / f"{prefix}-{name}"
            result_settings = output / f"{prefix}-settings.bin"
            shutil.copyfile(slot, result)
            shutil.copyfile(settings, result_settings)
            return result, result_settings
        finally:
            try:
                rpc.close()
            finally:
                sp._stop_proc(proc, azahar)
                if log.is_file():
                    (output / f"{prefix}.log").write_bytes(log.read_bytes())
    finally:
        if config_snapshot is None:
            config.unlink(missing_ok=True)
        else:
            config.write_bytes(config_snapshot)


def verify_session_frames(model, planet, block, unlocked, name, output, prefix, proc, rpc, log):
    sp._wait_for_log(log, proc, r"UPSTREAM_SP_LOADED source=campaign\b", 120)
    sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_WORLD_READY", 60)
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SESSION open=true live=false paused=true", 75)
    sp._wait_for_log(log, proc, rf"UPSTREAM_NATIVE_RESEARCH open=true root={planet}\b", 30)
    capture(rpc, output / f"{prefix}-tree.png", (49, 271), 6)
    sp._wait_for_log(log, proc, rf"UPSTREAM_NATIVE_RESEARCH detail={block}\b", 30)
    capture(rpc, output / f"{prefix}-research.png", (49, 271), 6)
    sp._wait_for_log(log, proc,
        rf"(?s)UPSTREAM_NATIVE_RESEARCH node={block} unlocked={str(unlocked).lower()}\b.*?"
        rf"UPSTREAM_SP_SAVED path=[^\r\n]*{name}\b", 35)
    capture(rpc, output / f"{prefix}-contributed.png", (49, 271), 6)
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SESSION open=false live=false paused=false", 40)
    print(f"[PASS] {model} {planet} native Session research returned to gameplay", flush=True)


def verify_sector_reload(output, prefix, proc, rpc, log, slot):
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_LOAD open=true campaign=true slots=1", 40)
    capture(rpc, output / f"{prefix}-load.png", (49, 271), 6)
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_LOAD confirm=pending", 18)
    capture(rpc, output / f"{prefix}-load-confirm.png", (49, 306), 6)
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_LOAD confirm=cancelled", 18)
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_LOAD confirm=accepted", 35)
    log_text = sp._wait_for_log(log, proc,
        r"(?s)UPSTREAM_NATIVE_LOAD confirm=cancelled.*?UPSTREAM_NATIVE_LOAD confirm=accepted"
        r".*?UPSTREAM_SP_LOADED source=campaign\b"
        rf".*?UPSTREAM_PAUSE_MENU load=true picker=current[^\r\n]*file={re.escape(slot)}\b", 90)
    loaded_maps = re.findall(r"UPSTREAM_SP_LOADED source=campaign map=([^\s]+)", log_text)
    if len(loaded_maps) != 2 or loaded_maps[0] != loaded_maps[1] or log_text.count("UPSTREAM_PAUSE_MENU load=true") != 1:
        raise AssertionError(f"Expected one reload of the active sector after confirmation: {loaded_maps}")
    print("[PASS] native Session cancelled the first load and reloaded the current sector after confirmation",
          flush=True)


def verify_native_globe_frames(planet, block, unlocked, name, output, prefix, proc, rpc, log):
    sector = 170 if planet == "serpulo" else 10
    sp._wait_for_log(log, proc, rf"UPSTREAM_CAMPAIGN_GLOBE_FRAME planet={planet} sector={sector} selection=-1\b", 150)
    sp._wait_for_log(log, proc, rf"UPSTREAM_CAMPAIGN_GLOBE_PREVIEW planet={planet} sector={sector}\b", 30)
    sp._wait_for_log(log, proc, rf"UPSTREAM_NATIVE_RESEARCH open=true root={planet}\b", 30)
    sp._wait_for_log(log, proc, rf"UPSTREAM_NATIVE_RESEARCH detail={block}\b", 35)
    # Details replace the split tree header with a single full-width row.
    capture(rpc, output / f"{prefix}-research.png", (256, 271), 8)
    sp._wait_for_log(log, proc,
        rf"(?s)UPSTREAM_NATIVE_RESEARCH node={block} unlocked={str(unlocked).lower()}\b.*?"
        rf"UPSTREAM_SP_SAVED path=[^\r\n]*{name}\b", 35)
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_DATABASE open=true", 30)
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_DATABASE open=false", 25)
    restored = rf"UPSTREAM_NATIVE_GLOBE_RESEARCH_BACK planet={planet} focus=3 selection={sector}\b"
    reopened = rf"UPSTREAM_NATIVE_RESEARCH open=true root={planet}\b"
    trace = sp._wait_for_log(log, proc, rf"(?s){restored}.*?{reopened}.*?{restored}", 55)
    _, _, globe_trace = trace.partition("UPSTREAM_CAMPAIGN_GLOBE_FRAME")
    if "UPSTREAM_CAMPAIGN_RESEARCH_OPEN" in globe_trace or "UPSTREAM_CAMPAIGN_SELECTED " in globe_trace:
        raise AssertionError("Native Research opened the legacy graph or consumed a sector selection")
    if globe_trace.count(f"UPSTREAM_NATIVE_RESEARCH node={block} ") != 1:
        raise AssertionError("The button-only visit changed the research contribution")
    print(f"[PASS] New 3DS {planet} globe research opened by touch and by A, preserving sector preview {sector}",
          flush=True)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--fixtures", type=Path, required=True)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--java", default="java")
    parser.add_argument("--azahar")
    parser.add_argument("--portable-profile", type=Path)
    route = parser.add_mutually_exclusive_group()
    route.add_argument("--native-session", action="store_true", help="Exercise the bottom Session research panel")
    route.add_argument("--native-globe", action="store_true", help="Exercise the bottom research panel over the campaign globe")
    parser.add_argument("--reload-sector", action="store_true",
                        help="After native research, cancel a reload once and then confirm it")
    parser.add_argument("--model", choices=("new3ds",))
    parser.add_argument("--planet", choices=CASES)
    parser.add_argument("--output-dir", type=Path, default=Path("build/campaign-research-emu"))
    args = parser.parse_args()
    if args.reload_sector and not args.native_session:
        parser.error("--reload-sector requires --native-session")

    azahar = sp.az.resolve_azahar_bin(args.azahar)
    if args.portable_profile:
        config = args.portable_profile / "config/qt-config.ini"
        log = args.portable_profile / "log/azahar_log.txt"
    else:
        config, log = sp.az.resolve_azahar_paths(azahar)
    args.output_dir.mkdir(parents=True, exist_ok=True)
    for model in (args.model,) if args.model else ("new3ds",):
        for planet in (args.planet,) if args.planet else CASES:
            world, settings = verify(model, planet, args.rom, azahar, config, log, args.fixtures, args.output_dir,
                                     native_session=args.native_session, reload_sector=args.reload_sector,
                                     native_globe=args.native_globe)
            check(args.java, args.server, planet, world, settings)
            print(f"[PASS] {model} {planet} controller research", flush=True)
        if args.planet is None and not (args.native_session or args.native_globe):
            world, settings = verify(model, "serpulo", args.rom, azahar, config, log, args.fixtures,
                                     args.output_dir, globe=True)
            check(args.java, args.server, "serpulo", world, settings, globe=True)


if __name__ == "__main__":
    main()

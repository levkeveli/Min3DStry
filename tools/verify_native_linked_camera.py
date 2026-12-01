"""Exercise real linked world zoom in the native offline session."""

import argparse
from pathlib import Path
import re
import shutil

import verify_upstream_singleplayer as sp
from verify_upstream_factory_plans import write_movie


def capture(rpc, destination):
    png = rpc.screenshot(res_scale=1)
    destination.write_bytes(png)
    panel_pixel = (277, 436)
    world_samples = tuple((x, y) for y in range(16, 240, 24) for x in range(16, 400, 24))
    colors = sp.az.inspect_png(png, (panel_pixel, *world_samples))
    if (colors["width"], colors["height"]) != (400, 480):
        raise AssertionError(f"Expected native stacked screens: {colors}")
    if min(colors["top_distinct_colors"], colors["bottom_distinct_colors"]) < 16:
        raise AssertionError(f"Expected world art on both displays: {colors}")
    if colors["samples"][panel_pixel] != (38, 45, 52):
        raise AssertionError(f"Missing bottom zoom control: {colors}")
    return tuple(colors["samples"][point] for point in world_samples)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    sd = (args.output / "sdmc").resolve()
    (sd / "3ds/min3dstry").mkdir(parents=True, exist_ok=True)
    sp.stage_direct_startup(sd)
    (sd / "3ds/min3dstry/native-view.txt").touch()
    replay = args.output / "linked-camera.ctm"
    write_movie(replay, "new3ds", taps={71: (160, 103), 80: (308, 204)}, seconds=100,
                buttons={54: sp.KEY_SELECT | (1 << 9), 64: sp.KEY_SELECT | (1 << 9),
                         75: sp.KEY_RIGHT, 92: sp.KEY_START}, button_durations={75: 0.22, 92: 4})
    azahar = sp.az.resolve_azahar_bin(args.azahar)
    config, log = sp.az.resolve_azahar_paths(azahar)
    originals = {path: path.read_bytes() if path.is_file() else None for path in (config, log)}
    isolated = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"}}
    try:
        config.parent.mkdir(parents=True, exist_ok=True)
        initial = (originals[config] or b"").decode("utf-8")
        config.write_text(sp.az.patch_qt_config_text(initial, isolated), encoding="utf-8")
        proc, rpc = sp._launch_azahar("new3ds", args.rom, azahar, config, log, replay)
        try:
            sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_WORLD_READY top=400x240 bottom=320x192 factor=1\.0", 95)
            normal = capture(rpc, args.output / "world-1x.png")
            sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_WORLD_ZOOM factor=0\.5 span=40\.0x24\.0", 60)
            capture(rpc, args.output / "world-0.5x.png")
            sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_WORLD_ZOOM factor=0\.25 span=80\.0x48\.0", 40)
            low = capture(rpc, args.output / "world-0.25x.png")
            if sum(a != b for a, b in zip(low, normal)) < len(normal) // 4:
                raise AssertionError("Lowest stop did not change enough of the top world view")
            output = sp._wait_for_log(log, proc,
                r"(?s)factor=0\.25 span=80\.0x48\.0.*?factor=0\.5 span=40\.0x24\.0", 45)
            if "UPSTREAM_MINIMAP_VIEW open=true" in output or "UPSTREAM_SP_SAVED " in output:
                raise AssertionError("The zoom chord leaked a map or save action")
            picks = [(int(x), int(y)) for x, y in re.findall(
                r"UPSTREAM_LINKED_WORLD_CURSOR x=(\d+) y=(\d+) factor=0\.25\b", output)]
            if len(picks) != 2 or picks[1] != (picks[0][0] + 1, picks[0][1]):
                raise AssertionError(f"Expected a world tap and one rightward tile at 0.25x: {picks}")
            capture(rpc, args.output / "world-0.5x-touch.png")
            sp._wait_for_log(log, proc, r"UPSTREAM_SP_EXIT\b", 45)
        finally:
            rpc.close()
            sp._stop_proc(proc, azahar)
            if log.is_file():
                shutil.copyfile(log, args.output / "azahar.log")
    finally:
        for path, data in originals.items():
            if data is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(data)
    print("UPSTREAM_LINKED_CAMERA_EMULATOR model=new3ds screens=2 hardware_chords=2 touch=ok cursor=ok", flush=True)


if __name__ == "__main__":
    main()

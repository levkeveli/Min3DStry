"""Replay the original installed-mod controls and check their saved settings."""

import argparse
import hashlib
from pathlib import Path
import shutil
import time

import verify_upstream_singleplayer as sp
from verify_stock_local_mod_discovery import SERVER_SHA256, capture_stock, stage
from verify_upstream_factory_plans import write_movie
from verify_upstream_live_net import wait_for


OPEN_MODS = {25: sp.KEY_DOWN, 35: sp.KEY_DOWN, 45: sp.KEY_DOWN, 55: sp.KEY_DOWN, 66: sp.KEY_A}


def screenshot(rpc, output):
    # The menu marker is emitted just before the next frame is presented.
    time.sleep(0.45)
    output.write_bytes(rpc.screenshot(res_scale=1))


def replay(args, config, log, data, tag):
    output = args.output / tag
    output.mkdir()
    movie = output / "mods.ctm"
    editing = tag == "disable"
    buttons = {**OPEN_MODS, 96: sp.KEY_A, 111: sp.KEY_A, 128: sp.KEY_B, 146: sp.KEY_A} if editing else {
        **OPEN_MODS, 98: sp.KEY_START,
    }
    write_movie(movie, "new3ds", taps={}, buttons=buttons, seconds=159 if editing else 110,
                button_durations={second: 4 for second in buttons})
    proc, rpc = sp._launch_azahar("new3ds", args.rom, args.azahar, config, log, movie)
    try:
        wait_for(log, proc, r"UPSTREAM_BOOT mode=title\b", 80)
        wait_for(log, proc, r"UPSTREAM_TITLE_MODS entries=4\b", 105)
        state = "enabled" if editing else "disabled"
        wait_for(log, proc, rf"UPSTREAM_TITLE_MOD_STATE name=fixture-addon state={state}\b", 15)
        wait_for(log, proc, r"UPSTREAM_TITLE_MOD_STATE name=fixture-core state=enabled\b", 15)
        wait_for(log, proc, r"UPSTREAM_TITLE_MOD_STATE name=missing-dependency state=missingDependencies\b", 15)
        screenshot(rpc, output / "inventory.png")
        if editing:
            wait_for(log, proc, r"UPSTREAM_TITLE_MOD_DETAILS name=fixture-addon toggle=true\b", 55)
            screenshot(rpc, output / "addon.png")
            wait_for(log, proc, r"UPSTREAM_TITLE_MOD_SET name=fixture-addon enabled=false\b", 45)
            wait_for(log, proc, r"UPSTREAM_TITLE_MOD_RELOAD\b", 45)
            screenshot(rpc, output / "reload.png")
        wait_for(log, proc, r"UPSTREAM_SP_EXIT\b", 55)
        shutil.copy2(data / "settings.bin", output / "settings.bin")
    finally:
        rpc.close()
        sp._stop_proc(proc, args.azahar)
        if log.is_file():
            shutil.copy2(log, output / "azahar.log")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--output", type=lambda value: Path(value).resolve(), required=True)
    parser.add_argument("--java", default="java")
    parser.add_argument("--azahar")
    args = parser.parse_args()
    args.server = args.server.resolve()
    with args.server.open("rb") as release:
        if hashlib.file_digest(release, "sha256").hexdigest() != SERVER_SHA256:
            raise ValueError("Expected the unmodified v160.8 Java server")
    args.azahar = sp.az.resolve_azahar_bin(args.azahar)
    config, log = sp.az.resolve_azahar_paths(args.azahar)
    original = {path: path.read_bytes() if path.is_file() else None for path in (config, log)}
    sd = args.output / "sdmc"
    data = sd / "3ds/min3dstry"
    stage(data)
    try:
        config.parent.mkdir(parents=True, exist_ok=True)
        initial = (original[config] or b"").decode("utf-8")
        config.write_text(sp.az.patch_qt_config_text(initial, {
            "Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"},
        }), encoding="utf-8")
        replay(args, config, log, data, "disable")
        stock = capture_stock(args.java, args.server, data)
        serialized = [line for line in stock if line.startswith("UPSTREAM_LOCAL_MOD_SERIALIZED")]
        if serialized != ["UPSTREAM_LOCAL_MOD_SERIALIZED\tfixture-core:1.2"]:
            raise AssertionError(f"Unexpected enabled packages on stock Java: {serialized}")
        if "UPSTREAM_LOCAL_MOD\tfixture-addon\tFixture Addon\t2.0\tdisabled" not in stock:
            raise AssertionError("Stock Java did not see the Addon as disabled")
        (args.output / "stock-inventory.txt").write_text("\n".join(stock) + "\n", encoding="utf-8")
        replay(args, config, log, data, "reopen")
    finally:
        for path, contents in original.items():
            if contents is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(contents)
    print("UPSTREAM_MOD_MENU_REPLAY model=new3ds disabled=persisted reload=stock remaining=fixture-core:1.2")


if __name__ == "__main__":
    main()

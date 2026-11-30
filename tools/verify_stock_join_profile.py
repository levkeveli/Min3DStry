"""Edit and reconnect a New 3DS profile through stock Mindustry's Join route."""

import argparse
import json
from pathlib import Path
import re
import time

import verify_upstream_singleplayer as sp
from verify_stock_inventory_transfer import stock_session
from verify_stock_schematic_capture import edit_text
from verify_upstream_factory_plans import stock_command, write_movie
from verify_upstream_live_net import stop, wait_for


NAME = "New3DS stock profile"
LEGACY = "Previous handmade profile\n"
JOIN = {24: sp.KEY_A, 33: sp.KEY_DOWN, 42: sp.KEY_A}
EDIT = {
    **JOIN,
    54: sp.KEY_UP, 62: sp.KEY_UP, 70: sp.KEY_UP, 78: sp.KEY_UP, 86: sp.KEY_A,
    100: sp.KEY_DOWN, 108: sp.KEY_A,
    # Move from Color through Community, Remote, Address and Refresh to the LAN host.
    132: sp.KEY_DOWN, 140: sp.KEY_DOWN, 148: sp.KEY_DOWN, 156: sp.KEY_DOWN,
    164: sp.KEY_DOWN, 172: sp.KEY_A, 180: sp.KEY_A, 234: sp.KEY_START,
}
REJOIN = {
    **JOIN,
    54: sp.KEY_DOWN, 62: sp.KEY_DOWN, 70: sp.KEY_A, 81: sp.KEY_A, 145: sp.KEY_START,
}


def screenshot_palette(rpc, output):
    points = {(118, 275): (130, 117, 154), (280, 405): (44, 171, 254)}
    deadline = time.monotonic() + 7
    while True:
        image = rpc.screenshot(res_scale=1)
        samples = sp.az.inspect_png(image, tuple(points))["samples"]
        if samples == points:
            output.write_bytes(image)
            return
        if time.monotonic() >= deadline:
            output.write_bytes(image)
            raise AssertionError(f"Stock palette colors differ: {samples}")
        time.sleep(0.1)


def check_profile(server, log, directory, host, edit):
    state = (
        f"var pilot = Groups.player.find(boolf(p => String(p.name)==={json.dumps(NAME)})); "
        "if (pilot === null || (pilot.color.rgba8888() >>> 0) !== 0x2cabfeff) "
        "throw 'Name or color differs in the stock session'; "
        "var profile = new Packages.arc.Settings(); "
        f"profile.setDataDirectory(new Packages.arc.files.Fi({json.dumps(directory.as_posix())})); "
        "profile.load(); "
        "var profileBase64 = Packages.arc.util.serialization.Base64Coder; "
        # The stock server's UUID includes the eight-byte CRC field from ConnectPacket.
        "var packetUuid = profileBase64.decode(String(pilot.uuid())); "
        "var savedUuid = profileBase64.decode(String(profile.getString('uuid'))); "
        "var profileArrays = Packages.java.util.Arrays; "
        f"if (String(profile.getString('name')) !== {json.dumps(NAME)} "
        "|| (profile.getInt('color-0') >>> 0) !== 0x2cabfeff "
        "|| packetUuid.length !== 16 || savedUuid.length !== 8 "
        "|| !profileArrays.equals(profileArrays.copyOf(packetUuid, 8), savedUuid) "
        f"|| String(profile.getString({json.dumps('usid-' + host)})) !== String(pilot.usid())) "
        "throw 'Saved original settings differ from the session'; "
    )
    if edit:
        marker = "STOCK_JOIN_PROFILE_EDIT settings=stock identity=recorded"
        state += "var firstUuid = String(pilot.uuid()), firstUsid = String(pilot.usid()); "
    else:
        marker = "STOCK_JOIN_PROFILE_REJOIN settings=stock identity=preserved"
        state += (
            "if (String(pilot.uuid()) !== firstUuid || String(pilot.usid()) !== firstUsid) "
            "throw 'Rejoining changed the stock profile IDs'; "
        )
    stock_command(server, log, f"js {state} {json.dumps(marker)};", marker)


def replay(args, server, server_log, directory, edit):
    tag = "edit" if edit else "rejoin"
    output = args.output / tag
    output.mkdir(parents=True, exist_ok=True)
    movie = output / "profile.ctm"
    write_movie(movie, "new3ds", live=True, taps={120: (240, 166)} if edit else {},
                buttons=EDIT if edit else REJOIN, seconds=245 if edit else 156,
                button_durations={234 if edit else 145: 5})
    proc, rpc = sp._launch_azahar("new3ds", args.rom, args.azahar, args.config, args.log, movie)
    try:
        wait_for(args.log, proc, r"UPSTREAM_LAN_SCAN hosts=1\b", 120)
        if edit:
            wait_for(args.log, proc, r"UPSTREAM_PLAYER_PROFILE name=prompt", 80)
            edit_text(NAME)
            wait_for(args.log, proc, r"UPSTREAM_PLAYER_PROFILE name=saved", 35)
            wait_for(args.log, proc, r"UPSTREAM_PLAYER_PROFILE palette=open colors=16", 45)
            screenshot_palette(rpc, output / "stock-palette.png")
            wait_for(args.log, proc, r"UPSTREAM_PLAYER_PROFILE color=saved index=15\b", 35)
        selected = r"UPSTREAM_LAN_SELECTED address=(\S+) port=6567\b"
        client_log = wait_for(args.log, proc, selected, 85)
        host = re.search(selected, client_log).group(1)
        wait_for(args.log, proc, r"UPSTREAM_NETWORK_FRAME unit=\d+", 135)
        check_profile(server, server_log, directory, host, edit)
        (output / "joined.png").write_bytes(rpc.screenshot(res_scale=1))
        wait_for(args.log, proc, r"UPSTREAM_LIVE_CONTROLS_LEFT\b", 80)
        wait_for(server_log, server, rf"{re.escape(NAME)} has disconnected", 30)
    finally:
        rpc.close()
        sp._stop_proc(proc, args.azahar)
        if args.log.is_file():
            (output / "azahar.log").write_bytes(args.log.read_bytes())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--output", type=lambda value: Path(value).resolve(), required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--java", default="java")
    args = parser.parse_args()
    args.port = 6567
    args.azahar = sp.az.resolve_azahar_bin(args.azahar)
    args.config, args.log = sp.az.resolve_azahar_paths(args.azahar)
    previous = {path: path.read_bytes() if path.is_file() else None for path in (args.config, args.log)}
    sd = args.output / "sdmc"
    directory = sd / "3ds/min3dstry"
    directory.mkdir(parents=True, exist_ok=True)
    legacy = directory / "player-name.txt"
    legacy.write_text(LEGACY, encoding="utf-8", newline="\n")
    server, log = stock_session(args, args.output / "stock-server")
    try:
        args.config.parent.mkdir(parents=True, exist_ok=True)
        initial = (previous[args.config] or b"").decode("utf-8")
        args.config.write_text(sp.az.patch_qt_config_text(initial, {
            "Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"},
        }), encoding="utf-8")
        replay(args, server, log, directory, edit=True)
        (args.output / "edit/settings.bin").write_bytes((directory / "settings.bin").read_bytes())
        # Stock Java checks the persisted profile fields and both connection IDs in replay().
        replay(args, server, log, directory, edit=False)
        if legacy.read_bytes() != LEGACY.encode("utf-8"):
            raise AssertionError("Rejoining changed the legacy name file")
    finally:
        stop(server)
        for path, data in previous.items():
            if data is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(data)
    print("UPSTREAM_JOIN_PROFILE model=new3ds name=stock color=stock rejoin=preserved")


if __name__ == "__main__":
    main()

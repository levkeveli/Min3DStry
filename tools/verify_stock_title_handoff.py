#!/usr/bin/env python3
"""Replay offline, Java multiplayer, and offline again in one New 3DS process."""

import argparse
import hashlib
from pathlib import Path
import re
import shutil

import verify_upstream_singleplayer as sp
from verify_stock_inventory_transfer import stock_session
from verify_upstream_campaign_launch import write_input_replay
from verify_upstream_factory_plans import stock_command
from verify_upstream_live_net import SERVER_SHA256, stop, wait_for


OFFLINE_LOAD = (
    r"UPSTREAM_TITLE_LOAD_SELECTED file=singleplayer-save\.msav\b"
    r".*?UPSTREAM_SP_LOADED source=save map=Glacier size=150x250 wave=1 copper=173\b"
    r".*?UPSTREAM_SP_FRAME unit=\d+ left=73 bottom=20 sprites=1"
)
LIVE_LOAD = (
    r"UPSTREAM_BOOT mode=join.*?UPSTREAM_LIVE_NET_WORLD join=1 map=Glacier\b"
    r".*?UPSTREAM_NETWORK_FRAME unit=\d+ left=73 bottom=20 sprites=1"
)
SAVE = r"UPSTREAM_SP_SAVED path=.*?/singleplayer-save\.msav .*copper=173\b"
KICK_REASON = "Stock Java title handoff"


def create_offline_save(args):
    output = args.output / "stock-offline-fixture"
    server, log = stock_session(args, output)
    try:
        stock_command(
            server, log,
            "js (() => { const r=Vars.state.rules; r.waves=false; "
            "r.defaultTeam.core().items.set(Items.copper,173); return 'STOCK_HANDOFF_FIXTURE'; })()",
            r"\bSTOCK_HANDOFF_FIXTURE\b",
        )
        stock_command(server, log, "save handoff", r"Saved to .*handoff\.msav")
    finally:
        stop(server)
    return output / "config/saves/handoff.msav"


def capture(rpc, output, name):
    png = rpc.screenshot(res_scale=1)
    if sp.az.inspect_png(png)["top_distinct_colors"] < 8:
        raise AssertionError(f"Blank {name} frame")
    (output / f"{name}.png").write_bytes(png)


def replay(args, fixture):
    sd = (args.output / "sdmc").resolve()
    root = sd / "3ds/min3dstry"
    root.mkdir(parents=True)
    save = root / "singleplayer-save.msav"
    shutil.copyfile(fixture, save)
    (root / "server-endpoint.txt").write_text(f"127.0.0.1 {args.port} controls\n", encoding="ascii")
    movie = args.output / "new3ds-handoff.ctm"
    leave_key = sp.KEY_A if args.exit_mode == "kick" else sp.KEY_START
    # Load, quit through pause, join from the title, then load and save the same offline slot.
    keys = (
        (27, sp.KEY_A), (41, sp.KEY_UP), (55, sp.KEY_A), (98, sp.KEY_A),
        (151, sp.KEY_X), (165, sp.KEY_UP), (179, sp.KEY_A), (193, sp.KEY_A),
        (224, sp.KEY_A), (238, sp.KEY_DOWN), (252, sp.KEY_A), (342, leave_key),
        (380, sp.KEY_A), (394, sp.KEY_UP), (408, sp.KEY_A), (422, sp.KEY_A),
        (476, sp.KEY_SELECT), (510, sp.KEY_X), (524, sp.KEY_UP),
        (538, sp.KEY_A), (552, sp.KEY_A), (590, sp.KEY_B),
    )
    write_input_replay(movie, "new3ds", [(start, start + 5, key) for start, key in keys],
                       610, b"Min3DStry title handoff")
    emulator = sp.az.resolve_azahar_bin(args.azahar)
    config, log = sp.az.resolve_azahar_paths(emulator)
    originals = {path: path.read_bytes() if path.is_file() else None for path in (config, log)}
    server, server_log = stock_session(args, args.output / "stock-online")
    try:
        stock_command(
            server, server_log,
            "js (() => { Vars.state.rules.waves=false; Vars.state.rules.waveTimer=false; "
            "return 'STOCK_HANDOFF_ONLINE'; })()",
            r"\bSTOCK_HANDOFF_ONLINE\b",
        )
        config.parent.mkdir(parents=True, exist_ok=True)
        settings = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"}}
        config.write_text(sp.az.patch_qt_config_text((originals[config] or b"").decode(), settings), encoding="utf-8")
        proc, rpc = sp._launch_azahar("new3ds", args.rom, emulator, config, log, movie)
        try:
            before = rf"(?s)UPSTREAM_BOOT mode=title.*?{OFFLINE_LOAD}"
            sp._wait_for_log(log, proc, before, 190)
            capture(rpc, args.output, "offline-before")
            joined = rf"{before}.*?{SAVE}.*?UPSTREAM_TITLE_RETURN.*?{LIVE_LOAD}"
            sp._wait_for_log(log, proc, joined, 235)
            wait_for(server_log, server, r"Min3DStry ARM11 has connected", 30)
            capture(rpc, args.output, "java-online")
            left = rf"{joined}.*?UPSTREAM_LIVE_CONTROLS_LEFT"
            if args.exit_mode == "kick":
                stock_command(
                    server, server_log,
                    'js (() => { const player=Groups.player.find(boolf(p => String(p.name)==="Min3DStry ARM11")); '
                    'if (!player) throw "No handheld player for kick"; '
                    f'player.con.kick("{KICK_REASON}", 0); return "STOCK_HANDOFF_KICK_SENT"; }})()',
                    r"\bSTOCK_HANDOFF_KICK_SENT\b",
                )
                reason = re.escape(KICK_REASON)
                left = (
                    rf"{joined}.*?UPSTREAM_LIVE_CONTROLS_KICK kind=text reason={reason}\b"
                    rf".*?UPSTREAM_LIVE_CONTROLS_LEFT.*?UPSTREAM_LIVE_KICK_NOTICE title=Disconnected\. detail={reason}\b"
                )
                sp._wait_for_log(log, proc, left, 25)
                capture(rpc, args.output, "java-kick-notice")
            returned = rf"{left}.*?UPSTREAM_TITLE_RETURN.*?{OFFLINE_LOAD}"
            sp._wait_for_log(log, proc, returned, 225)
            wait_for(server_log, server, r"Min3DStry ARM11 has disconnected", 30)
            capture(rpc, args.output, "offline-after")
            transcript = sp._wait_for_log(log, proc, rf"{returned}.*?{SAVE}.*?UPSTREAM_TITLE_RETURN.*?UPSTREAM_SP_EXIT\b", 245)
            if len(re.findall(r"UPSTREAM_BOOT mode=title\b", transcript)) != 1:
                raise AssertionError("The title restarted during the handoff")
        finally:
            rpc.close()
            sp._stop_proc(proc, emulator)
            if log.is_file():
                shutil.copyfile(log, args.output / "new3ds-handoff.log")
    finally:
        stop(server)
        for path, original in originals.items():
            if original is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(original)
    return save


def verify_stock_save(args, save):
    server, log = stock_session(args, args.output / "stock-after", save)
    try:
        stock_command(
            server, log,
            "js (() => { const core=Vars.state.rules.defaultTeam.core(); "
            "if (String(Vars.state.map.name())!=='Glacier' || core.items.get(Items.copper)!==173) "
            "throw 'Offline slot changed during multiplayer'; return 'STOCK_HANDOFF_READBACK'; })()",
            r"\bSTOCK_HANDOFF_READBACK\b",
        )
    finally:
        stop(server)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--java", default="java")
    parser.add_argument("--port", type=int, default=16738)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--exit-mode", choices=("start", "kick"), default="start")
    args = parser.parse_args()
    with args.server.open("rb") as source:
        if hashlib.file_digest(source, "sha256").hexdigest() != SERVER_SHA256:
            raise ValueError("Expected the unmodified v160.8 Java server")
    fixture = create_offline_save(args)
    verify_stock_save(args, replay(args, fixture))
    print(f"UPSTREAM_STOCK_TITLE_HANDOFF one_process=ok first_load=ok java_leave=ok local_reload=ok readback=ok exit={args.exit_mode}",
          flush=True)


if __name__ == "__main__":
    main()

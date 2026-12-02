#!/usr/bin/env python3
"""Verify timed stock save writes, backup, and a disabled slot on New 3DS."""

import argparse
import hashlib
from pathlib import Path
import re
import shutil

import verify_upstream_singleplayer as sp
from verify_stock_command_orders import replay
from verify_stock_inventory_transfer import stock_session
from verify_upstream_factory_plans import stock_command
from verify_upstream_live_net import SERVER_SHA256, stop


FIRST = "singleplayer-save.msav"
SECOND = "1.msav"
AUTO = r"UPSTREAM_SP_AUTOSAVED path=.*?/(?P<slot>[^/\s]+\.msav) bytes=[1-9]\d*"
MANUAL = r"UPSTREAM_SP_SAVED path=.*?/1\.msav .*copper=221\b"


def create_fixture(args):
    output = args.output / "stock-fixture"
    server, log = stock_session(args, output)
    try:
        stock_command(
            server, log,
            "js (() => { const r=Vars.state.rules; r.waves=false; r.fog=false; "
            "Core.settings.put('saveinterval',new java.lang.Integer(10)); Core.settings.put('save-1-autosave',false); "
            "Core.settings.put('save-1-name','Glacier Second'); Core.settings.forceSave(); "
            "r.defaultTeam.core().items.set(Items.copper,173); return 'STOCK_AUTOSAVE_FIXTURE'; })()",
            r"\bSTOCK_AUTOSAVE_FIXTURE\b",
        )
        stock_command(server, log, "save first", r"Saved to .*first\.msav")
        stock_command(
            server, log,
            "js (() => { Vars.state.rules.defaultTeam.core().items.set(Items.copper,221); "
            "return 'STOCK_AUTOSAVE_SECOND'; })()",
            r"\bSTOCK_AUTOSAVE_SECOND\b",
        )
        stock_command(server, log, "save second", r"Saved to .*second\.msav")
    finally:
        stop(server)
    return output / "config"


def read_copper(server, log, amount):
    stock_command(
        server, log,
        "js (() => { const core=Vars.state.rules.defaultTeam.core(); "
        f"if (!core || core.items.get(Items.copper)!=={amount}) throw 'Wrong stock autosave state'; "
        "return 'STOCK_AUTOSAVE_READBACK'; })()",
        r"\bSTOCK_AUTOSAVE_READBACK\b",
    )


def read_file(args, file, staging, copper):
    server, log = stock_session(args, staging, file)
    try:
        read_copper(server, log, copper)
    finally:
        stop(server)


def verify(args, fixtures, switching):
    first = fixtures / "saves/first.msav"
    second = fixtures / "saves/second.msav"
    original = first.read_bytes()
    snapshots = args.output / "timed"
    snapshots.mkdir(parents=True)

    def stage(directory):
        shutil.copyfile(fixtures / "settings.bin", directory / "settings.bin")
        if switching:
            saves = directory / "saves"
            saves.mkdir(exist_ok=True)
            shutil.copyfile(second, saves / SECOND)

    def capture(log, proc, rpc, output):
        initial = sp._wait_for_log(log, proc, AUTO, 120)
        if re.search(AUTO, initial)["slot"] != FIRST:
            raise AssertionError("Autosave chose the wrong initial stock slot")
        sd = output / "sdmc/3ds/min3dstry"
        primary = (sd / FIRST).read_bytes()
        backup = (sd / f"{FIRST}-backup.msav").read_bytes()
        if primary == original or backup != original:
            raise AssertionError("The first timed write did not replace the primary and preserve the seed backup")
        (snapshots / "primary.msav").write_bytes(primary)
        (snapshots / "backup.msav").write_bytes(backup)
        (snapshots / "gameplay.png").write_bytes(rpc.screenshot(res_scale=1))
        if switching:
            sp._wait_for_log(log, proc, r"UPSTREAM_PAUSE_MENU load=true picker=saves .*file=1\.msav", 145)
            sp._wait_for_log(log, proc, MANUAL, 130)

    if switching:
        buttons = {43: sp.KEY_X, 52: sp.KEY_UP, 61: sp.KEY_UP, 70: sp.KEY_A,
                   82: sp.KEY_A, 119: sp.KEY_SELECT, 136: sp.KEY_START}
    else:
        buttons = {81: sp.KEY_SELECT, 96: sp.KEY_START}
    replay(args, "new3ds", first, False, taps={}, buttons=buttons,
           button_durations={when: 4 for when in buttons}, movie_seconds=150, prepare_sd=stage,
           verify_input=capture, read_stock=lambda server, log: read_copper(server, log, 173))
    evidence = args.output / "new3ds/offline"
    if switching:
        log = (evidence / "azahar.log").read_text(encoding="utf-8", errors="replace")
        after_load = log.split("UPSTREAM_PAUSE_MENU load=true picker=saves", 1)[1]
        if re.search(AUTO, after_load):
            raise AssertionError("A timed write fired after switching to a disabled save slot")
        read_file(args, evidence / f"sdmc/3ds/min3dstry/saves/{SECOND}", args.output / "second-readback", 221)
    read_file(args, snapshots / "primary.msav", args.output / "timed-primary-readback", 173)
    read_file(args, snapshots / "backup.msav", args.output / "timed-backup-readback", 173)
    print(f"UPSTREAM_STOCK_AUTOSAVE_PASS switching={switching} timer=10 primary=ok backup=ok", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--java", default="java")
    parser.add_argument("--port", type=int, default=16728)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    with args.server.open("rb") as source:
        if hashlib.file_digest(source, "sha256").hexdigest() != SERVER_SHA256:
            raise ValueError("Expected the unmodified v160.8 Java server")
    fixtures = create_fixture(args)
    root = args.output
    for switching in (False, True):
        args.output = root / ("switch-disabled" if switching else "enabled")
        verify(args, fixtures, switching)


if __name__ == "__main__":
    main()

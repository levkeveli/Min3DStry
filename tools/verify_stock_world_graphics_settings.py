#!/usr/bin/env python3
"""Verify stock Effects and Block Status settings in New 3DS Azahar."""

import argparse
import hashlib
from pathlib import Path
import re
import shutil
import time

import verify_upstream_singleplayer as sp
from verify_stock_command_orders import replay
from verify_stock_inventory_transfer import stock_session
from verify_upstream_factory_plans import stock_command
from verify_upstream_live_net import SERVER_SHA256, stop


EFFECT = re.compile(r"UPSTREAM_NETWORK_EFFECTS visible=[1-9]\d* active=[1-9]\d*")
# Stock Building.drawStatus positions for the two size-2 smelters in Glacier.
ALLY = (130, 170)
OPPONENT = (330, 170)
NO_INPUT = (229, 84, 84)


def create_fixture(args):
    output = args.output / "stock-fixture"
    server, log = stock_session(args, output)
    settings = output / "config/settings.bin"
    try:
        stock_command(
            server, log,
            "js (() => { const r=Vars.state.rules; r.waves=false; r.fog=false; "
            "Vars.world.tile(76,23).setBlock(Blocks.siliconSmelter,r.defaultTeam); "
            "Vars.world.tile(86,23).setBlock(Blocks.siliconSmelter,r.waveTeam); "
            "return 'STOCK_GRAPHICS_FIXTURE'; })()",
            r"\bSTOCK_GRAPHICS_FIXTURE\b",
        )
        stock_command(server, log, "save graphics", r"Saved to .*graphics\.msav")
        for status in (True, False):
            stock_command(
                server, log,
                f"js (() => {{ Core.settings.put('blockstatus',{str(status).lower()}); "
                f"Core.settings.put('effects',{str(not status).lower()}); "
                f"Core.settings.forceSave(); return 'STOCK_GRAPHICS_SETTINGS_{status}'; }})()",
                rf"\bSTOCK_GRAPHICS_SETTINGS_{status}\b",
            )
            shutil.copyfile(settings, output / f"status-{status}.bin")
    finally:
        stop(server)
    return output


def capture_status(rpc, output, enabled):
    areas = [tuple((x + dx, y + dy) for dx in (-1, 0, 1) for dy in (-1, 0, 1))
             for x, y in (ALLY, OPPONENT)]
    deadline = time.monotonic() + 12
    while True:
        frame = rpc.screenshot(res_scale=1)
        colors = sp.az.inspect_png(frame, areas[0] + areas[1])["samples"]
        counts = [sum(max(abs(a - b) for a, b in zip(colors[p], NO_INPUT)) <= 6 for p in points)
                  for points in areas]
        if (counts[0] >= 3 if enabled else counts[0] == 0) and counts[1] == 0:
            (output / "status.png").write_bytes(frame)
            return
        if time.monotonic() >= deadline:
            (output / "status-unexpected.png").write_bytes(frame)
            raise AssertionError(f"Stock block status pixels did not match enabled={enabled}: {counts}")
        time.sleep(0.2)


def verify_packets(log, proc, rpc, output, server, server_log, enabled):
    previous = len(log.read_text(encoding="utf-8", errors="replace"))
    command = (
        "js (() => { const p=Groups.player.find(boolf(p => String(p.name)==='Min3DStry ARM11')); "
        "if (!p) throw 'Handheld player not found'; "
        "for (let i=0;i<5;i++) Call.effect(p.con,Fx.explosion,600+i*18,182,0,Packages.arc.graphics.Color.white); "
        "return 'STOCK_GRAPHICS_EFFECT_PACKET'; })()"
    )
    stock_command(server, server_log, command, r"\bSTOCK_GRAPHICS_EFFECT_PACKET\b")
    deadline = time.monotonic() + (12 if enabled else 5)
    while time.monotonic() < deadline:
        visible = EFFECT.search(log.read_text(encoding="utf-8", errors="replace"), previous)
        if visible:
            if not enabled:
                raise AssertionError("A stock server packet drew effects with Effects disabled")
            (output / "effects.png").write_bytes(rpc.screenshot(res_scale=1))
            return
        if proc.poll() is not None:
            raise RuntimeError(f"Azahar exited with code {proc.returncode} during the effect checks")
        time.sleep(0.15)
    if enabled:
        raise AssertionError("The enabled Effects preference did not display stock server particles")


def read_stock(server, log):
    stock_command(
        server, log,
        "js (() => { const a=Vars.world.build(76,23), b=Vars.world.build(86,23); "
        "if (a.block!==Blocks.siliconSmelter || b.block!==Blocks.siliconSmelter || a.team===b.team) "
        "throw 'Stock graphics fixture buildings changed'; return 'STOCK_GRAPHICS_READBACK'; })()",
        r"\bSTOCK_GRAPHICS_READBACK\b",
    )


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--java", default="java")
    parser.add_argument("--port", type=int, default=16733)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    with args.server.open("rb") as source:
        if hashlib.file_digest(source, "sha256").hexdigest() != SERVER_SHA256:
            raise ValueError("Expected the unmodified v160.8 Java server")
    fixtures = create_fixture(args)
    root = args.output
    for live, status in ((False, True), (True, True), (True, False)):
        args.output = root / f"status-{status}-live-{live}"
        server_state = []

        def stage(directory):
            shutil.copyfile(fixtures / f"status-{status}.bin", directory / "settings.bin")

        def capture(log, proc, rpc, output):
            capture_status(rpc, output, status)
            if live:
                verify_packets(log, proc, rpc, output, *server_state, not status)

        # Leave a live session before the shared replay's disconnect deadline.
        buttons = {0: sp.KEY_X, 75: sp.KEY_START} if live else {82: sp.KEY_SELECT, 96: sp.KEY_START}
        replay(args, "new3ds", fixtures / "config/saves/graphics.msav", live, taps={}, buttons=buttons,
               button_durations={when: 5 for when in buttons}, movie_seconds=112,
               read_stock=read_stock, verify_input=capture, prepare_sd=stage,
               prepare_server=lambda server, log: server_state.extend((server, log)))
        print(f"UPSTREAM_STOCK_GRAPHICS_PASS live={live} status={status} effects={not status}", flush=True)


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Verify the native START menu with local gameplay or an unmodified PC server."""

import argparse
import re
import shutil
import time
from pathlib import Path

import verify_upstream_singleplayer as sp
from verify_native_linked_camera import capture
from verify_stock_command_orders import replay as replay_stock_client
from verify_stock_inventory_transfer import stock_session
from verify_upstream_factory_plans import stock_command, write_movie
from verify_upstream_live_net import stop, wait_for
from campaign_settings_fixture import stock_console


def stock_tick(server, log, marker):
    js = (
        "const player=Groups.player.find(p => String(p.name)==='Min3DStry ARM11'); "
        "if(Vars.state.isPaused() || player === null) throw 'Stock match is paused or client left'; "
        f"return '{marker}' + Math.floor(Vars.state.tick);"
    )
    stock_command(server, log, "js (() => {" + js + "})()", marker + r"\d+")
    lines = log.read_text(encoding="utf-8", errors="replace")
    return int(re.search(re.escape(marker) + r"(\d+)", lines).group(1))


def verify_default_stock_save(server, log):
    script = (
        "const core=Vars.state.rules.defaultTeam.core(); "
        "if (Vars.world.width()!==150 || Vars.world.height()!==250 || !core "
        "|| core.tileX()!==81 || core.tileY()!==26 || core.items.get(Items.copper)!==200) "
        "throw 'Stock Glacier changed after the title save round trip'; "
        "return 'STOCK_DEFAULT_STARTUP_SAVE_READBACK';"
    )
    stock_command(server, log, "js (()=>{" + script + "})()", "STOCK_DEFAULT_STARTUP_SAVE_READBACK")


def replay_default_offline(args):
    fixture_server, fixture_log = stock_session(args, args.output / "default-offline-fixture")
    try:
        stock_command(fixture_server, fixture_log, "save default-offline", r"Saved to .*default-offline\.msav")
    finally:
        stop(fixture_server)
    fixture = args.output / "default-offline-fixture/config/saves/default-offline.msav"

    def verify_input(log, proc, rpc, output):
        sp._wait_for_log(log, proc, r"UPSTREAM_BOOT mode=title\b", 10)
        sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_WORLD_PRESENT factor=1\.0", 30)
        capture(rpc, output / "default-world.png")
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_TAB tab=STATUS", 50)
        capture(rpc, output / "default-status.png", (49, 274), 6)
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_TAB tab=BUILD", 25)
        capture(rpc, output / "default-build.png", (350, 245), 6, panel_color=(208, 170, 101))
        sp._wait_for_log(log, proc, r"(?s)tab=BUILD.*?UPSTREAM_NATIVE_TAB tab=WORLD", 25)
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SESSION open=true live=false paused=true", 32)
        capture(rpc, output / "default-session.png", (49, 271), 6)
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SESSION open=false live=false paused=false", 20)

    # Play, Load Game, the staged stock save, all three tabs, resume, then Save and quit.
    # A fresh profile initializes stock content before it can list the saves.
    buttons = {23: sp.KEY_A, 53: sp.KEY_A, 124: sp.KEY_START, 132: sp.KEY_B,
               142: sp.KEY_START, 149: sp.KEY_UP, 156: sp.KEY_A, 163: sp.KEY_RIGHT,
               170: sp.KEY_A, 182: sp.KEY_B}
    taps = {31: (160, 144), 90: (55, 12), 101: (265, 12), 111: (160, 12)}
    replay_stock_client(args, "new3ds", fixture, False, taps=taps, buttons=buttons, movie_seconds=196,
                        native_layout=True, title_startup=True, verify_input=verify_input,
                        offline_ready=r"UPSTREAM_LINKED_WORLD_READY", read_stock=verify_default_stock_save)
    settings = args.output / "new3ds/offline/sdmc/3ds/min3dstry/settings.bin"
    if settings.is_file() and settings.read_bytes() == b"\x00" * 4:
        raise AssertionError("A fresh offline save wrote the zero-entry settings file that stock Arc rejects")
    print("[PASS] New 3DS default offline title, linked tabs, Session, save and exit", flush=True)


def save_stock_fixture(args, name):
    output = args.output / f"{name}-fixture"
    fixture_server, fixture_log = stock_session(args, output)
    try:
        stock_command(fixture_server, fixture_log, f"save {name}", rf"Saved to .*{name}\.msav")
    finally:
        stop(fixture_server)
    return output / "config/saves" / f"{name}.msav"


def replay_named_save(args):
    fixture = save_stock_fixture(args, "native-save-name")
    virtual_sd = args.output / "new3ds/offline/sdmc/3ds/min3dstry"
    seed = fixture.read_bytes()

    def prepare_sd(app):
        (app / "saves").mkdir()
        shutil.copyfile(fixture, app / "saves/0.msav")

    def verify_input(log, proc, rpc, output):
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SAVE_NAME open=true", 100)
        capture(rpc, output / "save-name-keyboard.png", (42, 306), 6)
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_NAMED_SAVE file=1\.msav\b", 65)
        sp._wait_for_log(log, proc, r"(?s)UPSTREAM_NATIVE_NAMED_SAVE file=1\.msav.*?UPSTREAM_SP_SAVED path=.*?/saves/1\.msav", 55)

    buttons = {44: sp.KEY_START, 51: sp.KEY_UP, 58: sp.KEY_UP, 65: sp.KEY_UP,
               72: sp.KEY_A, 84: sp.KEY_B, 92: sp.KEY_A,
               125: sp.KEY_DOWN, 132: sp.KEY_DOWN, 139: sp.KEY_A,
               146: sp.KEY_RIGHT, 153: sp.KEY_A, 164: sp.KEY_B}
    taps = {100: (272, 118), 105: (112, 118), 110: (80, 118), 116: (260, 224)}
    replay_stock_client(args, "new3ds", fixture, False, taps=taps, buttons=buttons, movie_seconds=176,
                        native_layout=True, prepare_sd=prepare_sd, verify_input=verify_input,
                        offline_ready=r"UPSTREAM_LINKED_WORLD_READY", read_stock=verify_default_stock_save)
    saves = virtual_sd / "saves"
    if (virtual_sd / "singleplayer-save.msav").read_bytes() != seed or (saves / "0.msav").read_bytes() != seed:
        raise AssertionError("Creating a new named save changed an existing file")
    if sorted(file.name for file in saves.glob("*.msav") if file.stem.isdecimal()) != ["0.msav", "1.msav"]:
        raise AssertionError("Cancel created an extra stock save slot")
    server, log = stock_session(args, args.output / "named-save-stock", saves / "1.msav")
    try:
        verify_default_stock_save(server, log)
    finally:
        stop(server)

    config = args.output / "name-readback/config"
    config.mkdir(parents=True)
    shutil.copyfile(virtual_sd / "settings.bin", config / "settings.bin")
    stock_console(args.java, args.server, config.parent,
                  'if (String(Packages.arc.Core.settings.getString("save-1-name", "")) !== "ore") throw "Wrong name"; '
                  'return "STOCK_NAMED_SAVE_READBACK";', "STOCK_NAMED_SAVE_READBACK")
    print("[PASS] New 3DS named save, canceled draft, stock settings and independent .msav", flush=True)


def replay_title_address(args, *, native_navigation=False):
    fixture = save_stock_fixture(args, "native-title")

    def verify_join(log, proc, rpc, output):
        if native_navigation:
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_TITLE_MENU options=6 pages=1", 70)
            time.sleep(1)
            title = rpc.screenshot(res_scale=1)
            colors = sp.az.inspect_png(title)
            if colors["bottom_distinct_colors"] < 5 or colors["top_distinct_colors"] > 2:
                raise AssertionError("The title menu must render its controls only on the lower screen")
            (output / "native-title-menu.png").write_bytes(title)
        first = r"UPSTREAM_SERVER_ADDRESS status="
        sp._wait_for_log(log, proc, first + "opened", 110)
        time.sleep(1)
        shot = rpc.screenshot(res_scale=1)
        if sp.az.inspect_png(shot)["bottom_distinct_colors"] < 5:
            raise AssertionError("The native title keyboard did not render on the bottom screen")
        (output / "native-address-keyboard.png").write_bytes(shot)
        trace = sp._wait_for_log(log, proc, first + "confirmed", 135)
        states = re.findall(first + r"(\w+)", trace)
        if states != ["opened", "invalid", "canceled", "opened", "confirmed"]:
            raise AssertionError(f"Unexpected address-entry sequence: {states}")
        if native_navigation:
            actions = re.findall(r"UPSTREAM_NATIVE_TITLE_ACTION row=(\d+) input=(touch|button)", trace)
            if actions != [("0", "button"), ("1", "touch"), ("0", "button"), ("0", "touch")]:
                raise AssertionError(f"The title tap should choose Join even with Campaign focused: {actions}")

    def digit_key(digit):
        return (16 + 32 * ((int(digit) - 1) % 10), 80)

    buttons = {24: sp.KEY_A, 33: sp.KEY_DOWN, 42: sp.KEY_A, 55: sp.KEY_A,
               63: sp.KEY_A, 73: sp.KEY_B, 82: sp.KEY_A, 205: sp.KEY_START,
               213: sp.KEY_UP, 221: sp.KEY_A}
    taps = {91 + index * 4: (240, 188) if key == "." else digit_key(key)
            for index, key in enumerate("127.0.0.1")}
    # Switch to symbols for the colon, then back for the explicit TCP port.
    taps.update({131: (60, 224), 135: (304, 116), 139: (60, 224),
                 170: (260, 224), 229: (240, 125)})
    taps.update({145 + index * 4: digit_key(key) for index, key in enumerate(str(args.port))})
    if native_navigation:
        for timestamp in (33, 42, 82):
            del buttons[timestamp]
        taps.update({42: (160, 91), 82: (160, 66)})
    replay_stock_client(args, "new3ds", fixture, True, taps=taps, buttons=buttons, movie_seconds=248,
                        verify_join=verify_join,
                        verify_input=lambda log, proc, rpc, output: capture(rpc, output / "native-address-joined.png"),
                        native_layout=args.default_layout,
                        prepare_sd=None if args.default_layout else lambda app: (app / "native-view.txt").touch(),
                        read_stock=lambda server, log: stock_tick(server, log, "STOCK_NATIVE_TITLE_JOIN_TICK="),
                        live_ready=r"UPSTREAM_LINKED_WORLD_READY")
    print("[PASS] New 3DS title keyboard rejected empty input, canceled, and joined stock v160.8", flush=True)


def replay_chat(args):
    fixture = save_stock_fixture(args, "native-chat")

    def prepare_server(server, log):
        script = """
            const ChatFilter = Packages.mindustry.net.Administration.ChatFilter;
            Vars.netServer.admins.addChatFilter(new ChatFilter({
                filter: function(player, message) {
                    if (String(player.name) === "Min3DStry ARM11" && String(message) === "a")
                        Log.info("STOCK_NATIVE_CHAT_FILTER accepted=a");
                    return message;
                }
            }));
            Events.on(EventType.PlayerJoin, cons(event => Call.sendMessage("[accent]Stock replay notice")));
            return "STOCK_NATIVE_CHAT_READY";
        """
        stock_command(server, log, "js (() => { " + " ".join(script.splitlines()) + " })()",
                      r"STOCK_NATIVE_CHAT_READY")

    def verify_chat(log, process, rpc, output):
        sp._wait_for_log(log, process, r"UPSTREAM_LIVE_CHAT_RECEIVED source=server chars=[1-9]\d*", 35)
        sp._wait_for_log(log, process, r"UPSTREAM_NATIVE_SESSION open=true live=true paused=false", 85)
        # Allow the movie to open the seeded history row and then enter the Team composer.
        time.sleep(20)
        (output / "native-chat-history.png").write_bytes(rpc.screenshot(res_scale=1))
        time.sleep(24)
        (output / "native-team-keyboard.png").write_bytes(rpc.screenshot(res_scale=1))
        trace = sp._wait_for_log(log, process, r"UPSTREAM_LIVE_CHAT_SENT chars=4\b", 65)
        sends = re.findall(r"UPSTREAM_LIVE_CHAT_SENT chars=(\d+)", trace)
        if sends != ["4"]:
            raise AssertionError(f"Canceled composition must stay local. Observed sends: {sends}")
        sp._wait_for_log(log, process, r"UPSTREAM_LIVE_CHAT_SENT chars=4\b[\s\S]+?"
                         r"UPSTREAM_LIVE_CHAT_RECEIVED source=player\b", 35)

    taps = {62: (160, 91), 71: (160, 117), 86: (160, 66), 94: (160, 92), 101: (16, 152),
            115: (160, 92), 122: (16, 152), 129: (260, 224), 166: (240, 125)}
    buttons = {0: sp.KEY_X, 55: sp.KEY_START, 79: sp.KEY_B, 108: sp.KEY_B, 137: sp.KEY_B,
               145: sp.KEY_START, 152: sp.KEY_UP, 159: sp.KEY_A}
    replay_stock_client(args, "new3ds", fixture, True, taps=taps, buttons=buttons, movie_seconds=185,
                        verify_input=verify_chat, prepare_server=prepare_server,
                        prepare_sd=lambda app: (app / "native-view.txt").touch(),
                        read_stock=lambda server, log: wait_for(log, server, r"STOCK_NATIVE_CHAT_FILTER accepted=a", 12),
                        live_ready=r"UPSTREAM_LINKED_WORLD_READY")
    print("[PASS] New 3DS native Team chat reached the stock server and canceled composition sent nothing", flush=True)


def replay_native_controls(args):
    fixture_server, fixture_log = stock_session(args, args.output / "controls-fixture")
    try:
        stock_command(fixture_server, fixture_log, "save native-controls", r"Saved to .*native-controls\.msav")
    finally:
        stop(fixture_server)
    fixture = args.output / "controls-fixture/config/saves/native-controls.msav"

    def inspect(log, proc, rpc, output):
        enabled = r"UPSTREAM_NATIVE_CONTROLS left_handed=true"
        sp._wait_for_log(log, proc, enabled, 120)
        time.sleep(1.2)
        png = rpc.screenshot(res_scale=1)
        sizes = sp.az.inspect_png(png)
        if (sizes["width"], sizes["height"]) != (400, 480) or sizes["bottom_distinct_colors"] < 5:
            raise AssertionError("The Controls page did not render on the lower screen")
        (output / "native-left-handed-controls.png").write_bytes(png)
        sp._wait_for_log(log, proc, rf"(?s){enabled}.*?UPSTREAM_NATIVE_SESSION open=true live=true", 90)

    def prepare_stock(server, log):
        script = (
            "var faceMotion = {phase: 0, eastX: 0, northY: 0}; "
            "Events.run(Packages.mindustry.game.EventType.Trigger.update, () => { "
            "const p=Groups.player.find(boolf(v=>String(v.name)==='Min3DStry ARM11')); "
            "if (!p || p.dead()) return; "
            "if (faceMotion.phase===0 && p.x>660 && p.x<780 && Math.abs(p.y-208)<8) { "
            "faceMotion.eastX=p.x; faceMotion.phase=1; "
            "} else if (faceMotion.phase===1 && p.y>222 && p.x>=faceMotion.eastX-4) { "
            "faceMotion.northY=p.y; faceMotion.phase=2; "
            "} else if (faceMotion.phase===2) { "
            "faceMotion.northY=Math.max(faceMotion.northY,p.y); "
            "if (p.y<faceMotion.northY-14) faceMotion.phase=3; "
            "} }); 'STOCK_LEFT_HANDED_RECORDING';"
        )
        stock_command(server, log, "js " + script, "STOCK_LEFT_HANDED_RECORDING")

    def read_stock(server, log):
        script = (
            "if (faceMotion.phase!==3) throw 'Expected east, north and south: '+JSON.stringify(faceMotion); "
            "return 'STOCK_LEFT_HANDED_MOVEMENT east=true north=true south=true';"
        )
        stock_command(server, log, "js (()=>{" + script + "})()",
                      "STOCK_LEFT_HANDED_MOVEMENT east=true north=true south=true")

    buttons = {0: sp.KEY_X, 55: sp.KEY_START, 71: sp.KEY_A, 79: sp.KEY_B, 86: sp.KEY_B,
               94: sp.KEY_A, 102: sp.KEY_X, 110: sp.KEY_B, 122: sp.KEY_START, 129: sp.KEY_UP, 136: sp.KEY_A}
    taps = {63: (280, 225), 67: (160, 60), 143: (240, 125)}
    replay_stock_client(args, "new3ds", fixture, True, taps=taps, buttons=buttons, movie_seconds=162,
                        button_durations={94: 0.45, 102: 0.45, 110: 0.45},
                        verify_input=inspect, prepare_server=prepare_stock, read_stock=read_stock,
                        prepare_sd=lambda app: (app / "native-view.txt").touch(),
                        live_ready=r"UPSTREAM_LINKED_WORLD_READY")
    print("UPSTREAM_NATIVE_CONTROLS_REPLAY model=new3ds preset=left-handed movement=stock menu=stock", flush=True)


def replay_world_processor_name(args):
    fixture_server, fixture_log = stock_session(args, args.output / "processor-fixture")
    setup = (
        "const rules=Vars.state.rules, team=rules.defaultTeam; "
        "rules.waves=false; rules.fog=false; rules.allowEditWorldProcessors=true; "
        "const t=Vars.world.tile(84,25); t.setBlock(Blocks.worldProcessor,team); "
        "t.build.configured(null, new Packages.java.lang.String('Gate')); "
        "if(String(t.build.tag)!=='Gate' || !team.core()) throw 'Invalid processor fixture'; "
        "return 'STOCK_WORLD_PROCESSOR_NAME_FIXTURE';"
    )
    try:
        stock_command(fixture_server, fixture_log, "js (()=>{" + setup + "})()", "STOCK_WORLD_PROCESSOR_NAME_FIXTURE")
        stock_command(fixture_server, fixture_log, "save processor-name", r"Saved to .*processor-name\.msav")
    finally:
        stop(fixture_server)
    fixture = args.output / "processor-fixture/config/saves/processor-name.msav"

    def prepare(server, log):
        script = (
            "var namedProcessor=Vars.world.build(84,25), originalSource=String(namedProcessor.code), nameChanges=0; "
            "Events.on(Packages.mindustry.game.EventType.ConfigEvent, cons(e=>{"
            " if(e.tile===namedProcessor && e.player!==null) nameChanges++; })); "
            "'STOCK_WORLD_PROCESSOR_RECORDING';"
        )
        stock_command(server, log, "js " + script, "STOCK_WORLD_PROCESSOR_RECORDING")

    def read_stock(server, log):
        marker = "STOCK_WORLD_PROCESSOR_RENAMED gateq=confirmed program=preserved count=1"
        script = (
            "if(String(namedProcessor.tag)!=='Gateq' || String(namedProcessor.code)!==originalSource || nameChanges!==1) "
            "throw 'Unexpected processor name, source or packet count: '+String(namedProcessor.tag)+' '+nameChanges; "
            f"return '{marker}';"
        )
        stock_command(server, log, "js (()=>{" + script + "})()", marker)

    def inspect(log, proc, rpc, output):
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_WORLD_PROCESSOR_NAME_EDIT x=84 y=25", 120)
        time.sleep(1.2)
        png = rpc.screenshot(res_scale=1)
        if sp.az.inspect_png(png)["bottom_distinct_colors"] < 5:
            raise AssertionError("The processor name keyboard did not draw on the bottom screen")
        (output / "world-processor-name-keyboard.png").write_bytes(png)
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_WORLD_PROCESSOR_NAME x=84 y=25", 100)

    buttons = {0: sp.KEY_X, 64: sp.KEY_X, 72: sp.KEY_RIGHT, 88: sp.KEY_RIGHT,
               112: sp.KEY_B, 120: sp.KEY_A, 144: sp.KEY_B, 152: sp.KEY_B, 160: sp.KEY_B,
               170: sp.KEY_START, 177: sp.KEY_UP, 184: sp.KEY_A}
    taps = {55: (208, 136), 80: (160, 139), 96: (160, 86), 104: (10, 108),
            128: (10, 108), 136: (260, 222), 191: (240, 125)}
    replay_stock_client(args, "new3ds", fixture, True, taps=taps, buttons=buttons, movie_seconds=211,
                        verify_input=inspect, prepare_server=prepare, read_stock=read_stock,
                        prepare_sd=lambda app: (app / "native-view.txt").touch(),
                        live_ready=r"UPSTREAM_LINKED_WORLD_READY")
    print("UPSTREAM_NATIVE_WORLD_PROCESSOR_NAME_REPLAY model=new3ds packets=1 canceled=local source=preserved", flush=True)


def replay_players(args):
    fixture = save_stock_fixture(args, "native-players")
    backend = None

    def prepare_server(server, log):
        nonlocal backend
        backend = server, log
        script = """
            const NetConnection = Packages.mindustry.net.NetConnection, team = Vars.state.rules.defaultTeam;
            function addPeer(name, address) {
                const peer = Packages.mindustry.gen.Player.create();
                const connection = new JavaAdapter(NetConnection, {send: function(){}, close: function(){}}, address);
                connection.uuid = name;
                connection.usid = name + "-usid";
                connection.player = peer;
                peer.con = connection;
                peer.name = name;
                peer.team(team);
                peer.add();
            }
            addPeer("Fixture peer", "127.0.0.2");
            addPeer("Fixture witness", "127.0.0.3");
            Events.on(EventType.AdminRequestEvent, cons(event => {
                if (String(event.player.name) === "Min3DStry ARM11" && String(event.other.name) === "Fixture peer")
                    Log.info("STOCK_NATIVE_PLAYER_ADMIN " + event.action.name());
            }));
            return "STOCK_NATIVE_PLAYERS_READY";
        """
        stock_command(server, log, "js (() => { " + " ".join(script.splitlines()) + " })()",
                      r"STOCK_NATIVE_PLAYERS_READY")

    def verify_input(log, proc, rpc, output):
        server, server_log = backend
        first = r"UPSTREAM_NATIVE_PLAYER_VOTE_REASON"
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SESSION open=true live=true", 75)
        # Capture the sorted roster and the selected peer before opening the vote editor.
        time.sleep(9)
        (output / "native-players-roster.png").write_bytes(rpc.screenshot(res_scale=1))
        time.sleep(8)
        (output / "native-players-actions.png").write_bytes(rpc.screenshot(res_scale=1))
        sp._wait_for_log(log, proc, first, 40)
        sp._wait_for_log(log, proc, rf"(?s){first}.*?UPSTREAM_NATIVE_SESSION open=false", 40)
        stock_command(server, server_log,
            'js (() => { const p=Groups.player.find(boolf(v=>String(v.name)==="Min3DStry ARM11")); '
            'Vars.netServer.admins.adminPlayer(p.uuid(),p.usid()); p.admin=true; return "STOCK_NATIVE_PLAYER_GRANTED"; })()',
            r"STOCK_NATIVE_PLAYER_GRANTED")
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_PLAYER_TRACE_OPEN", 80)
        time.sleep(1)
        (output / "native-players-trace.png").write_bytes(rpc.screenshot(res_scale=1))
        wait_for(server_log, server, r"STOCK_NATIVE_PLAYER_ADMIN kick", 65)
        trace = log.read_text(encoding="utf-8", errors="replace")
        if trace.count("UPSTREAM_NATIVE_PLAYER_CONFIRM action=KICK") != 2:
            raise AssertionError("Kick must offer a prompt on both the canceled and confirmed attempts")

    def verify_server(server, log):
        trace = log.read_text(encoding="utf-8", errors="replace")
        if re.findall(r"STOCK_NATIVE_PLAYER_ADMIN (\w+)", trace) != ["trace", "kick"]:
            raise AssertionError("Only the stock trace and the confirmed kick should reach the server")
        if "/votekick" in trace:
            raise AssertionError("The canceled vote reason must not reach the server")

    # Stock spawns the fixture peers, so "View player" precedes moderation actions.
    taps = {62: (160, 117), 70: (160, 92), 77: (160, 118), 132: (160, 117),
            140: (160, 92), 148: (160, 169), 166: (160, 118), 182: (160, 118),
            189: (242, 125), 239: (242, 125)}
    buttons = {0: sp.KEY_X, 55: sp.KEY_START, 84: sp.KEY_B, 91: sp.KEY_B, 98: sp.KEY_B,
               105: sp.KEY_B, 125: sp.KEY_START, 158: sp.KEY_B, 174: sp.KEY_B, 196: sp.KEY_B,
               203: sp.KEY_B, 210: sp.KEY_B, 218: sp.KEY_START, 225: sp.KEY_UP, 232: sp.KEY_A}
    replay_stock_client(args, "new3ds", fixture, True, taps=taps, buttons=buttons, movie_seconds=252,
                        verify_input=verify_input, prepare_server=prepare_server, read_stock=verify_server,
                        prepare_sd=lambda app: (app / "native-view.txt").touch(),
                        live_ready=r"UPSTREAM_LINKED_WORLD_READY")
    print("[PASS] New 3DS Players requested stock trace, confirmed one kick and kept canceled input local", flush=True)


def replay(args):
    output = args.output.resolve()
    sd = output / "sdmc"
    sp.stage_direct_startup(sd)
    app = sd / "3ds/min3dstry"
    (app / "native-view.txt").touch()
    live = args.server is not None
    buttons = {55: sp.KEY_START, 86: sp.KEY_B, 95: sp.KEY_START, 103: sp.KEY_UP,
               110: sp.KEY_A, 118: sp.KEY_A, 127: sp.KEY_A, 134: sp.KEY_RIGHT, 141: sp.KEY_A}
    taps = {66: (160, 112) if live else (160, 86)}
    durations = {}
    if live:
        (app / "server-endpoint.txt").write_text(f"127.0.0.1 {args.port}\n", encoding="ascii")
        buttons.update({0: sp.KEY_X, 76: sp.KEY_B})
        durations[0] = 22
    movie = output / "native-session.ctm"
    write_movie(movie, "new3ds", live=live, seconds=154, taps=taps, buttons=buttons, button_durations=durations)

    azahar = sp.az.resolve_azahar_bin(args.azahar)
    if args.portable_profile:
        config = args.portable_profile / "config/qt-config.ini"
        log = args.portable_profile / "log/azahar_log.txt"
    else:
        config, log = sp.az.resolve_azahar_paths(azahar)
    original = {path: path.read_bytes() if path.is_file() else None for path in (config, log)}
    server = proc = rpc = None
    try:
        config.parent.mkdir(parents=True, exist_ok=True)
        storage = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"}}
        config.write_text(sp.az.patch_qt_config_text((original[config] or b"").decode("utf-8"), storage),
                          encoding="utf-8")
        if live:
            server, server_log = stock_session(args, output / "stock-server")
        proc, rpc = sp._launch_azahar("new3ds", args.rom, azahar, config, log, movie)
        sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_WORLD_READY", 130)
        if live:
            wait_for(server_log, server, r"Min3DStry ARM11 has connected", 30)
            opened = r"UPSTREAM_NATIVE_SESSION open=true live=true paused=false"
        else:
            opened = r"UPSTREAM_NATIVE_SESSION open=true live=false paused=true"
        sp._wait_for_log(log, proc, opened, 85)
        capture(rpc, output / "session.png", (49, 271), 6)
        if live:
            first = stock_tick(server, server_log, "STOCK_START_MENU_FIRST_TICK=")
            time.sleep(12)
            following = stock_tick(server, server_log, "STOCK_START_MENU_SECOND_TICK=")
            if following <= first:
                raise AssertionError(f"Stock server did not advance while Session was open: {first} -> {following}")
            if re.search(r"UPSTREAM_NATIVE_SESSION open=false", log.read_text(encoding="utf-8", errors="replace")):
                raise AssertionError("Session closed before the stock tick samples")
        else:
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SESSION saved=true", 38)
        closed = rf"UPSTREAM_NATIVE_SESSION open=false live={str(live).lower()} paused=false"
        sp._wait_for_log(log, proc, closed, 50)
        marker = r"UPSTREAM_LIVE_CONTROLS_LEFT" if live else r"UPSTREAM_SP_EXIT\b"
        transcript = sp._wait_for_log(log, proc, marker, 90)
        if len(re.findall(opened, transcript)) != 2:
            raise AssertionError("Expected one visible resume before opening Session again to exit")
        print(f"UPSTREAM_NATIVE_SESSION_REPLAY live={str(live).lower()} "
              "open=verified closed=verified cancel=kept_session exit=confirmed", flush=True)
    finally:
        if rpc is not None:
            rpc.close()
        if proc is not None:
            sp._stop_proc(proc, azahar)
            if log.is_file():
                shutil.copyfile(log, output / "azahar.log")
        if server is not None:
            stop(server)
        for path, data in original.items():
            if data is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(data)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--server", type=Path, help="Use an unmodified stock PC server")
    parser.add_argument("--java", default="java")
    parser.add_argument("--port", type=int, default=16675)
    parser.add_argument("--azahar")
    parser.add_argument("--portable-profile", type=Path)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--native-chat", action="store_true", help="Exercise history and Team composition with stock PC")
    mode.add_argument("--native-default-offline", action="store_true",
                      help="Load a stock save from the ordinary marker-free title and use the native tabs")
    mode.add_argument("--native-named-save", action="store_true",
                      help="Create and reopen a named save after canceling the first keyboard draft")
    mode.add_argument("--native-title-address", action="store_true", help="Enter a stock server from the title keyboard")
    mode.add_argument("--native-title-navigation", action="store_true",
                      help="Use the lower-screen titles and keyboard to join a stock server")
    mode.add_argument("--native-controls", action="store_true", help="Verify the left-handed preset with stock PC")
    mode.add_argument("--world-processor-name", action="store_true", help="Rename a privileged stock world processor")
    parser.add_argument("--default-layout", action="store_true",
                        help="Verify ordinary native title startup with neither layout marker")
    mode.add_argument("--native-players", action="store_true", help="Use the stock Players roster and moderation")
    args = parser.parse_args()
    if args.default_layout and not args.native_title_navigation:
        parser.error("--default-layout requires --native-title-navigation")
    if args.server:
        args.server = args.server.resolve()
    if (args.native_named_save or args.native_chat or args.native_title_address or args.native_title_navigation
            or args.native_default_offline or args.native_controls or args.world_processor_name or args.native_players) and not args.server:
        parser.error("The stock fixture and cross-play replays require --server")
    if args.native_default_offline:
        replay_default_offline(args)
    elif args.native_named_save:
        replay_named_save(args)
    elif args.native_chat:
        replay_chat(args)
    elif args.native_title_address or args.native_title_navigation:
        replay_title_address(args, native_navigation=args.native_title_navigation)
    elif args.native_players:
        replay_players(args)
    elif args.native_controls:
        args.output.mkdir(parents=True, exist_ok=True)
        replay_native_controls(args)
    elif args.world_processor_name:
        args.output.mkdir(parents=True, exist_ok=True)
        replay_world_processor_name(args)
    else:
        replay(args)


if __name__ == "__main__":
    main()

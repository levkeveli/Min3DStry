#!/usr/bin/env python3
"""Exercise the unmodified stock server's queue replacement on pause and resume."""

import argparse
from pathlib import Path
import re
import shutil
from tempfile import TemporaryDirectory
import time

from verify_native_linked_camera import capture
from verify_stock_inventory_transfer import stock_session
from verify_upstream_factory_plans import start_server, stock_command, write_movie
from verify_upstream_live_net import stop, wait_for
import verify_upstream_singleplayer as sp

STOCK_CHECK = """const team=Vars.state.rules.defaultTeam, core=team.core();
const unit=UnitTypes.gamma.create(team), actor=Packages.mindustry.gen.Player.create();
unit.set(core.x+32,core.y); unit.add(); actor.team(team); actor.unit(unit);
const conn=new JavaAdapter(Packages.mindustry.net.NetConnection,{send:function(){},close:function(){}},'127.0.0.1');
actor.con=conn; conn.player=actor;
const x=core.tileX()+5, y=core.tileY(), tile=Vars.world.tile(x,y);
tile.setBlock(Blocks.air); tile.setFloor(Blocks.stone);
const pending=new Packages.arc.struct.Queue();
pending.addLast(new Packages.mindustry.entities.units.BuildPlan(x,y,0,Blocks.conveyor));
function deliver(id,building){
  Packages.mindustry.core.NetServer.clientSnapshot(actor,id,unit.id,false,unit.x,unit.y,
    unit.x,unit.y,0,0,0,0,null,false,false,false,building,Blocks.conveyor,0,pending,
    unit.x,unit.y,400,240);
}
deliver(1,true);
if(!unit.updateBuilding || unit.plans.size!==1) throw new Error('Stock live queue was not accepted');
deliver(2,false);
if(unit.updateBuilding || unit.plans.size!==1 || unit.plans.first().x!==x) throw new Error('Paused queue was discarded');
deliver(3,true);
if(!unit.updateBuilding || unit.plans.size!==1 || unit.plans.first().x!==x) throw new Error('Queue did not resume');
unit.remove();
return 'STOCK_PAUSED_QUEUE_RETAINED';"""


LIVE_SETUP = """
const rules=Vars.state.rules, core=rules.defaultTeam.core();
rules.waves=false; rules.infiniteResources=false;
core.items.set(Items.copper,500);
for(let x=core.tileX()+3;x<=core.tileX()+8;x++){
    for(let y=core.tileY()-3;y<=core.tileY()+3;y++){
        const tile=Vars.world.tile(x,y);
        tile.setBlock(Blocks.air); tile.setFloor(Blocks.stone); tile.setOverlay(Blocks.air);
    }
}
return 'STOCK_LIVE_QUEUE_FIXTURE_READY';
"""

REBUILD_SETUP = """
const rules=Vars.state.rules, team=rules.defaultTeam;
rules.ghostBlocks=true; rules.derelictRepair=true;
const items=team.core().items;
items.set(Items.copper,500); items.set(Items.lead,500);
if(items.get(Items.copper)!==500 || items.get(Items.lead)!==500)
    throw 'Stock rebuild fixture is missing copper or lead';
const sorter=Vars.world.tile(85,25);
sorter.setBlock(Blocks.sorter,team,0);
sorter.build.configureAny(Items.lead);
sorter.build.killed();
Vars.world.tile(87,27).setBlock(Blocks.conveyor,Team.derelict,2);
const ghosts=team.data().plans;
let found=false;
for(let i=0;i<ghosts.size;i++){
    const plan=ghosts.get(i);
    if(plan.x===85 && plan.y===25 && !plan.removed) found=true;
}
if(!found) throw 'Stock destruction did not create a ghost';
return 'STOCK_LIVE_REBUILD_FIXTURE_READY';
"""


REMOVE_FIXTURE = ((85, 26), (86, 26), (86, 27))


def configure_remove_fixture(server, log):
    setup = "const team=Vars.state.rules.defaultTeam; "
    for x, y in REMOVE_FIXTURE:
        setup += f"Vars.world.tile({x},{y}).setBlock(Blocks.conveyor, team, 0); "
    marker = "STOCK_REMOVE_FIXTURE_READY"
    stock_command(server, log, "js (() => {" + setup + f"return '{marker}';" + "})()", marker)


def check_conveyor_tiles(server, stock_log, *, conveyors, air, marker):
    checks = []
    for block, tiles in (("conveyor", conveyors), ("air", air)):
        for x, y in tiles:
            checks.append(f"if(Vars.world.tile({x},{y}).block()!==Blocks.{block}) "
                          f"throw 'Expected {block} at {x},{y}';")
    checks.append(f"return '{marker}';")
    stock_command(server, stock_log, "js (() => {" + " ".join(checks) + "})()", marker)


def verify_remove(proc, rpc, log, server, stock_log, output):
    draft = r"UPSTREAM_NATIVE_DRAFT capture=REMOVE.*?UPSTREAM_NATIVE_DRAFT release=staged"
    sp._wait_for_log(log, proc, r"(?s)" + draft, 110)
    capture(rpc, output / "remove-staged.png", (212, 460), 12)
    check_conveyor_tiles(server, stock_log, conveyors=REMOVE_FIXTURE[0:],
                         air=REMOVE_FIXTURE[:0], marker="STOCK_REMOVE_FIRST_RELEASE_STAGED")
    staged = sp._wait_for_log(log, proc, r"(?s)" + draft + r".*?" + draft, 75)
    if "UPSTREAM_NATIVE_DRAFT submit=REMOVE" in staged or "UPSTREAM_TOUCH_PLAN block=break" in staged:
        raise AssertionError("Releasing or canceling the first removal submitted a plan")
    check_conveyor_tiles(server, stock_log, conveyors=REMOVE_FIXTURE[0:],
                         air=REMOVE_FIXTURE[:0], marker="STOCK_REMOVE_DRAG_RELEASE_STAGED")
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_DRAFT submit=REMOVE plans=2", 45)
    time.sleep(4)
    check_conveyor_tiles(server, stock_log, conveyors=REMOVE_FIXTURE[2:],
                         air=REMOVE_FIXTURE[:2], marker="STOCK_REMOVE_TOUCH_CONFIRMED")
    confirmed = sp._wait_for_log(log, proc,
        r"(?s)submit=REMOVE plans=2.*?UPSTREAM_LINKED_WORLD_CURSOR x=86 y=27 factor=1\.0"
        r".*?submit=REMOVE plans=1", 72)
    submitted = re.findall(r"UPSTREAM_TOUCH_PLAN block=break x=(\d+) y=(\d+)", confirmed)
    if sorted((int(x), int(y)) for x, y in submitted) != sorted(REMOVE_FIXTURE):
        raise AssertionError(f"Removal reached the wrong stock coordinates: {submitted}")
    time.sleep(4)
    check_conveyor_tiles(server, stock_log, conveyors=REMOVE_FIXTURE[3:],
                         air=REMOVE_FIXTURE[:3], marker="STOCK_REMOVE_BUTTON_CONFIRMED")
    print("STOCK_REMOVE_REPLAY preview=staged cancel=preserved touch=2 button=1", flush=True)


def verify_line(proc, rpc, log, server, stock_log, output):
    touch_tiles = ((84, 27), (85, 27), (86, 27), (87, 27))
    button_tiles = ((87, 25), (87, 26))
    draft = r"UPSTREAM_NATIVE_DRAFT capture=LINE.*?UPSTREAM_NATIVE_DRAFT release=staged"
    sp._wait_for_log(log, proc, r"(?s)" + draft, 130)
    capture(rpc, output / "live-line-staged.png", (212, 460), 12)
    check_conveyor_tiles(server, stock_log, conveyors=(), air=touch_tiles + button_tiles,
                         marker="STOCK_LINE_FIRST_RELEASE_STAGED")
    staged = sp._wait_for_log(log, proc, r"(?s)" + draft + r".*?" + draft, 75)
    if "UPSTREAM_NATIVE_DRAFT submit=LINE" in staged or "UPSTREAM_TOUCH_PLAN block=conveyor" in staged:
        raise AssertionError("Releasing or canceling the first line submitted a plan")
    check_conveyor_tiles(server, stock_log, conveyors=(), air=touch_tiles + button_tiles,
                         marker="STOCK_LINE_SECOND_RELEASE_STAGED")
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_DRAFT submit=LINE plans=4", 45)
    time.sleep(4)
    check_conveyor_tiles(server, stock_log, conveyors=touch_tiles, air=button_tiles,
                         marker="STOCK_LINE_TOUCH_CONFIRMED")
    confirmed = sp._wait_for_log(log, proc,
        r"(?s)submit=LINE plans=4.*?UPSTREAM_LINKED_WORLD_CURSOR x=87 y=26 factor=1\.0"
        r".*?UPSTREAM_LINKED_WORLD_CURSOR x=87 y=25 factor=1\.0.*?submit=LINE plans=2", 76)
    submitted = re.findall(r"UPSTREAM_TOUCH_PLAN block=conveyor x=(\d+) y=(\d+)", confirmed)
    if sorted((int(x), int(y)) for x, y in submitted) != sorted(touch_tiles + button_tiles):
        raise AssertionError(f"Placement reached the wrong stock coordinates: {submitted}")
    time.sleep(4)
    check_conveyor_tiles(server, stock_log, conveyors=touch_tiles + button_tiles, air=(),
                         marker="STOCK_LINE_BUTTON_CONFIRMED")
    print("STOCK_LINE_REPLAY preview=staged cancel=preserved touch=4 button=2", flush=True)


SHAPE_SINGLES = ((84, 29), (85, 29))
SHAPE_RECTANGLE = ((84, 25), (84, 26), (85, 25), (85, 26))


def stock_diagonal_tiles(server, log):
    # Ask the pinned game for the path on this exact empty stock world.
    marker = "STOCK_DIAGONAL_PATH"
    command = ("js (() => { const path=Packages.mindustry.input.Placement.pathfindLine("
               "Blocks.conveyor.conveyorPlacement,87,24,89,26); "
               "const tiles=[]; for(let i=0;i<path.size;i++) tiles.push(path.get(i).x+','+path.get(i).y); "
               f"return '{marker} ' + tiles.join(';'); " + "})()")
    pattern = marker + r" ((?:\d+,\d+;)*\d+,\d+)"
    stock_command(server, log, command, pattern)
    route = re.search(pattern, log.read_text(encoding="utf-8"))
    tiles = tuple(tuple(map(int, position.split(","))) for position in route[1].split(";"))
    if len(tiles) < 3 or tiles[0] != (87, 24) or tiles[-1] != (89, 26):
        raise AssertionError(f"Unexpected stock diagonal path {tiles}")
    return tiles


def verify_build_shapes(proc, rpc, log, server, stock_log, output, diagonal):
    singles = (r"(?s)UPSTREAM_TOUCH_PLAN block=conveyor x=84 y=29 rotation=1"
               r".*?submit=SINGLE plans=1.*?UPSTREAM_TOUCH_PLAN block=conveyor x=85 y=29 rotation=0"
               r".*?submit=SINGLE plans=1")
    history = sp._wait_for_log(log, proc, singles, 155)
    if history.count("UPSTREAM_NATIVE_RECIPE name=conveyor staged=false") != 1:
        raise AssertionError("Repeated placement selected the conveyor again")
    time.sleep(4)
    command = ("js (() => { const east=Vars.world.build(85,29), north=Vars.world.build(84,29); "
               "if(east===null || east.block!==Blocks.conveyor || east.rotation!==0 "
               "|| north===null || north.block!==Blocks.conveyor || north.rotation!==1) "
               "throw 'Stock conveyor rotations changed'; return 'STOCK_SHAPES_ROTATION_CONFIRMED'; })()")
    stock_command(server, stock_log, command, "STOCK_SHAPES_ROTATION_CONFIRMED")

    placed = SHAPE_SINGLES
    for tool, tiles, screenshot in (("AREA", SHAPE_RECTANGLE, "live-area-staged.png"),
                                     ("DIAGONAL", diagonal, "live-diagonal-staged.png")):
        draft = rf"(?s)UPSTREAM_NATIVE_DRAFT capture={tool}.*?UPSTREAM_NATIVE_DRAFT release=staged"
        sp._wait_for_log(log, proc, draft, 85)
        capture(rpc, output / screenshot, (212, 460), 12)
        check_conveyor_tiles(server, stock_log, conveyors=placed, air=tiles,
                             marker=f"STOCK_SHAPES_{tool}_STAGED")
        submitted = sp._wait_for_log(log, proc, draft + rf".*?submit={tool} plans={len(tiles)}\b", 45)
        plans = re.findall(r"UPSTREAM_TOUCH_PLAN block=conveyor x=(\d+) y=(\d+)", submitted)
        expected = placed + tiles
        if sorted((int(x), int(y)) for x, y in plans) != sorted(expected):
            raise AssertionError(f"{tool} submitted different stock coordinates: {plans}")
        time.sleep(4)
        check_conveyor_tiles(server, stock_log, conveyors=expected, air=(),
                             marker=f"STOCK_SHAPES_{tool}_CONFIRMED")
        placed = expected
    print("STOCK_BUILD_SHAPES_REPLAY repeat=retained rotations=stock area=4 diagonal=pinned-route", flush=True)


def verify_draft_across_tabs(proc, rpc, log, server, stock_log, output):
    targets = ((84, 26), (85, 26), (86, 26))
    draft = (r"(?s)UPSTREAM_NATIVE_DRAFT capture=LINE.*?UPSTREAM_NATIVE_DRAFT zoom=blocked"
             r".*?UPSTREAM_NATIVE_DRAFT release=staged")
    sp._wait_for_log(log, proc, draft, 132)
    capture(rpc, output / "line-before-tabs.png", (212, 460), 12)
    zoom = r"UPSTREAM_LINKED_WORLD_ZOOM factor="
    returned = sp._wait_for_log(log, proc, draft + r".*?UPSTREAM_NATIVE_TAB tab=STATUS.*?"
        + zoom + r"0\.5 span=40\.0x24\.0.*?UPSTREAM_NATIVE_TAB tab=BUILD.*?"
        + zoom + r"1\.0 span=20\.0x12\.0.*?UPSTREAM_NATIVE_TAB tab=STATUS"
        + r".*?UPSTREAM_NATIVE_TAB tab=WORLD", 135)
    if re.findall(r"UPSTREAM_NATIVE_TAB tab=(STATUS|WORLD|BUILD)", returned) != [
            "BUILD", "WORLD", "STATUS", "BUILD", "STATUS", "WORLD"]:
        raise AssertionError("The zoom chords or return changed the expected tab sequence")
    if re.search(r"UPSTREAM_(?:TOUCH_PLAN|NATIVE_DRAFT submit|LINKED_MAP open=true)", returned):
        raise AssertionError("Navigation or a zoom chord submitted the draft or opened the map")
    if re.findall(zoom + r"(\d+\.\d+)", returned) != ["0.5", "1.0"]:
        raise AssertionError("A blocked chord zoomed during the stroke or after stylus release")
    if returned.count("UPSTREAM_NATIVE_DRAFT capture=LINE") != 1:
        raise AssertionError("The held stylus restarted the draft or tab navigation replaced it")
    # The tab event can arrive before the next presented World frame.
    capture(rpc, output / "line-after-tabs.png", (154, 246), 12, panel_color=(208, 170, 101))
    check_conveyor_tiles(server, stock_log, conveyors=(), air=targets, marker="STOCK_DRAFT_TABS_UNCOMMITTED")
    submitted = sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_DRAFT submit=LINE plans=3", 40)
    positions = re.findall(r"UPSTREAM_TOUCH_PLAN block=conveyor x=(\d+) y=(\d+)", submitted)
    if [(int(x), int(y)) for x, y in positions] != list(targets):
        raise AssertionError(f"Tab navigation or zoom moved the original endpoints: {positions}")
    time.sleep(4)
    check_conveyor_tiles(server, stock_log, conveyors=targets, air=(), marker="STOCK_DRAFT_TABS_CONFIRMED")
    print("STOCK_DRAFT_TAB_REPLAY tabs=all zoom=0.5,1 drag_chord=consumed draft=same submit=explicit-only", flush=True)


def assert_paused_snapshot(server, log, x, y, expected, marker):
    check = f"""
        const player=Groups.player.find(p => String(p.name)==='Min3DStry ARM11');
        const unit=player === null ? null : player.unit();
        if(unit === null || unit.updateBuilding || unit.plans.size !== {expected})
            throw 'Unexpected stock builder state: ' + (unit === null ? 'missing' :
                unit.updateBuilding + ' / ' + unit.plans.size);
        if({expected} && (unit.plans.first().block !== Blocks.conveyor ||
                unit.plans.first().x !== {x} || unit.plans.first().y !== {y}))
            throw 'Unexpected stock pending plan';
        if(Vars.world.tile({x},{y}).block() !== Blocks.air) throw 'Paused builder edited the stock world';
        return '{marker}';
    """
    stock_command(server, log, 'js (() => {' + ' '.join(check.splitlines()) + '})()', marker)


def verify_rebuild(proc, rpc, log, server, stock_log, output):
    sp._wait_for_log(log, proc,
                     r"(?s)UPSTREAM_NATIVE_DRAFT capture=REBUILD.*?UPSTREAM_NATIVE_DRAFT release=staged", 110)
    capture(rpc, output / "live-rebuild-staged.png", (212, 460), 12)
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_DRAFT submit=REBUILD plans=2", 45)
    time.sleep(6)
    check = """
        const team=Vars.state.rules.defaultTeam;
        const sorter=Vars.world.build(85,25), rebuilt=Vars.world.build(87,27);
        if(sorter === null || sorter.block !== Blocks.sorter || sorter.team !== team ||
            sorter.config() !== Items.lead || rebuilt === null ||
            rebuilt.block !== Blocks.conveyor || rebuilt.team !== team || rebuilt.rotation !== 2)
            throw 'Stock world did not rebuild the sorter and repair the derelict conveyor';
        return 'STOCK_LIVE_REBUILD_AND_REPAIR_COMPLETE';
    """
    stock_command(server, stock_log, "js (() => {" + " ".join(check.splitlines()) + "})()",
                  "STOCK_LIVE_REBUILD_AND_REPAIR_COMPLETE")
    print("STOCK_LIVE_REBUILD_AND_REPAIR_COMPLETE", flush=True)


def verify_live_disconnect(log, proc, stock_log, server):
    sp._wait_for_log(log, proc, r"UPSTREAM_LIVE_CONTROLS_LEFT", 65)
    wait_for(stock_log, server, r"Min3DStry ARM11 has disconnected[^\r\n]*\(closed\)", 15)


def replay_live(args):
    output = args.output.resolve()
    sd = output / "sdmc"
    app = sd / "3ds/min3dstry"
    app.mkdir(parents=True)
    sp.stage_direct_startup(sd)
    (app / "native-view.txt").touch()
    (app / "server-endpoint.txt").write_text(f"127.0.0.1 {args.port}\n", encoding="ascii")
    movie = output / "live-paused-queue.ctm"
    taps = {60: (160, 225), 68: (240, 192), 77: (32, 225),
            94: (265, 12), 101: (45, 72), 108: (240, 120),
            124: (160, 225), 132: (240, 192), 147: (160, 225),
            164: (240, 120), 182: (160, 225), 190: (240, 192), 201: (32, 225)}
    buttons = {0: sp.KEY_X, 85: sp.KEY_B, 114: sp.KEY_A, 156: sp.KEY_B, 172: sp.KEY_A}
    exit_at = 288 if args.rebuild else 224
    if args.rebuild:
        buttons.update({217: sp.KEY_B, 260: sp.KEY_A})
        # Consecutive two-second touch windows are one continuous drag across the rebuild area.
        taps.update({228: (160, 225), 233: (160, 225), 238: (80, 152), 248: (208, 136), 250: (272, 88)})
    if args.rebuild_only:
        movie = output / "live-rebuild.ctm"
        exit_at = 118
        buttons = {0: sp.KEY_X, 88: sp.KEY_A}
        taps = {52: (160, 225), 56: (160, 225), 61: (80, 152), 72: (208, 136), 74: (272, 88)}
    if args.remove_only:
        movie = output / "live-remove.ctm"
        exit_at = 195
        buttons = {0: sp.KEY_X, 50: sp.KEY_Y, 57: sp.KEY_DOWN, 64: sp.KEY_A,
                   149: sp.KEY_UP, 160: sp.KEY_A, 174: sp.KEY_A}
        # Cancel the first staged removal. Consecutive touch windows form one drag,
        # then the Remove footer confirms it. The final action uses D-pad and A.
        taps = {76: (224, 120), 97: (286, 225), 116: (224, 120),
                118: (240, 120), 137: (223, 225)}
    if args.line_only:
        movie = output / "live-line.ctm"
        exit_at = 218
        buttons = {0: sp.KEY_X, 166: sp.KEY_DOWN, 177: sp.KEY_A, 186: sp.KEY_DOWN, 198: sp.KEY_A}
        taps = {52: (265, 12), 60: (45, 72), 70: (160, 225), 76: (160, 225),
                84: (80, 72), 94: (208, 104), 96: (256, 104), 110: (286, 225),
                124: (208, 104), 126: (256, 104), 145: (223, 225)}
    if args.shapes_only:
        movie = output / "live-build-shapes.ctm"
        exit_at = 245
        buttons = {0: sp.KEY_X, 79: 1 << 8, 90: sp.KEY_A, 169: sp.KEY_A, 223: sp.KEY_A}
        taps = {52: (265, 12), 60: (45, 72), 71: (208, 72), 102: (224, 72),
                111: (32, 225), 120: (223, 225),
                132: (160, 225), 138: (160, 225), 145: (80, 112),
                152: (208, 120), 154: (224, 136),
                182: (160, 225), 188: (160, 225), 195: (240, 72),
                202: (256, 152), 204: (288, 120)}
    if args.draft_tabs_only:
        movie = output / "live-draft-tabs.ctm"
        exit_at = 211
        zl, zr = 1 << 14, 1 << 15
        buttons = {0: sp.KEY_X, 98: sp.KEY_SELECT | (1 << 9), 108: zl,
                   119: sp.KEY_SELECT | (1 << 9), 132: zl,
                   143: sp.KEY_SELECT | (1 << 8), 154: zr, 165: zr, 192: sp.KEY_A}
        taps = {52: (265, 12), 60: (45, 72), 70: (160, 225), 76: (160, 225),
                84: (80, 72), 94: (208, 120), 96: (240, 120), 98: (240, 120), 100: (240, 120)}
    # START opens the live Session. Up wraps to Disconnect and the right confirmation accepts it.
    buttons.update({exit_at: sp.KEY_START, exit_at + 5: sp.KEY_UP, exit_at + 10: sp.KEY_A})
    taps[exit_at + 15] = (240, 125)
    durations = {0: 22}
    if args.draft_tabs_only:
        durations[98] = 0.3
    if args.remove_only:
        durations[149] = 0.22
    if args.line_only:
        durations.update({166: 0.22, 186: 0.22})
    write_movie(movie, "new3ds", live=True, seconds=exit_at + 28, buttons=buttons, taps=taps,
                button_durations=durations, simultaneous_touch_buttons=args.draft_tabs_only)
    azahar = sp.az.resolve_azahar_bin(args.azahar)
    if args.portable_profile:
        config = args.portable_profile / "config/qt-config.ini"
        log = args.portable_profile / "log/azahar_log.txt"
    else:
        config, log = sp.az.resolve_azahar_paths(azahar)
    originals = {path: path.read_bytes() if path.is_file() else None for path in (config, log)}
    server = proc = rpc = None
    try:
        server, stock_log = stock_session(args, output / "stock-server")
        stock_command(server, stock_log, "js (() => {" + " ".join(LIVE_SETUP.splitlines()) + "})()",
                      "STOCK_LIVE_QUEUE_FIXTURE_READY")
        if args.rebuild or args.rebuild_only:
            stock_command(server, stock_log, "js (() => {" + " ".join(REBUILD_SETUP.splitlines()) + "})()",
                          "STOCK_LIVE_REBUILD_FIXTURE_READY")
        if args.remove_only:
            configure_remove_fixture(server, stock_log)
        diagonal = stock_diagonal_tiles(server, stock_log) if args.shapes_only else ()
        config.parent.mkdir(parents=True, exist_ok=True)
        storage = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"}}
        config.write_text(sp.az.patch_qt_config_text((originals[config] or b"").decode("utf-8"), storage),
                          encoding="utf-8")
        proc, rpc = sp._launch_azahar("new3ds", args.rom, azahar, config, log, movie)
        sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_WORLD_READY", 130)
        wait_for(stock_log, server, r"Min3DStry ARM11 has connected", 30)
        if args.remove_only:
            verify_remove(proc, rpc, log, server, stock_log, output)
            verify_live_disconnect(log, proc, stock_log, server)
            return
        if args.line_only:
            verify_line(proc, rpc, log, server, stock_log, output)
            verify_live_disconnect(log, proc, stock_log, server)
            return
        if args.shapes_only:
            verify_build_shapes(proc, rpc, log, server, stock_log, output, diagonal)
            verify_live_disconnect(log, proc, stock_log, server)
            return
        if args.draft_tabs_only:
            verify_draft_across_tabs(proc, rpc, log, server, stock_log, output)
            verify_live_disconnect(log, proc, stock_log, server)
            return
        if args.rebuild_only:
            verify_rebuild(proc, rpc, log, server, stock_log, output)
            verify_live_disconnect(log, proc, stock_log, server)
            return
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_QUEUE paused=true", 100)
        capture(rpc, output / "live-queue-paused.png", (49, 271), 6)
        placement = r"UPSTREAM_TOUCH_PLAN block=conveyor x=(\d+) y=(\d+)"
        placed = sp._wait_for_log(log, proc, placement, 70)
        x, y = map(int, re.search(placement, placed).groups())
        time.sleep(2)
        assert_paused_snapshot(server, stock_log, x, y, 1, "STOCK_LIVE_QUEUE_PAUSED_AND_RETAINED")
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_QUEUE cancelled=last count=1", 75)
        time.sleep(2)
        assert_paused_snapshot(server, stock_log, x, y, 0, "STOCK_LIVE_QUEUE_LAST_STROKE_CANCELLED")
        sp._wait_for_log(log, proc, r"(?s)cancelled=last count=1.*?submit=SINGLE plans=1", 75)
        time.sleep(2)
        assert_paused_snapshot(server, stock_log, x, y, 1, "STOCK_LIVE_QUEUE_SECOND_PLAN_RETAINED")
        resumed = sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_QUEUE paused=false", 75)
        if resumed.count("UPSTREAM_NATIVE_QUEUE paused=true") != 1:
            raise AssertionError("Holding the pause tap changed the builder state more than once")
        check = f"""
            const tile=Vars.world.tile({x},{y});
            if(tile.block()!==Blocks.conveyor || tile.team()!==Vars.state.rules.defaultTeam)
                throw 'Stock world did not complete the resumed conveyor';
            return 'STOCK_LIVE_QUEUE_BUILT_AFTER_RESUME';
        """
        time.sleep(3)
        stock_command(server, stock_log, "js (() => {" + " ".join(check.splitlines()) + "})()",
                      "STOCK_LIVE_QUEUE_BUILT_AFTER_RESUME")
        if args.rebuild:
            verify_rebuild(proc, rpc, log, server, stock_log, output)
        verify_live_disconnect(log, proc, stock_log, server)
        print(f"STOCK_LIVE_QUEUE_REPLAY x={x} y={y} paused=retained cancel_last=removed resumed=constructed")
    finally:
        if rpc is not None:
            rpc.close()
        if proc is not None:
            sp._stop_proc(proc, azahar)
            if log.is_file():
                shutil.copyfile(log, output / "azahar.log")
        if server is not None:
            stop(server)
        for path, data in originals.items():
            if data is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(data)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--java", default="java")
    parser.add_argument("--port", type=int, default=16737)
    parser.add_argument("--rom", type=Path, help="Run the native client against the stock server")
    parser.add_argument("--azahar")
    parser.add_argument("--portable-profile", type=Path)
    parser.add_argument("--output", type=Path)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--rebuild", action="store_true", help="Also rebuild a destroyed stock building and repair a derelict")
    mode.add_argument("--rebuild-only", action="store_true", help="Replay only the stock rebuild and repair workflow")
    mode.add_argument("--remove-only", action="store_true", help="Replay touch and button deconstruction on a stock server")
    mode.add_argument("--line-only", action="store_true", help="Replay canceling and placing conveyor lines by touch and buttons")
    mode.add_argument("--shapes-only", action="store_true", help="Replay rotation, repeated placement, area and diagonal routing")
    mode.add_argument("--draft-tabs-only", action="store_true", help="Verify uncommitted endpoints across tab and zoom actions")
    args = parser.parse_args()
    if (args.rebuild or args.rebuild_only or args.remove_only or args.line_only or args.shapes_only
            or args.draft_tabs_only) and args.rom is None:
        parser.error("the native queue replay requires --rom")
    if args.rom is not None and args.output is None:
        parser.error("--rom requires --output")
    args.server = args.server.resolve()
    if args.rom is not None:
        replay_live(args)
        return
    with TemporaryDirectory(prefix="m3ds-stock-paused-queue-") as temp:
        work = Path(temp)
        log = work / "server.log"
        server = start_server(args, work, log)
        try:
            wait_for(log, server, r"Server loaded\.", 30)
            stock_command(server, log, f"config port {args.port}\nhost Glacier survival",
                          rf"Opened a server on port {args.port}\.")
            stock_command(server, log, "js (() => {" + " ".join(STOCK_CHECK.splitlines()) + "})()",
                          "STOCK_PAUSED_QUEUE_RETAINED")
            print("STOCK_PAUSED_QUEUE_RETAINED")
        finally:
            stop(server)


if __name__ == "__main__":
    main()

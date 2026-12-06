"""Build a stock v160.8 schematic by replaying unified ARM11 touch and pad input."""

import argparse
import json
from pathlib import Path
import shutil
import time

import verify_upstream_singleplayer as sp
from verify_stock_command_orders import replay
from verify_stock_inventory_transfer import stock_session
from verify_upstream_factory_plans import stock_command, write_movie
from verify_upstream_live_net import stop


SETUP = (
    'const rules=Vars.state.rules, team=rules.defaultTeam; '
    'rules.waves=false; rules.fog=false; rules.schematicsAllowed=true; '
    'rules.polygonCoreProtection=false; rules.enemyCoreBuildRadius=0; rules.buildSpeedMultiplier=4; '
    'for(let y=23; y<=25; y++){const tile=Vars.world.tile(84,y); '
    'tile.setBlock(Blocks.air); tile.setFloor(Blocks.stone);} '
    'team.core().items.set(Items.lead,50); '
    'const Point2=Packages.arc.math.geom.Point2, Seq=Packages.arc.struct.Seq; '
    'const Schematic=Packages.mindustry.game.Schematic, Schematics=Packages.mindustry.game.Schematics; '
    'const parts=new Seq(), Tile=Schematic.Stile; '
    'parts.add(new Tile(Blocks.itemBridge,0,0,new Point2(2,0),0)); '
    'parts.add(new Tile(Blocks.sorter,1,0,Items.lead,0)); '
    'parts.add(new Tile(Blocks.itemBridge,2,0,null,0)); '
    'const file=new Packages.arc.files.Fi("factory.msch"); '
    'const schematic=new Schematic(parts,new Packages.arc.struct.StringMap(),3,1); '
    'schematic.tags.put("name","Linked transport"); schematic.tags.put("description","Stock clipboard replay"); '
    'schematic.tags.put("steamid","1234"); schematic.labels.add("factory"); '
    'Schematics.write(schematic,file); '
    'const clipboard=new Packages.arc.files.Fi("clipboard.txt"); '
    'clipboard.writeString(new Schematics().writeBase64(schematic),false,"UTF-8"); '
    'return "STOCK_SCHEMATIC_FIXTURE_READY";'
)
RESULT = (
    'const source=Vars.world.build(84,23), sorter=Vars.world.build(84,24), receiver=Vars.world.build(84,25); '
    'if(source===null || source.block!==Blocks.itemBridge || receiver===null || '
    'receiver.block!==Blocks.itemBridge || source.link!==receiver.pos()) throw "Rotated bridge link did not build"; '
    'if(sorter===null || sorter.block!==Blocks.sorter || sorter.config()!==Items.lead) throw "Sorter did not keep lead"; '
    'const core=Vars.state.rules.defaultTeam.core(); '
    'if(core.items.get(Items.lead)>=50 || core.items.get(Items.copper)>=200) throw "Stock costs were not used"; '
    'return "STOCK_SCHEMATIC_RESULT builds=3 item=lead bridge=linked";'
)
TAPS = {35: (15, 156), 42: (140, 55), 48: (200, 152)}
CLIPBOARD_TAPS = {35: (15, 156), 42: (120, 22), 48: (184, 22), 54: (140, 55),
                  60: (120, 22), 66: (140, 55), 72: (200, 152)}
ROTATE = 1 << 8
PLACE = 1 << 0
NATIVE_TAPS = {55: (278, 12), 69: (160, 112), 76: (160, 58), 90: (208, 152),
               113: (160, 164), 120: (240, 125)}
NATIVE_BUTTONS = {0: sp.KEY_X, 62: sp.KEY_Y, 83: 1 << 9, 97: sp.KEY_A, 105: sp.KEY_START}
COPY_SETUP = """
    const team = Vars.state.rules.defaultTeam;
    const source = Vars.world.tile(84, 24), sorter = Vars.world.tile(85, 24), receiver = Vars.world.tile(86, 24);
    [source, sorter, receiver].forEach(tile => tile.setFloor(Blocks.stone));
    source.setBlock(Blocks.itemBridge, team);
    sorter.setBlock(Blocks.sorter, team);
    receiver.setBlock(Blocks.itemBridge, team);
    source.build.configureAny(new Packages.arc.math.geom.Point2(2, 0));
    sorter.build.configureAny(Items.lead);
    if (source.build.link !== receiver.pos()) throw new Error("Stock fixture bridge link is missing");
    return "STOCK_SCHEMATIC_CAPTURE_READY";
"""
# The stock pads are two tiles apart at 16 bottom-screen pixels per tile.
COPY_TAPS = {69: (240, 110), 78: (208, 152), 80: (240, 152),
             96: (160, 86), 110: (160, 112), 117: (16, 152), 124: (260, 224),
             173: (240, 125)}
COPY_BUTTONS = {0: sp.KEY_X, 55: sp.KEY_Y, 89: sp.KEY_A, 103: sp.KEY_B, 131: sp.KEY_B,
                138: sp.KEY_B, 145: sp.KEY_B, 152: sp.KEY_START, 159: sp.KEY_UP, 166: sp.KEY_A}


def create_fixture(args, output, *, capture_fixture=False, metadata_fixture=False, transform_fixture=False):
    server, log = stock_session(args, output)
    try:
        stock_command(server, log, "js (() => { " + SETUP + " })()", "STOCK_SCHEMATIC_FIXTURE_READY")
        if capture_fixture:
            stock_command(server, log, "js (() => { " + " ".join(COPY_SETUP.splitlines()) + " })()",
                          "STOCK_SCHEMATIC_CAPTURE_READY")
        if metadata_fixture:
            script = (
                'const Fi=Packages.arc.files.Fi, Schematics=Packages.mindustry.game.Schematics; '
                'const s=Schematics.read(new Fi("factory.msch")); '
                's.tags.put("name","Other"); s.tags.remove("steamid"); '
                's.labels.clear(); s.labels.add("spare"); Schematics.write(s,new Fi("spare.msch")); '
                'return "STOCK_SCHEMATIC_METADATA_FIXTURE_READY";'
            )
            stock_command(server, log, "js (() => { " + script + " })()", "STOCK_SCHEMATIC_METADATA_FIXTURE_READY")
        if transform_fixture:
            setup = (
                'const team=Vars.state.rules.defaultTeam; '
                'team.core().items.set(Items.copper,500); team.core().items.set(Items.lead,500); '
                'function pad(x,y){ const tile=Vars.world.tile(x,y); tile.setBlock(Blocks.air); '
                'tile.setFloor(Blocks.stone); tile.setOverlay(Blocks.air); } '
                'for(let x=84;x<=86;x++)pad(x,29); for(let y=22;y<=24;y++)pad(86,y); '
                'return "STOCK_SCHEMATIC_TRANSFORM_FIXTURE_READY";'
            )
            stock_command(server, log, "js (() => { " + setup + " })()", "STOCK_SCHEMATIC_TRANSFORM_FIXTURE_READY")
        stock_command(server, log, "save schematic", r"Saved to .*schematic\.msav")
    finally:
        stop(server)
    return output / "config/saves/schematic.msav", output / "factory.msch"


def verify_touch(log, proc, rpc, output, live, *, clipboard=False):
    if clipboard:
        sp._wait_for_log(log, proc, r"UPSTREAM_SCHEMATIC_CLIPBOARD_IMPORTED file=Schematic-1\.msch", 105)
        time.sleep(1)
        (output / "clipboard-import.png").write_bytes(rpc.screenshot())
        sp._wait_for_log(log, proc, r"UPSTREAM_SCHEMATIC_CLIPBOARD_EXPORTED file=Schematic-1\.msch", 45)
    sp._wait_for_log(log, proc, r"UPSTREAM_SCHEMATIC_SELECTED blocks=3 width=3 height=1", 95)
    sp._wait_for_log(log, proc, r"UPSTREAM_SCHEMATIC_PREVIEW x=83 y=25 turns=1 plans=3", 35)
    time.sleep(1)
    (output / "rotated-preview.png").write_bytes(rpc.screenshot())
    sp._wait_for_log(log, proc, r"UPSTREAM_SCHEMATIC_QUEUED count=3 turns=1", 35)
    prefix = "UPSTREAM_LIVE_BUILD" if live else "UPSTREAM_SP_BUILT"
    for name, y in (("bridge-conveyor", 23), ("sorter", 24), ("bridge-conveyor", 25)):
        sp._wait_for_log(log, proc, rf"{prefix} block={name} x=84 y={y}\b", 50)


def read_stock_buildings(server, log):
    stock_command(server, log, "js (() => { " + RESULT + " })()",
                  "STOCK_SCHEMATIC_RESULT builds=3 item=lead bridge=linked")


def verify_native_schematic(log, proc, rpc, output):
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SCHEMATICS_LIBRARY entries=1", 100)
    time.sleep(0.5)
    (output / "native-library.png").write_bytes(rpc.screenshot())
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SCHEMATIC_PREVIEW plans=3", 40)
    output_before_submit = log.read_text(encoding="utf-8", errors="replace")
    if "UPSTREAM_NATIVE_SCHEMATIC_SUBMIT" in output_before_submit:
        raise AssertionError("Selecting a schematic unexpectedly queued construction")
    time.sleep(1)
    (output / "native-preview.png").write_bytes(rpc.screenshot())
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SCHEMATIC_SUBMIT plans=3", 45)
    for name, y in (("bridge-conveyor", 23), ("sorter", 24), ("bridge-conveyor", 25)):
        sp._wait_for_log(log, proc, rf"UPSTREAM_LIVE_BUILD block={name} x=84 y={y}\b", 45)


def read_stock_clipboard_code(read):
    return (
        read +
        'const source=s.tiles.get(0), sorter=s.tiles.get(1), receiver=s.tiles.get(2); '
        'if(s.width!==3 || s.height!==1 || s.tiles.size!==3 || s.hasSteamID() || '
        'String(s.name())!=="Linked transport" || String(s.description())!=="Stock clipboard replay" || '
        'String(s.labels.first())!=="factory" || source.block!==Blocks.itemBridge || '
        'source.config.x!==2 || source.config.y!==0 || sorter.block!==Blocks.sorter || '
        'sorter.config!==Items.lead || receiver.block!==Blocks.itemBridge) throw "Stock schematic mismatch"; '
    )


def read_stock_clipboard(server, log, clipboard):
    path = json.dumps(clipboard.resolve().as_posix())
    code = read_stock_clipboard_code(
        f'const file=new Packages.arc.files.Fi({path}); '
        'const s=Packages.mindustry.game.Schematics.readBase64(file.readString("UTF-8")); '
    )
    stock_command(server, log, "js (() => { " + code + ' return "STOCK_SCHEMATIC_CLIPBOARD_RESULT tiles=3 metadata=ok"; })()',
                  "STOCK_SCHEMATIC_CLIPBOARD_RESULT tiles=3 metadata=ok")


def verify_native_copy(log, proc, rpc, output):
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SCHEMATIC_COPY", 110)
    copied = sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SCHEMATIC_CAPTURE width=3 height=1 blocks=3", 50)
    if "UPSTREAM_NATIVE_SCHEMATIC_SAVE" in copied or "UPSTREAM_NATIVE_SCHEMATIC_SUBMIT" in copied:
        raise AssertionError("Copy must remain staged before Save or Place")
    time.sleep(0.4)
    (output / "native-copy-review.png").write_bytes(rpc.screenshot(res_scale=1))
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SCHEMATIC_SAVE file=Schematic-1\.msch", 55)


def read_stock_capture(server, log, captured):
    path = json.dumps(captured.resolve().as_posix())
    code = """
        const file = new Packages.arc.files.Fi(PATH);
        const s = Packages.mindustry.game.Schematics.read(file);
        const tiles = s.tiles;
        const a = tiles.find(tile => tile.x === 0 && tile.y === 0);
        const b = tiles.find(tile => tile.x === 1 && tile.y === 0);
        const c = tiles.find(tile => tile.x === 2 && tile.y === 0);
        if (s.width !== 3 || s.height !== 1 || tiles.size !== 3 || String(s.name()) !== "a"
            || a.block !== Blocks.itemBridge || a.config.x !== 2 || a.config.y !== 0
            || b.block !== Blocks.sorter || b.config !== Items.lead || c.block !== Blocks.itemBridge)
            throw new Error("The saved stock capture changed the layout or configuration");
        return "STOCK_SCHEMATIC_CAPTURE_REOPENED";
    """
    script = " ".join(code.replace("PATH", path).splitlines())
    stock_command(server, log, "js (() => { " + script + " })()", "STOCK_SCHEMATIC_CAPTURE_REOPENED")


def wait_for_schematic_state(proc, predicate, detail):
    deadline = time.monotonic() + 65
    while time.monotonic() < deadline and proc.poll() is None:
        if predicate():
            return
        time.sleep(0.15)
    raise AssertionError(detail)


def replay_native_files(args, model, fixture, schematic):
    source_bytes = schematic.read_bytes()
    placeholder = b"Existing destination for the overwrite check"
    output = args.output / model / "live"
    app = output / "sdmc/3ds/min3dstry"
    exchange = app / "00-exchange/nested"
    original = exchange / "factory.msch"
    destination = exchange / "delivery.msch"
    first = app / "schematics/Schematic-1.msch"
    second = app / "schematics/Schematic-2.msch"

    def prepare_native(data):
        (data / "native-view.txt").touch()
        exchange.mkdir(parents=True)
        original.write_bytes(source_bytes)
        destination.write_bytes(placeholder)

    def verify_files(log, proc, rpc, evidence):
        sp._wait_for_log(log, proc, "UPSTREAM_NATIVE_SCHEMATICS_LIBRARY entries=0", 90)
        try:
            wait_for_schematic_state(proc, first.is_file, "The nested SD schematic was not imported")
        except AssertionError:
            (evidence / "import-failure.png").write_bytes(rpc.screenshot(res_scale=1))
            raise
        back_fill = (42, 384)

        def confirm_visible():
            nonlocal frame
            frame = rpc.screenshot(res_scale=1)
            return sp.az.inspect_png(frame, (back_fill,))["samples"][back_fill] == (208, 170, 101)

        frame = b""
        wait_for_schematic_state(proc, confirm_visible, "The export overwrite prompt never opened")
        (evidence / "overwrite-prompt.png").write_bytes(frame)
        wait_for_schematic_state(proc, lambda: not confirm_visible(), "The canceled overwrite prompt did not close")
        if destination.read_bytes() != placeholder:
            raise AssertionError("Canceling the export overwrote the destination")
        wait_for_schematic_state(proc, confirm_visible, "The overwrite prompt did not reopen")
        wait_for_schematic_state(proc, lambda: destination.read_bytes() == first.read_bytes(),
                                 "Confirmed export did not replace the destination with the imported schematic")
        wait_for_schematic_state(proc, second.is_file, "The native export was not reimported")
        if original.read_bytes() != source_bytes or second.read_bytes() != first.read_bytes():
            raise AssertionError("The original file or the reimported stock schematic changed")
        trace = log.read_text(encoding="utf-8", errors="replace")
        if "UPSTREAM_NATIVE_SCHEMATIC_SUBMIT" in trace:
            raise AssertionError("Import or export unexpectedly started construction")
        (evidence / "reimported-library.png").write_bytes(rpc.screenshot(res_scale=1))

    def read_stock_files(server, log):
        paths = json.dumps([path.resolve().as_posix() for path in (first, destination, second)])
        code = read_stock_clipboard_code(
            f"const s=Packages.mindustry.game.Schematics.read(new Packages.arc.files.Fi(path)); "
        )
        script = (f"const paths={paths}; for (let i=0; i<paths.length; i++) {{ const path=paths[i]; {code} }} "
                  "return 'STOCK_NATIVE_SCHEMATIC_FILES_OK';")
        stock_command(server, log, "js (() => { " + script + " })()", "STOCK_NATIVE_SCHEMATIC_FILES_OK")

    taps = {55: (278, 12), 76: (160, 86), 83: (160, 86), 90: (160, 112),
            99: (160, 112), 107: (160, 164), 115: (160, 112), 122: (160, 112),
            129: (160, 112), 145: (160, 112), 153: (240, 125),
            177: (160, 86), 184: (160, 86), 191: (160, 86),
            229: (240, 125)}
    buttons = {0: sp.KEY_X, 62: sp.KEY_Y, 69: sp.KEY_Y,
               137: sp.KEY_B, 162: sp.KEY_B, 170: sp.KEY_Y, 200: sp.KEY_B,
               208: sp.KEY_START, 215: sp.KEY_UP, 222: sp.KEY_A}
    replay(args, model, fixture, True, taps=taps, buttons=buttons, movie_seconds=240,
           verify_input=verify_files, read_stock=read_stock_files, prepare_sd=prepare_native,
           live_ready=r"UPSTREAM_LINKED_WORLD_READY")
    print("[PASS] Stock Java reopened three native .msch files with identical layout and metadata", flush=True)


def replay_native_metadata(args, model, fixture, schematic):
    alternate = schematic.with_name("spare.msch")
    original_bytes = schematic.read_bytes()
    alternate_bytes = alternate.read_bytes()
    output = args.output / model / "live"
    library = output / "sdmc/3ds/min3dstry/schematics"
    original = library / schematic.name
    editable = library / alternate.name
    published = output / "edited-metadata.msch"

    def prepare_library(app):
        target = app / "schematics"
        target.mkdir()
        (target / original.name).write_bytes(original_bytes)
        (target / editable.name).write_bytes(alternate_bytes)

    def verify_metadata(log, proc, rpc, evidence):
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SCHEMATICS_LIBRARY entries=2\b", 95)
        back_fill, confirm_fill = (42, 356), (350, 356)

        def confirmation_open():
            png = rpc.screenshot(res_scale=1)
            colors = sp.az.inspect_png(png, (back_fill, confirm_fill))["samples"]
            return colors[back_fill] == (208, 170, 101) and colors[confirm_fill] == (38, 45, 52)

        wait_for_schematic_state(proc, confirmation_open, "The metadata discard confirmation never opened")
        wait_for_schematic_state(proc, lambda: not confirmation_open(), "The discard confirmation never closed")
        if editable.read_bytes() != alternate_bytes or original.read_bytes() != original_bytes:
            raise AssertionError("Discard changed a stock schematic file")
        wait_for_schematic_state(proc, lambda: editable.read_bytes() != alternate_bytes,
                                 "Apply did not publish the edited metadata")
        published.write_bytes(editable.read_bytes())
        wait_for_schematic_state(proc, confirmation_open, "The delete confirmation never opened")
        (evidence / "delete-confirmation.png").write_bytes(rpc.screenshot(res_scale=1))
        wait_for_schematic_state(proc, lambda: not confirmation_open(), "The first delete confirmation never closed")
        if editable.read_bytes() != published.read_bytes():
            raise AssertionError("Canceling Delete changed the edited file")
        wait_for_schematic_state(proc, lambda: not editable.exists(), "Confirmed Delete did not remove the edited file")
        if original.read_bytes() != original_bytes:
            raise AssertionError("Editing or deleting the filtered entry changed the other schematic")
        if "UPSTREAM_NATIVE_SCHEMATIC_SUBMIT" in log.read_text(encoding="utf-8", errors="replace"):
            raise AssertionError("Managing schematic metadata submitted a construction plan")

    def read_stock_metadata(server, log):
        path = json.dumps(published.resolve().as_posix())
        check = read_stock_clipboard_code(
            f'const s=Packages.mindustry.game.Schematics.read(new Packages.arc.files.Fi({path})); '
        ).replace('"Linked transport"', '"Othera"').replace('"factory"', '"sparea"')
        stock_command(server, log, "js (() => { " + check + 'return "STOCK_NATIVE_SCHEMATIC_METADATA_OK"; })()',
                      "STOCK_NATIVE_SCHEMATIC_METADATA_OK")

    # Search for h to hide Linked transport. The single result, Other, is the edited file.
    taps = {
        55: (278, 12), 69: (160, 60), 76: (176, 152), 83: (260, 224), 90: (160, 112),
        # Cancel one name draft before applying the second name draft and a tag.
        97: (160, 138), 104: (160, 60), 111: (16, 152), 118: (260, 224), 132: (240, 125),
        139: (160, 138), 146: (160, 60), 153: (16, 152), 160: (260, 224),
        167: (160, 112), 174: (16, 152), 181: (260, 224), 188: (160, 138),
        195: (160, 190), 202: (80, 125), 209: (160, 190), 216: (240, 125), 251: (240, 125),
    }
    buttons = {0: sp.KEY_X, 62: sp.KEY_Y, 125: sp.KEY_B, 223: sp.KEY_B,
               230: sp.KEY_START, 237: sp.KEY_UP, 244: sp.KEY_A}
    replay(args, model, fixture, True, taps=taps, buttons=buttons, movie_seconds=265,
           verify_input=verify_metadata, read_stock=read_stock_metadata, prepare_sd=prepare_library,
           native_layout=True, live_ready=r"UPSTREAM_LINKED_WORLD_READY")
    print("[PASS] Stock Java reopened the edited schematic and only the selected file was deleted", flush=True)


def replay_native_mirrors(args, model, fixture, schematic):
    def prepare_library(app):
        library = app / "schematics"
        library.mkdir()
        shutil.copyfile(schematic, library / schematic.name)

    def verify_mirrors(log, proc, rpc, output):
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SCHEMATIC_PREVIEW plans=3\b", 105)
        sp._wait_for_log(log, proc,
                         r"(?s)UPSTREAM_NATIVE_SCHEMATIC_SUBMIT plans=3\b.*?UPSTREAM_NATIVE_SCHEMATIC_SUBMIT plans=3\b", 145)
        for block, x, y in (("sorter", 85, 29), ("sorter", 86, 23)):
            sp._wait_for_log(log, proc, rf"UPSTREAM_LIVE_BUILD block={block} x={x} y={y}\b", 50)

    def read_stock_mirrors(server, log):
        script = (
            'function verify(source,sorter,receiver){ '
            'if(source==null || receiver==null || sorter==null || source.block!==Blocks.itemBridge '
            '|| receiver.block!==Blocks.itemBridge || source.link!==receiver.pos() '
            '|| sorter.block!==Blocks.sorter || sorter.config()!==Items.lead) '
            'throw "Mirrored bridge direction or sorter configuration changed"; } '
            'verify(Vars.world.build(86,29),Vars.world.build(85,29),Vars.world.build(84,29)); '
            'verify(Vars.world.build(86,24),Vars.world.build(86,23),Vars.world.build(86,22)); '
            'return "STOCK_NATIVE_SCHEMATIC_MIRRORS horizontal=linked vertical=linked filters=lead";'
        )
        stock_command(server, log, "js (() => { " + script + " })()", "STOCK_NATIVE_SCHEMATIC_MIRRORS")

    # Mirror horizontally and place with A. Undo that reflection on the
    # preview, rotate, mirror vertically and use the touch Place footer.
    taps = {
        55: (278, 12), 69: (160, 112), 76: (160, 58), 90: (160, 112), 104: (224, 72),
        124: (160, 224), 131: (160, 112), 152: (160, 224), 159: (160, 138),
        173: (240, 168), 180: (224, 224), 223: (240, 125),
    }
    buttons = {
        0: sp.KEY_X, 62: sp.KEY_Y, 83: sp.KEY_Y, 97: sp.KEY_B, 111: sp.KEY_A,
        138: sp.KEY_B, 145: 1 << 9, 166: sp.KEY_B,
        195: sp.KEY_B, 202: sp.KEY_START, 209: sp.KEY_UP, 216: sp.KEY_A,
    }
    replay(args, model, fixture, True, taps=taps, buttons=buttons, movie_seconds=237,
           verify_input=verify_mirrors, read_stock=read_stock_mirrors, prepare_sd=prepare_library,
           native_layout=True, live_ready=r"UPSTREAM_LINKED_WORLD_READY")
    print("[PASS] Stock Java verified both mirrored bridge links and Lead filters", flush=True)


def read_stock_export(server, log, original, exported):
    if exported.read_bytes() == original.read_bytes():
        raise RuntimeError("Expected export to replace the original Workshop-tagged clipboard text")
    read_stock_clipboard(server, log, exported)


def replay_native_clipboard(args, model, fixture, original):
    clipboard = args.output / model / "live/sdmc/3ds/min3dstry/schematics/clipboard.txt"
    first = clipboard.with_name("Schematic-1.msch")
    second = clipboard.with_name("Schematic-2.msch")
    source = original.read_bytes()

    def prepare_sd(app):
        library = app / "schematics"
        library.mkdir()
        (library / clipboard.name).write_bytes(source)

    def verify_clipboard(log, proc, rpc, evidence):
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SCHEMATICS_LIBRARY entries=0\b", 90)
        sp._wait_for_log(log, proc, r"UPSTREAM_SCHEMATIC_CLIPBOARD_IMPORTED file=Schematic-1\.msch\b", 60)
        # Confirm has the same dialog geometry as .msch file replacement.
        back_cell = (42, 384)
        frame = b""

        def confirmation_open():
            nonlocal frame
            frame = rpc.screenshot(res_scale=1)
            return sp.az.inspect_png(frame, (back_cell,))["samples"][back_cell] == (208, 170, 101)

        wait_for_schematic_state(proc, confirmation_open, "Clipboard overwrite confirmation did not open")
        (evidence / "clipboard-overwrite.png").write_bytes(frame)
        wait_for_schematic_state(proc, lambda: not confirmation_open(), "Clipboard overwrite did not cancel")
        if clipboard.read_bytes() != source:
            raise AssertionError("Canceling changed the stock clipboard text")
        wait_for_schematic_state(proc, confirmation_open, "Clipboard overwrite confirmation did not reopen")
        sp._wait_for_log(log, proc, r"UPSTREAM_SCHEMATIC_CLIPBOARD_EXPORTED file=Schematic-1\.msch\b", 65)
        trace = sp._wait_for_log(log, proc, r"UPSTREAM_SCHEMATIC_CLIPBOARD_IMPORTED file=Schematic-2\.msch\b", 65)
        if first.read_bytes() != second.read_bytes() or "UPSTREAM_NATIVE_SCHEMATIC_SUBMIT" in trace:
            raise AssertionError("Clipboard round-trip changed the schematic or started construction")

    taps = {55: (278, 12), 77: (160, 86), 85: (160, 112), 93: (160, 112),
            108: (160, 112), 116: (245, 125), 132: (160, 86), 171: (240, 125)}
    buttons = {0: sp.KEY_X, 62: sp.KEY_Y, 101: sp.KEY_B, 124: sp.KEY_B,
               140: sp.KEY_B, 150: sp.KEY_START, 157: sp.KEY_UP, 164: sp.KEY_A}
    replay(args, model, fixture, True, taps=taps, buttons=buttons, movie_seconds=185,
           verify_input=verify_clipboard,
           read_stock=lambda server, log: read_stock_export(server, log, original, clipboard),
           prepare_sd=prepare_sd, native_layout=True, live_ready=r"UPSTREAM_LINKED_WORLD_READY")
    print(f"[PASS] {model}: stock Java reopened the native Build clipboard round-trip", flush=True)


def verify_title_clipboard(args, model, original):
    output = args.output / model / "title"
    sd = (output / "sdmc").resolve()
    sp.az.stage_legacy_controls(sd)
    clipboard = sd / "3ds/min3dstry/schematics/clipboard.txt"
    clipboard.parent.mkdir(parents=True)
    shutil.copyfile(original, clipboard)
    movie = output / "title-clipboard.ctm"
    buttons = {
        34: sp.KEY_DOWN, 42: sp.KEY_A, 50: sp.KEY_UP, 58: sp.KEY_A,  # Database, then Schematics.
        114: sp.KEY_A, 122: sp.KEY_UP, 130: sp.KEY_A,  # Import, then Export in the details.
    }
    write_movie(movie, model, taps={}, buttons=buttons, seconds=145)
    azahar = sp.az.resolve_azahar_bin(args.azahar)
    config, log = sp.az.resolve_azahar_paths(azahar)
    originals = {path: path.read_bytes() if path.is_file() else None for path in (config, log)}
    isolated = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"}}
    try:
        config.parent.mkdir(parents=True, exist_ok=True)
        initial = (originals[config] or b"").decode("utf-8")
        config.write_text(sp.az.patch_qt_config_text(initial, isolated), encoding="utf-8")
        proc, rpc = sp._launch_azahar(model, args.rom, azahar, config, log, movie)
        try:
            sp._wait_for_log(log, proc, r"UPSTREAM_TITLE_SCHEMATICS files=0", 110)
            sp._wait_for_log(log, proc, r"UPSTREAM_SCHEMATIC_CLIPBOARD_IMPORTED file=Schematic-1\.msch", 60)
            sp._wait_for_log(log, proc, r"UPSTREAM_TITLE_SCHEMATIC file=Schematic-1\.msch blocks=3", 20)
            time.sleep(1)
            (output / "schematic-details.png").write_bytes(rpc.screenshot())
            sp._wait_for_log(log, proc, r"UPSTREAM_SCHEMATIC_CLIPBOARD_EXPORTED file=Schematic-1\.msch", 40)
            time.sleep(1)
            (output / "clipboard-exported.png").write_bytes(rpc.screenshot())
        finally:
            rpc.close()
            sp._stop_proc(proc, azahar)
            if log.is_file():
                shutil.copyfile(log, output / "azahar.log")
    finally:
        for path, data in originals.items():
            if data is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(data)
    server, log = stock_session(args, output / "stock-readback")
    try:
        read_stock_export(server, log, original, clipboard)
    finally:
        stop(server)
    print(f"UPSTREAM_STOCK_SCHEMATIC_TITLE model={model} stock-clipboard=ok", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True, help="Unmodified Mindustry v160.8 server JAR")
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--java", default="java")
    parser.add_argument("--azahar")
    parser.add_argument("--portable-profile", type=Path)
    parser.add_argument("--fixture-dir", type=Path)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--model", choices=("new3ds",), action="append")
    parser.add_argument("--port", type=int, default=16656)
    parser.add_argument("--live", action="store_true")
    native = parser.add_mutually_exclusive_group()
    native.add_argument("--native-live", action="store_true", help="Place from the native Build library on stock Java")
    native.add_argument("--native-copy", action="store_true", help="Capture stock buildings through the native stylus workflow")
    native.add_argument("--native-files", action="store_true", help="Import, export, and reimport stock files through the native picker")
    native.add_argument("--native-clipboard", action="store_true", help="Round-trip stock text through native Build")
    native.add_argument("--native-metadata", action="store_true", help="Search, edit and delete stock schematic metadata")
    native.add_argument("--native-mirrors", action="store_true", help="Verify both stock mirror directions in live placement")
    parser.add_argument("--clipboard", action="store_true",
                        help="Round-trip stock clipboard text from the build picker and title library")
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    if args.fixture_dir:
        fixture = args.fixture_dir / "config/saves/schematic.msav"
        schematic = args.fixture_dir / "factory.msch"
    else:
        fixture, schematic = create_fixture(args, args.output / "stock-fixture",
                                            capture_fixture=args.native_copy, metadata_fixture=args.native_metadata,
                                            transform_fixture=args.native_mirrors)
    original_clipboard = schematic.with_name("clipboard.txt")
    for model in args.model or ("new3ds",):
        if args.native_mirrors:
            replay_native_mirrors(args, model, fixture, schematic)
            continue
        if args.native_metadata:
            replay_native_metadata(args, model, fixture, schematic)
            continue
        if args.native_clipboard:
            replay_native_clipboard(args, model, fixture, original_clipboard)
            continue
        if args.native_files:
            replay_native_files(args, model, fixture, schematic)
            continue
        if args.native_copy:
            output = args.output / model / "live"
            captured = output / "sdmc/3ds/min3dstry/schematics/Schematic-1.msch"
            replay(args, model, fixture, True, taps=COPY_TAPS, buttons=COPY_BUTTONS, movie_seconds=190,
                   verify_input=verify_native_copy, read_stock=lambda server, log: read_stock_capture(server, log, captured),
                   prepare_sd=lambda app: (app / "native-view.txt").touch(), live_ready=r"UPSTREAM_LINKED_WORLD_READY")
            print(f"[PASS] {model}: stock Java reopened the schematic captured with the native stylus", flush=True)
            continue
        if args.native_live:
            def prepare_native(app):
                (app / "native-view.txt").touch()
                library = app / "schematics"
                library.mkdir(exist_ok=True)
                shutil.copyfile(schematic, library / schematic.name)

            replay(args, model, fixture, True, taps=NATIVE_TAPS, buttons=NATIVE_BUTTONS,
                   movie_seconds=135, verify_input=verify_native_schematic, read_stock=read_stock_buildings,
                   prepare_sd=prepare_native, live_ready=r"UPSTREAM_LINKED_WORLD_READY")
            print(f"UPSTREAM_NATIVE_SCHEMATIC_REPLAY model={model} live=True rotation=ok config=ok builds=3",
                  flush=True)
            continue
        for live in (False, True) if args.live else (False,):
            scene = args.output / model / ("live" if live else "offline")
            sd = scene / "sdmc/3ds/min3dstry/schematics"
            sd.mkdir(parents=True, exist_ok=True)
            if args.clipboard:
                shutil.copyfile(original_clipboard, sd / "clipboard.txt")
            else:
                shutil.copyfile(schematic, sd / schematic.name)
            buttons = {80: ROTATE, 87: PLACE, 128: sp.KEY_START} if args.clipboard else {
                55: ROTATE, 62: PLACE, 94: sp.KEY_START,
            }
            if live:
                buttons[0] = sp.KEY_X
            else:
                buttons[115 if args.clipboard else 84] = sp.KEY_SELECT

            def verify_result(server, log):
                read_stock_buildings(server, log)
                if args.clipboard:
                    read_stock_export(server, log, original_clipboard, sd / "clipboard.txt")

            replay(args, model, fixture, live, taps=CLIPBOARD_TAPS if args.clipboard else TAPS, buttons=buttons,
                   movie_seconds=145 if args.clipboard else 102,
                   verify_input=lambda log, proc, rpc, output: verify_touch(
                       log, proc, rpc, output, live, clipboard=args.clipboard),
                   read_stock=verify_result)
            print(f"UPSTREAM_STOCK_SCHEMATIC model={model} live={live} rotation=ok config=ok builds=3", flush=True)
        if args.clipboard:
            verify_title_clipboard(args, model, original_clipboard)


if __name__ == "__main__":
    main()

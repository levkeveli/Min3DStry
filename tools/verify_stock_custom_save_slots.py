#!/usr/bin/env python3
"""Select two unmodified v160.8 saves on ARM11 and reopen the written slot in Java."""

import argparse
from pathlib import Path
import re
import shutil
import tempfile

from campaign_settings_fixture import stock_console
from verify_native_linked_camera import capture
from verify_upstream_factory_plans import write_movie
from verify_upstream_campaign_launch import write_input_replay
import verify_upstream_singleplayer as sp


STOCK = """
const Fi=Packages.arc.files.Fi, MapIO=Packages.mindustry.io.MapIO, SaveIO=Packages.mindustry.io.SaveIO;
const settings=Packages.arc.Core.settings;
const items=Packages.mindustry.content.Items;
const mode=Packages.mindustry.game.Gamemode;
"""


def create(args, directory):
    directory.mkdir(parents=True)
    for name in ("glacier.msav", "caldera.msav"):
        shutil.copyfile(args.maps / name, directory / name)
    script = STOCK + """
        const save=(mapFile,name,gamemode,copper)=>{
            Vars.logic.reset();
            const map=MapIO.createMap(Fi.get(mapFile),false);
            const rules=map.applyRules(gamemode);
            Vars.world.loadMap(map,rules);
            rules.retainContentFields(Vars.state.rules);
            Vars.state.rules=rules;
            Vars.logic.play();
            Vars.state.rules.defaultTeam.core().items.set(items.copper,copper);
            const file=Fi.get('saves/'+name);
            SaveIO.write(file);
            return SaveIO.getMeta(file).timestamp;
        };
        const first=save('glacier.msav','0.msav',mode.sandbox,17);
        const second=save('caldera.msav','Caldera Test.msav',mode.survival,41);
        if(second<=first) throw 'Unexpected stock slot sort order';
        Vars.logic.reset();
        Vars.world.loadSector(Packages.mindustry.content.SectorPresets.groundZero.sector);
        Vars.logic.play();
        SaveIO.write(Fi.get('saves/sector-serpulo-170.msav'));
        settings.put('save-0-name','Glacier Test');
        settings.forceSave();
        return 'STOCK_CUSTOM_SLOTS_WRITTEN';
    """
    stock_console(args.java, args.server, directory, " ".join(script.splitlines()), "STOCK_CUSTOM_SLOTS_WRITTEN")


def readback(args, save, map_name="Glacier", sandbox=True, copper=17):
    with tempfile.TemporaryDirectory(prefix="m3ds-stock-slot-readback-") as temp:
        root = Path(temp)
        shutil.copyfile(save, root / "saved.msav")
        script = STOCK + f"""
            SaveIO.load(Fi.get('saved.msav'));
            const rules=Vars.state.rules;
            if(String(Vars.state.map.name())!=='{map_name}' || rules.infiniteResources!=={str(sandbox).lower()}
              || rules.sector!=null || rules.defaultTeam.core().items.get(items.copper)!=={copper})
                throw 'Incorrect port slot contents';
            return 'STOCK_CUSTOM_SLOT_REOPENED';
        """
        stock_console(args.java, args.server, root, " ".join(script.splitlines()), "STOCK_CUSTOM_SLOT_REOPENED")


def replay(args, model, fixture, azahar, config, log):
    output = args.output / model
    sd = (output / "virtual-sd").resolve()
    sp.az.stage_legacy_controls(sd)
    directory = sd / "3ds/min3dstry"
    shutil.copytree(fixture / "saves", directory / "saves")
    shutil.copyfile(fixture / "config/settings.bin", directory / "settings.bin")
    saves = directory / "saves"
    shutil.copyfile(fixture / "caldera.msav", saves / "map-export.msav")
    shutil.copyfile(saves / "0.msav", saves / "0.msav-backup.msav")
    (saves / "invalid.msav").write_text("invalid save", encoding="utf-8")

    original = {path: path.read_bytes() if path.is_file() else None for path in (config, log)}
    try:
        config.parent.mkdir(parents=True, exist_ok=True)
        storage = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"}}
        config.write_text(sp.az.patch_qt_config_text((original[config] or b"").decode("utf-8"), storage),
                          encoding="utf-8")
        for name, map_name, copper, save in (("Caldera Test.msav", "Ancient_Caldera", 41, False),
                                             ("0.msav", "Glacier", 17, True)):
            movie = output / (map_name + ".ctm")
            windows = [(0, 24, 1 << 9), (42, 44, 1), (105, 107, sp.KEY_START)]
            if save:
                windows.extend(((32, 34, 1 << 7), (88, 90, sp.KEY_SELECT)))
            write_input_replay(movie, model, windows, 105, b"Min3DStry Stock Saves")
            proc, rpc = sp._launch_azahar(model, args.rom, azahar, config, log, movie)
            try:
                sp._wait_for_log(log, proc, r"UPSTREAM_CUSTOM_GAME_MENU maps=18 saves=2\b", 85)
                sp._wait_for_log(log, proc, rf"UPSTREAM_CUSTOM_GAME_SELECTED source=save file={re.escape(name)}\b", 85)
                sp._wait_for_log(log, proc, rf"UPSTREAM_SP_LOADED source=customgame-save map={map_name} .*\bcopper={copper}\b", 85)
                if save:
                    sp._wait_for_log(log, proc, r"UPSTREAM_SP_SAVED path=.*/saves/0\.msav .*\bcopper=17\b", 90)
                sp._wait_for_log(log, proc, r"UPSTREAM_SP_EXIT\b", 110)
            finally:
                rpc.close()
                sp._stop_proc(proc, azahar)
                (output / (map_name + ".log")).write_bytes(log.read_bytes())
        for other in ("Caldera Test.msav", "sector-serpulo-170.msav"):
            if (saves / other).read_bytes() != (fixture / "saves" / other).read_bytes():
                raise AssertionError(f"Saving Glacier changed the unrelated stock save {other}")
        original_glacier = (fixture / "saves/0.msav").read_bytes()
        if (saves / "0.msav").read_bytes() == original_glacier:
            raise AssertionError("The selected stock Glacier save was not rewritten")
        if (saves / "0.msav-backup.msav").read_bytes() != original_glacier:
            raise AssertionError("The selected slot did not retain its original backup bytes")
        readback(args, saves / "0.msav")
        print(f"[PASS] {model}: both PC saves opened and stock Java reopened the selected write", flush=True)
    finally:
        for path, data in original.items():
            if data is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(data)


def replay_native_session(args, model, fixture, azahar, config, log):
    output = args.output / model
    sd = (output / "virtual-sd").resolve()
    directory = sd / "3ds/min3dstry"
    saves = directory / "saves"
    shutil.copytree(fixture / "saves", saves, ignore=shutil.ignore_patterns("sector-*.msav"))
    shutil.copyfile(fixture / "config/settings.bin", directory / "settings.bin")
    current = directory / "singleplayer-save.msav"
    shutil.copyfile(saves / "0.msav", current)
    (saves / "invalid.msav").write_text("invalid save", encoding="utf-8")
    (directory / "native-view.txt").touch()
    sp.stage_direct_startup(sd)
    original_quick = current.read_bytes()
    target = saves / "Caldera Test.msav"
    original_target = target.read_bytes()
    movie = output / "native-named-save.ctm"
    write_movie(movie, model, seconds=250,
                buttons={70: sp.KEY_START, 86: sp.KEY_A, 94: sp.KEY_B, 102: sp.KEY_A, 193: sp.KEY_START},
                taps={78: (160, 112), 110: (245, 130), 201: (160, 86)})

    original = {path: path.read_bytes() if path.is_file() else None for path in (config, log)}
    try:
        config.parent.mkdir(parents=True, exist_ok=True)
        storage = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"}}
        config.write_text(sp.az.patch_qt_config_text((original[config] or b"").decode("utf-8"), storage),
                          encoding="utf-8")
        proc, rpc = sp._launch_azahar(model, args.rom, azahar, config, log, movie)
        try:
            sp._wait_for_log(log, proc, r"UPSTREAM_SP_LOADED source=save map=Glacier .*copper=17", 125)
            # A lone campaign save takes priority at direct boot. Add it once the regular world is active.
            sector = "sector-serpulo-170.msav"
            shutil.copyfile(fixture / "saves" / sector, saves / sector)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_LOAD open=true campaign=false slots=3", 130)
            capture(rpc, output / "named-save-list.png", (49, 270), 6)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_LOAD confirm=pending", 30)
            capture(rpc, output / "named-save-confirm.png", (49, 306), 6)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_LOAD confirm=cancelled", 30)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_LOAD confirm=accepted", 35)
            loaded = sp._wait_for_log(log, proc,
                r"(?s)UPSTREAM_NATIVE_LOAD confirm=accepted.*?UPSTREAM_SP_LOADED source=load "
                r"map=Ancient_Caldera [^\r\n]*copper=41\b.*?"
                r"UPSTREAM_PAUSE_MENU load=true picker=saves saves=3 file=Caldera Test\.msav\b", 90)
            if loaded.count("UPSTREAM_PAUSE_MENU load=true") != 1:
                raise AssertionError("Only the confirmed load may change the active world")
            sp._wait_for_log(log, proc,
                r"(?s)UPSTREAM_SP_SAVED path=[^\r\n]*/saves/Caldera Test\.msav [^\r\n]*copper=41\b"
                r".*?UPSTREAM_NATIVE_SESSION saved=true", 100)
        finally:
            rpc.close()
            sp._stop_proc(proc, azahar)
            (output / "native-named-save.log").write_bytes(log.read_bytes())
        for name in ("0.msav", "sector-serpulo-170.msav"):
            if (saves / name).read_bytes() != (fixture / "saves" / name).read_bytes():
                raise AssertionError(f"The native Session wrote an unrelated slot: {name}")
        if current.read_bytes() != original_quick:
            raise AssertionError("Saving the selected named slot rewrote the original quick save")
        if target.read_bytes() == original_target:
            raise AssertionError("The selected named slot was never rewritten")
        if (saves / "Caldera Test.msav-backup.msav").read_bytes() != original_target:
            raise AssertionError("The selected slot lost its original PC save backup")
        readback(args, target, "Ancient Caldera", False, 41)
        print(f"[PASS] {model}: native Session loaded and rewrote only the selected PC save", flush=True)
    finally:
        for path, data in original.items():
            if data is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(data)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--maps", type=Path, required=True, help="original default map directory")
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--java", default="java")
    parser.add_argument("--azahar")
    parser.add_argument("--model", choices=("new3ds",), action="append")
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--native-session", action="store_true", help="Load and save through the bottom Session menu")
    parser.add_argument("--portable-profile", type=Path, help="Use the specified Azahar user directory")
    args = parser.parse_args()
    fixture = args.output / "fixture"
    create(args, fixture)
    azahar = sp.az.resolve_azahar_bin(args.azahar)
    if args.portable_profile:
        config = args.portable_profile / "config/qt-config.ini"
        log = args.portable_profile / "log/azahar_log.txt"
    else:
        config, log = sp.az.resolve_azahar_paths(azahar)
    run = replay_native_session if args.native_session else replay
    for model in args.model or ("new3ds",):
        run(args, model, fixture, azahar, config, log)


if __name__ == "__main__":
    main()

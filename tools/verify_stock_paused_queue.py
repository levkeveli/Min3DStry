#!/usr/bin/env python3
"""Exercise the unmodified stock server's queue replacement on pause and resume."""

import argparse
from pathlib import Path
from tempfile import TemporaryDirectory

from verify_upstream_factory_plans import start_server, stock_command
from verify_upstream_live_net import stop, wait_for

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


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--java", default="java")
    parser.add_argument("--port", type=int, default=16737)
    args = parser.parse_args()
    args.server = args.server.resolve()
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

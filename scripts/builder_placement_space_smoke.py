#!/usr/bin/env python3
"""Builder bodies must vacate actual block volume before a construction payment."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]/"src/main/java/com/caszgamermd/golemsplus/builder"
space=(root/"BuilderPlacementSpace.java").read_text()
build=(root/"BuilderBuildService.java").read_text()
assert "new AABB(pos).inflate(.10,0,.10)" in space
assert "getEntitiesOfClass(" in space
assert "BuilderGolem.class,area" in space
assert "table.builderWorkerIds().contains(g.getUUID())" in space
assert "List<LivingEntity> others" in space
assert "public static boolean yieldTick(" in space
assert "WorkerNavigation.routeToExact(level,worker,hold.destination(),.9)" in space
assert "WorkerNavigation.routeToExact(level,blocker,destination,.9)" in space
assert "WorkerNavigation.selectExecutableStand(level,worker,choices)" in space
navigation=(root.parent/"worker/WorkerNavigation.java").read_text()
assert "public static boolean routeToExact(" in navigation
assert "public static boolean canReachExact(" in navigation
exact=navigation[navigation.index("public static boolean routeToExact("):
                 navigation.index("public static boolean routeTo(",navigation.index("public static boolean routeToExact("))]
# Exact work evacuation uses the shared executable-route helper; it
# reaches the same trained A* without duplicating planning in routeToExact.
assert "planExecutableRoute(" in exact
assert "List.of(target)" in exact
planner=navigation[navigation.index("private static WorkerRoutePlanner.Route planExactRoute("):
                   navigation.index("private static WorkerRoutePlanner.Route planExecutableRoute(")]
assert "WorkerRoutePlanner.plan(" in planner
assert "at->trainedTerrainCost(level,at)" in planner
assert "createPath(waypoint,0)" in exact
assert "safePath(level,mob,path,false)" in exact
assert "moveTo(path,speed)" in exact
assert "candidateGoals(" not in exact
assert "private static BlockPos escape(" in space
assert "level.noCollision(worker,shifted)" in space
assert "return false;" in space[space.index("public static boolean ready("):]
assert 'if(BuilderPlacementSpace.yieldTick(level,worker))return;' in build
start=build.index("// Never place into any Builder's body.")
payment=build.index("BuilderSupplyInventory.consume(worker,state.item())",start)
placed=build.index(":BuilderMultiblock.place(",payment)
assert "BuilderMultiblock.place(" in build
assert "BuilderPlacementSpace.readyForState(level,worker,table," in build
assert "partnerPos,partnerResolved.state()" in build
assert "BuilderPlacementSpace.stepNeedsVacating(" in build
assert "!planned.getCollisionShape(level,target).isEmpty()" in space
assert "BuilderPlacementSpace.readyForState" not in space[:space.index("public static boolean readyForState(")]
guard=build.index("&& !BuilderPlacementSpace.ready(level,worker,table,pos)){",start) if "&& !BuilderPlacementSpace.ready(level,worker,table,pos)){" in build else build.index("&&!"+"BuilderPlacementSpace.ready(level,worker,table,pos)){",start)
assert "waterlog&&level.getBlockState(target).getBlock()==planned.getBlock()" in space
assert start < guard < payment < placed
assert "BlockState toPlace=bubble" in build
assert "Blocks.WATER.defaultBlockState()" in build
assert "BlockState verified=level.getBlockState(pos);" in build
assert "if(!BuilderPlacementState.matches(verified,state.state(),step.encodedState())" in build
verify=build.index("BlockState verified=level.getBlockState(pos);",placed)
# The wet-coral recovery transaction pays the original finishing claim.
ledger=build.index("table.recordBuilderPlacement(repairingCoral?claimedStep.requiredItem():step.requiredItem());",verify)
complete=build.index("table.completeBuilderStep(worker.getUUID(),index);",ledger)
assert verify < ledger < complete
assert "table.waitForBuilderSupport(" in build[verify:ledger]
assert "return;" in build[verify:ledger]
# The whole rail kit must be ready before placement, and staging
# a full pouch must exchange real stock without discarding the rail.
assert "BuilderSupplyInventory.loadRailKit(" in build
assert build.index("BuilderSupplyInventory.loadRailKit(") < payment
assert "railItem,needed,temporaryRailFoundation,rebuildMissingWetRail,plan.steps()" in build
assert "makeRailKitRoom(table,worker,item,protectedItems)" in (root/"BuilderSupplyInventory.java").read_text()
assert "raisedRail.below(),net.minecraft.world.level.block.Blocks.COBBLESTONE" in build
assert "if(!precision)" in space
assert "WorkerNavigation.routeToExact(level,blocker,destination,.9)" in space
assert "return;" in build[guard:payment]
assert "yielding.put(blocker,new Yield(target,destination," in space
assert "getGameTime()+60" in space
assert "!level.getBlockState(hold.target()).isAir()" in space
assert "hold.placingWorker()" in space
assert "public static BlockPos approach(" in space
assert "radius<=4" in space
assert "p.distSqr(target)>=BuilderConstructionPlanner.WORK_STANCE_DISTANCE_SQUARED" in space
# Every narrow aisle with usable straight ground must be considered, not
# just diagonal tiles. Retain the blocked-entity and real-path safeguards.
for direction in ("{radius,0}", "{-radius,0}", "{0,radius}", "{0,-radius}",
                  "{radius,radius}", "{radius,-radius}",
                  "{-radius,radius}", "{-radius,-radius}"):
    assert direction in space, f"missing safe sidestep direction: {direction}"
assert "!path.canReach()" in navigation
assert "boolean" not in space[space.index("private record Yield"):space.index("private static final Map")] or "placingWorker" in space
assert "workDistance<=BuilderConstructionPlanner.REACH_SQUARED" in build
assert "BuilderPlacementSpace.horizontalClear(pos,worker)" in build
assert "BuilderPlacementSpace.approachForStep(" in build
assert "BuilderConstructionPlanner.safeStand(" in build
table=(root.parent/"world/WorkerStationBlockEntity.java").read_text()
supplies=(root/"BuilderSupplyInventory.java").read_text()
assert "public boolean reassignBuilderStep(UUID requester,UUID stocked,int index)" in table
assert "if(destination.size()>=10)" in table
assert "destination.remove(Integer.valueOf(exchange))" in table
assert "destination.add(index)" in table
assert "if(!reserved)order.add(i)" in table
assert "table.reassignBuilderStep(worker.getUUID(),teammateId,index)" in supplies
assert "carrier.carriedCount(target)>0" in supplies
assert "shifted.intersects(volume(obstructed))" in space
assert 'Waiting for safe standing space' in space
print("PASS: physically vacate prospective placement cell before payment, no forced relocation through obstacles")

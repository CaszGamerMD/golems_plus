package com.caszgamermd.golemsplus.builder;

import com.caszgamermd.golemsplus.world.WorkerStationBlockEntity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Physical, server-authorized site-preparation phase.
 *
 * Exact-air jobs clear the entire site first. Large solid-only upward
 * jobs may clear a bounded active slice before each construction phase. Existing blocks that already
 * match the blueprint are preserved. Nothing outside a selected Litematica
 * region is touched; chests, protection, fluids and player structures with
 * inventories remain protected by BuilderClearance.
 */
public final class BuilderSiteClearance {
    public record Target(BlockPos pos,String state){}
    private static final int MAX_CHECKS_PER_TICK=128;
    private BuilderSiteClearance(){}

    public static List<Target> targets(LitematicFileReader.Schematic schematic,
                                       BuildSite site) {
        // Multiple Litematica regions can overlap. The last region wins as
        // in-world placement semantics; never clear the same coordinate
        // twice, and never clear outside the exact imported palette.
        LinkedHashMap<BlockPos,String> positions=new LinkedHashMap<>();
        for(var block:schematic.airBlocks()){
            var pos=site.locate(new BuilderMaterialPlan.Placement(
                    block.x(),block.y(),block.z(),block.state(),null));
            positions.put(new BlockPos(pos.x(),pos.y(),pos.z()),"minecraft:air");
        }
        // Keep the same indexed targets, but never excavate deferred field
        // crops or demand a tilling action at a farmland source position.
        var farmland=new java.util.HashSet<BuilderMultiblock.Cell>();
        for(var block:schematic.blocks())if(BuilderFarmSoil.farmland(block))
            farmland.add(BuilderMultiblock.cell(block));
        for(var block:schematic.blocks()){
            var pos=site.locate(new BuilderMaterialPlan.Placement(
                    block.x(),block.y(),block.z(),block.state(),null));
            String state=BuilderNaturalTargets.skip(block.state())||BuilderFarmSoil.fieldCrop(block.state())&&farmland.contains(
                            new BuilderMultiblock.Cell(block.x(),block.y()-1,block.z()))?
                            "golems_plus:skip":block.state();
            positions.put(new BlockPos(pos.x(),pos.y(),pos.z()),state);
        }
        List<Target> result=new ArrayList<>(positions.size());
        positions.forEach((p,v)->result.add(new Target(p,v)));
        result.sort(Comparator.comparingInt(t->t.pos().getY()));
        return List.copyOf(result);
    }

    /** Exclusive upper index in the immutable ascending-Y target list. */
    public static int endThroughY(List<Target> plan,int y){
        int lo=0,hi=plan.size();
        while(lo<hi){
            int mid=(lo+hi)>>>1;
            if(plan.get(mid).pos().getY()<=y)lo=mid+1;else hi=mid;
        }
        return lo;
    }
    /** Read-only verification of loaded air and excluded targets.
     * Never destroy blocks, force-load, or overtake a physical claim. */
    static int fastEmptyPrefix(ServerLevel world,WorkerStationBlockEntity table,
            List<Target> plan,int limit,int budget){
        if(!table.builderClearClaimsEmpty())return 0;
        int start=table.builderClearCursor(),i=start,reads=0,virtual=0;
        int end=Math.min(limit,plan.size());
        if(table.builderHeightMode()==BuilderMaterialRules.FROM_Y_UP)
            i=Math.max(i,Math.min(end,endThroughY(plan,table.builderStartY()-1)));
        while(i<end&&reads<budget&&virtual<65536){
            var cell=plan.get(i);
            if("golems_plus:skip".equals(cell.state())){i++;virtual++;continue;}
            reads++;
            if(!world.hasChunkAt(cell.pos())||!world.getBlockState(cell.pos()).isAir())break;
            i++;
        }
        if(i>start)table.advanceVerifiedBuilderClearancePrefix(start,i);
        return i-start;
    }

    /** Every assigned non-courier Builder can verify and clear distinct
     * schematic cells. The Planning Table allocates per-worker claims, so
     * the saved head cursor advances only over positively verified cells.
     * There is no shared single cleaner and no ability to clear a cell
     * another Builder already owns.
     */
    public static boolean tick(ServerLevel world,BuilderGolem worker,
            WorkerStationBlockEntity table,ServerPlayer owner,List<Target> plan,
            List<BuilderConstructionPlan.Step> construction){
        // Large excluded basement runs are bookkeeping only. Do not
        // burn the physical verification budget or request worker travel.
        table.skipBuilderClearancePrefix(plan);
        if(table.builderClearCursor()>=plan.size())return true;
        int checks=0;
        while(checks++<MAX_CHECKS_PER_TICK){
            // A second virtual run reached after physical verification is
            // handled next tick. Keep the total server work bounded.
            if(table.builderClearCursor()>=plan.size())return true;
            if("golems_plus:skip".equals(plan.get(table.builderClearCursor()).state()))return false;
            int index=table.claimBuilderClear(worker.getUUID(),plan.size());
            if(index<0)return table.builderClearCursor()>=plan.size();
            Target step=plan.get(index);
            if(step.state().equals("golems_plus:skip")
                    ||BuilderMultiblock.blockId(BuilderPistonWork.original(step.state())).equals("minecraft:piston_head")
                    ||BuilderNaturalTargets.skip(step.state())){
                table.completeBuilderClear(worker.getUUID(),index,false);
                continue;
            }
            BlockPos pos=step.pos();
            if(!world.hasChunkAt(pos))
                BuilderChunkTickets.destination(world,worker,pos);
            if(!world.hasChunkAt(pos)){
                table.setProblem("CLEARING: loading construction chunk "+pos);
                return false;
            }
            // Air is already clear. Do not route a Builder, equip a tool,
            // check removal permissions, or attempt to destroy the cell.
            // Still verify schematic AIR cells: a non-air obstruction in
            // one of those cells MUST be removed before building.
            BlockState existing=world.getBlockState(pos);
            if(existing.isAir()){
                table.completeBuilderClear(worker.getUUID(),index,false);
                continue;
            }
            if(!world.mayInteract(owner,pos)){
                table.setProblem("CLEARING: protected site location "+pos);
                return false;
            }
            BlockState expected=Blocks.AIR.defaultBlockState();
            // The vegetation toggle skips only S C H E M A T I C plant
            // placements. Clearing stays fully active: if a flower, crop,
            // snow layer or other block occupies this ignored position,
            // remove that obstruction rather than preserving it because
            // it happens to match the original blueprint.
            boolean ignoredPlant=table.builderIgnorePlants()
                    &&BuilderVegetation.ignoreSchematicState(step.state());
            if(!ignoredPlant&&!step.state().equals("minecraft:air")){
                String raw=BuilderPistonWork.original(step.state());
                if(BuilderDeferredState.flowing(raw)){
                    var flow=BuilderBlockResolver.expectedState(raw,
                            BuildSite.Rotation.values()[table.builderRotation()/90],
                            BuildSite.Mirror.values()[table.builderMirror()]);
                    if(flow!=null&&existing.equals(flow)){
                        table.completeBuilderClear(worker.getUUID(),index,false);
                        continue;
                    }
                }
                var resolved=BuilderBlockResolver.resolve(BuilderPistonWork.neutral(raw),
                        BuildSite.Rotation.values()[table.builderRotation()/90],
                        BuildSite.Mirror.values()[table.builderMirror()]);
                if(resolved==null&&BuilderMultiblock.blockId(raw).equals("minecraft:piston_head")){
                    var physical=BuilderBlockResolver.expectedState(raw,
                            BuildSite.Rotation.values()[table.builderRotation()/90],
                            BuildSite.Mirror.values()[table.builderMirror()]);
                    if(physical!=null&&existing.equals(physical)){
                        table.completeBuilderClear(worker.getUUID(),index,false);
                        continue;
                    }
                }
                if(resolved==null){
                    // Never destroy an obstruction we cannot subsequently
                    // rebuild. Report the precise state, retaining its
                    // claimed cell for player/mod review.
                    table.setProblem("CLEARING: unsupported schematic state "+
                            step.state()+" at "+pos);
                    return false;
                }
                expected=resolved.state();
            }
            boolean dryWaterlog=BuilderWaterPass.isWaterlogged(step.state());
            var dryExpected=dryWaterlog?BuilderBlockResolver.resolve(
                    BuilderWaterPass.dryState(step.state()),
                    BuildSite.Rotation.values()[table.builderRotation()/90],
                    BuildSite.Mirror.values()[table.builderMirror()]):null;
            if(BuilderPlacementState.matches(existing,expected,step.state())
                    ||BuilderWaterPass.isBubbleColumn(step.state())
                        &&existing.is(Blocks.WATER)
                    ||dryExpected!=null&&BuilderPlacementState.matches(
                            existing,dryExpected.state())){
                // A saved wall/stair shape may have recomputed when nearby
                // blocks were placed. It is still an existing correct
                // schematic block, never an obstruction to tear down.
                table.completeBuilderClear(worker.getUUID(),index,false);
                continue;
            }
            // Leave source or flowing liquid for the paid placement itself.
            // No preemptive draining or clearing of schematic air cells.
            if(BuilderFluidObstruction.displaceable(existing,expected)){
                table.completeBuilderClear(worker.getUUID(),index,false);
                continue;
            }
            BuilderChunkTickets.destination(world,worker,pos);
            boolean surfaceSnow=existing.is(Blocks.SNOW);
            if(!BuilderFlight.enabled(worker)&&!surfaceSnow&&pos.getY()-worker.getY()>2.5){
                var reach=BuilderGrappleAccess.reach(world,worker,table,pos);
                if(reach!=BuilderGrappleAccess.Result.READY){
                    if(reach==BuilderGrappleAccess.Result.NEED_HOOK)
                        table.setProblem("CLEARING: needs physical Grapple Hook "+pos);
                    else if(reach==BuilderGrappleAccess.Result.NO_SAFE_ANCHOR)
                        table.setProblem("CLEARING: no safe grapple anchor "+pos);
                    return false;
                }
            }
            var status=BuilderClearance.clear(
                    world,worker,table,owner,pos,existing);
            if(status==BuilderClearance.Result.CLEARED)
                table.completeBuilderClear(worker.getUUID(),index,true);
            return false; // Only one destructive action per worker tick.
        }
        return table.builderClearCursor()>=plan.size();
    }
}

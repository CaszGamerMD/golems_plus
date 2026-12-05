package com.caszgamermd.golemsplus.builder;

import java.util.*;
import java.util.function.IntPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** A local water barrier, independent of work zones and scheduling Y.
 * Check direct neighbors and the local planned downstream flow corridor.
 * Overhead blocks and distant unrelated construction never gate water placement. Planned air,
 * generated piston heads and other fluid actions cannot create cycles.
 * Waterlogged hosts use their separate dry placement step. */
public final class BuilderWaterNeighborhood {
    private record DryCell(int index,String state){}
    private record Neighbor(BlockPos pos,DryCell cell){}
    private final Map<BlockPos,DryCell> dry=new HashMap<>();
    private final List<List<Neighbor>> requirements;
    private final Set<BlockPos> waterCorridor=new HashSet<>();
    private final Map<BuilderConstructionPlan.Step,List<Neighbor>> cached=new HashMap<>();
    // Bounded by vanilla horizontal source reach and a small downward lookahead.
    // This is not a fluid simulation; the schematic provides the corridor.
    private static final int MAX_HORIZONTAL=7, MAX_DROP=4;
    public BuilderWaterNeighborhood(List<BuilderConstructionPlan.Step> steps){
        for(int i=0;i<steps.size();i++){
            var step=steps.get(i);
            if(!step.ignorePlant()&&plainWater(step.encodedState()))
                waterCorridor.add(new BlockPos(step.x(),step.y(),step.z()));
            if(step.ignorePlant()||BuilderWaterPass.isWaterStep(step.encodedState())
                    ||BuilderWaterPass.livingWetCoral(step.encodedState())
                    ||BuilderDeferredState.verification(step.encodedState()))continue;
            dry.put(new BlockPos(step.x(),step.y(),step.z()),new DryCell(i,step.encodedState()));
            if(step.companion()!=null){
                var c=step.companion();
                dry.put(new BlockPos(c.x(),c.y(),c.z()),new DryCell(i,c.encodedState()));
            }
        }
        requirements=new ArrayList<>(steps.size());
        for(var step:steps){
            List<Neighbor> required=releasesWater(step)?neighbors(step):List.of();
            requirements.add(required);
            if(releasesWater(step))cached.put(step,required);
        }
    }
    public static boolean releasesWater(BuilderConstructionPlan.Step step){
        return !step.ignorePlant()&&(BuilderWaterPass.isWaterStep(step.encodedState())
                ||BuilderWaterPass.livingWetCoral(step.encodedState()))
                &&!BuilderDeferredState.verification(step.encodedState());
    }
    private static boolean plainWater(String state){
        if(BuilderDeferredState.flowVerification(state))
            return state.startsWith("golems_plus:flow_verify|minecraft:water[");
        return "minecraft:water".equals(state)||state.startsWith("minecraft:water[");
    }
    private static boolean releasesPlainWater(BuilderConstructionPlan.Step step){
        String state=step.encodedState();
        return plainWater(state)||BuilderWaterPass.isWaterlogPass(state)
                ||BuilderWaterPass.isBubbleColumn(state)||BuilderWaterPass.livingWetCoral(state);
    }
    private List<Neighbor> required(BuilderConstructionPlan.Step step){
        var existing=cached.get(step);
        // Effective repair steps can differ from their original indexed step.
        return existing!=null?existing:neighbors(step);
    }
    private List<Neighbor> neighbors(BuilderConstructionPlan.Step step){
        BlockPos pos=new BlockPos(step.x(),step.y(),step.z());
        var result=new LinkedHashSet<Neighbor>();
        for(Direction side:Direction.values()){
            if(side==Direction.UP)continue;
            BlockPos adjacent=pos.relative(side);
            DryCell cell=dry.get(adjacent);
            if(cell!=null)result.add(new Neighbor(adjacent,cell));
        }
        if(BuilderWaterPass.isWaterlogPass(step.encodedState())){
            DryCell host=dry.get(pos);
            if(host!=null)result.add(new Neighbor(pos,host));
        }
        // Follow ONLY planned water cells, never arbitrary air. When a water
        // floor or gate several blocks downstream is unfinished, early flow
        // can fall through it and destroy already completed lower layers.
        // All requirements are at/below this source, so no future-Y cycles.
        if(releasesPlainWater(step)&&!waterCorridor.isEmpty()){
            var visited=new HashSet<BlockPos>();
            var pending=new ArrayDeque<BlockPos>();
            visited.add(pos);pending.add(pos);
            while(!pending.isEmpty()){
                BlockPos at=pending.removeFirst();
                for(Direction side:Direction.values()){
                    if(side==Direction.UP)continue;
                    BlockPos next=at.relative(side);
                    DryCell boundary=dry.get(next);
                    if(boundary!=null)result.add(new Neighbor(next,boundary));
                    if(Math.abs(next.getX()-pos.getX())+Math.abs(next.getZ()-pos.getZ())>MAX_HORIZONTAL
                            ||pos.getY()-next.getY()>MAX_DROP)continue;
                    if(waterCorridor.contains(next)&&visited.add(next))pending.addLast(next);
                }
            }
        }
        return List.copyOf(result);
    }
    public boolean ready(int index,IntPredicate completed){
        for(var neighbor:requirements.get(index))
            if(!completed.test(neighbor.cell().index()))return false;
        return true;
    }
    public boolean ready(BuilderConstructionPlan.Step step,IntPredicate completed){
        if(!releasesWater(step))return true;
        for(var neighbor:required(step))
            if(!completed.test(neighbor.cell().index()))return false;
        return true;
    }
    /** Terminal diagnostics only: name the first missing physical barrier.
     * Keep all live placement gates unchanged. */
    String describePhysicalBlocker(Level world,BuilderConstructionPlan.Step step,
            BuildSite.Rotation rotation,BuildSite.Mirror mirror){
        if(!releasesWater(step))return "not a water release";
        for(var neighbor:required(step)){
            if(!world.hasChunkAt(neighbor.pos()))return "unloaded "+neighbor.pos();
            BlockState expected=BuilderBlockResolver.expectedState(neighbor.cell().state(),rotation,mirror);
            if(expected==null)return "unresolved "+neighbor.cell().state()+" at "+neighbor.pos();
            BlockState actual=world.getBlockState(neighbor.pos());
            boolean match=BuilderPlacementState.flexibleSoil(expected)
                    ?BuilderPlacementState.matches(actual,expected):actual.getBlock()==expected.getBlock()
                        ||releasesPlainWater(step)&&BuilderWaterPass.deadCoralBlockMatches(actual,expected);
            if(!match)return "barrier "+neighbor.pos()+" expected="+expected+" actual="+actual;
        }
        return "no downstream barrier mismatch";
    }
    /** Recheck the live block type at the actual write location. A paid
     * wall that was washed out or pushed away is not a physical barrier.
     * Dynamic redstone properties and waterlogging of neighbors are fine. */
    public boolean physicallyReady(Level world,BuilderConstructionPlan.Step step,
            BuildSite.Rotation rotation,BuildSite.Mirror mirror){
        if(!releasesWater(step))return true;
        for(var neighbor:required(step)){
            if(!world.hasChunkAt(neighbor.pos()))return false;
            BlockState expected=BuilderBlockResolver.expectedState(neighbor.cell().state(),rotation,mirror);
            if(expected==null)return false;
            BlockState actual=world.getBlockState(neighbor.pos());
            if(BuilderPlacementState.flexibleSoil(expected)){
                if(!BuilderPlacementState.matches(actual,expected))return false;
            }else if(actual.getBlock()!=expected.getBlock()
                    &&!(releasesPlainWater(step)&&BuilderWaterPass.deadCoralBlockMatches(actual,expected)))return false;
        }
        if(BuilderWaterPass.isWaterlogPass(step.encodedState())){
            var host=BuilderBlockResolver.expectedState(BuilderWaterPass.dryState(
                    BuilderWaterPass.originalState(step.encodedState())),rotation,mirror);
            if(host==null||!world.hasChunkAt(new BlockPos(step.x(),step.y(),step.z()))
                    ||world.getBlockState(new BlockPos(step.x(),step.y(),step.z())).getBlock()!=host.getBlock())return false;
        }
        return true;
    }
}

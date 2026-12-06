package com.caszgamermd.golemsplus.builder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Immutable verified plan from a file and exact placed Litematica anchor. */
public final class BuilderConstructionPlan {
    /** The second physical cell of a single item-backed object.
     * This is verified as part of the primary step; it is never a job. */
    public record Companion(int x,int y,int z,String encodedState) {}
    public record Step(int x,int y,int z,String encodedState,String requiredItem,
            boolean ignorePlant,Companion companion){
        public Step(int x,int y,int z,String encodedState,String requiredItem){
            this(x,y,z,encodedState,requiredItem,false,null);
        }
        public Step(int x,int y,int z,String encodedState,String requiredItem,
                boolean ignorePlant){
            this(x,y,z,encodedState,requiredItem,ignorePlant,null);
        }
    }
    public record Result(List<Step> steps,Map<String,Long> required,
                         Set<String> unsupported){
        public Result{
            steps=List.copyOf(steps);required=Map.copyOf(required);
            unsupported=Set.copyOf(unsupported);
        }
    }
    private BuilderConstructionPlan(){}
    public static Result create(LitematicFileReader.Schematic schematic,BuildSite site){
        return create(schematic,site,false);
    }
    public static Result create(LitematicFileReader.Schematic schematic,
            BuildSite site,boolean ignorePlants){
        if(schematic.blocks().size()>BuilderPlacementSnapshot.MAX_NON_AIR)
            throw new IllegalArgumentException("At most 500,000 occupied blocks per build");
        List<Step> steps=new ArrayList<>();
        Map<String,Long> quantities=new LinkedHashMap<>();
        java.util.Set<String> unsupported=new java.util.LinkedHashSet<>();
        // Low-to-high, with a SECOND water phase on each Y. Even another
        // Builder's water source must wait until every dry cell is finished.
        var blocks=new ArrayList<>(BuilderHopperMarkers.replace(schematic.blocks()));
        blocks.sort(java.util.Comparator.comparingInt(LitematicFileReader.Block::y));
        // Pair only exact, reciprocal parts in this imported schematic.
        // A solitary upper half or incomplete primary is an unsupported
        // object, never a free item or an invisible completed task.
        var byCell=new HashMap<BuilderMultiblock.Cell,LitematicFileReader.Block>();
        for(var b:blocks)byCell.put(BuilderMultiblock.cell(b),b);
        // Valid piston pairs retain both original indexed cells. Place
        // the paid base retracted; its generated head is not a construction task.
        var pistonBases=new HashSet<BuilderMultiblock.Cell>();
        for(var b:blocks){
            var head=BuilderPistonWork.pairedHead(b,byCell);
            if(head!=null){
                pistonBases.add(BuilderMultiblock.cell(b));
            }
        }
        var companions=new HashMap<BuilderMultiblock.Cell,LitematicFileReader.Block>();
        var pairedSecondaries=new HashSet<BuilderMultiblock.Cell>();
        for(var b:blocks){
            if(!BuilderMultiblock.isPrimary(b.state()))continue;
            var where=BuilderMultiblock.companionCell(b);
            var other=where==null?null:byCell.get(where);
            if(other!=null&&BuilderMultiblock.matchingPair(b.state(),other.state())){
                companions.put(BuilderMultiblock.cell(b),other);
                pairedSecondaries.add(where);
            }
        }
        // Registry/state parsing is identical for repeated palette states.
        // Cache successes AND unsupported states per immutable transform.
        var resolvedStates=new HashMap<String,java.util.Optional<BuilderBlockResolver.Resolved>>();
        java.util.function.Function<String,BuilderBlockResolver.Resolved> resolve=state->
                resolvedStates.computeIfAbsent(state,key->java.util.Optional.ofNullable(
                        BuilderBlockResolver.resolve(key,site.rotation(),site.mirror()))).orElse(null);
        for(var b:blocks){
            if(pairedSecondaries.contains(BuilderMultiblock.cell(b)))continue;
            boolean incompletePair=(BuilderMultiblock.isPrimary(b.state())
                    ||BuilderMultiblock.isSecondary(b.state()))
                    &&!companions.containsKey(BuilderMultiblock.cell(b));
            boolean pistonHead=BuilderMultiblock.blockId(b.state()).equals("minecraft:piston_head");
            // Keep the saved index, but never require a generated head.
            boolean deferredCrop=BuilderFarmSoil.fieldCrop(b.state())
                    &&BuilderFarmSoil.farmland(byCell.get(new BuilderMultiblock.Cell(b.x(),b.y()-1,b.z())));
            boolean permanentlyIgnored=pistonHead||deferredCrop||BuilderNaturalTargets.skip(b.state());
            boolean ignored=permanentlyIgnored
                    ||ignorePlants&&BuilderVegetation.ignoreSchematicState(b.state());
            // Optional filters change eligibility, NEVER the saved claim
            // sequence. Resolve the same waterlog companion as the unfiltered
            // import even when both actions will be virtual completions.
            boolean waterlogged=!permanentlyIgnored&&BuilderWaterPass.isWaterlogged(b.state());
            // Preserve farmland intent in the indexed step; the resolver supplies dirt.
            // Live coral needs water from its very first world update.
            // Retain the ordinary two claim indices; the second simply
            // verifies the already waterlogged host.
            String dry=waterlogged&&!BuilderWaterPass.livingWetCoral(b.state())
                    ?BuilderWaterPass.dryState(b.state()):b.state();
            boolean verifyPiston=pistonHead;
            boolean verifyFlow=BuilderDeferredState.flowing(dry);
            if(pistonBases.contains(BuilderMultiblock.cell(b)))dry=BuilderPistonWork.neutral(dry);
            var resolved=permanentlyIgnored||incompletePair?null:
                    resolve.apply(dry);
            if(waterlogged&&resolve.apply(b.state())==null)resolved=null;
            var world=site.locate(new BuilderMaterialPlan.Placement(
                    b.x(),b.y(),b.z(),b.state(),resolved==null?null:
                    net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(resolved.item()).toString()));
            if(world.y()<-64||world.y()>511)
                throw new IllegalArgumentException("Placement exceeds supported world height");
            if(resolved==null&&!ignored&&!verifyPiston&&!verifyFlow)unsupported.add(b.state());
            String item=resolved==null||ignored?null:
                    net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(resolved.item()).toString();
            Companion companion=null;
            var other=companions.get(BuilderMultiblock.cell(b));
            if(other!=null){
                var second=site.locate(new BuilderMaterialPlan.Placement(
                        other.x(),other.y(),other.z(),other.state(),null));
                if(second.y()<-64||second.y()>511)
                    throw new IllegalArgumentException("Multiblock partner outside world height");
                companion=new Companion(second.x(),second.y(),second.z(),other.state());
            }
            // Incomplete objects are explicitly unsupported; never
            // silently construct half a door/bed/plant and call it done.
            String encoded=verifyPiston?BuilderPistonWork.verificationStep(dry):
                    verifyFlow?BuilderDeferredState.flowStep(dry):
                    incompletePair&&!permanentlyIgnored?"golems_plus:unpaired_multiblock|"+dry:dry;
            // Each paired item creates ONE claim, ONE material demand and
            // ONE completion entry; the companion is verified on placement.
            steps.add(new Step(world.x(),world.y(),world.z(),
                    encoded,item,ignored,companion));
            if(item!=null)quantities.merge(item,1L,Long::sum);
            // Before the exact fire-ID filter fix these live fire corals
            // were unsupported and occupied ONE saved index. Their paid
            // placement already includes water (the ordinary living coral
            // path), so do not insert a redundant finishing index into
            // existing HAND jobs.
            boolean singleWetFireCoral=BuilderWaterPass.livingWetCoral(b.state())
                    &&BuilderMultiblock.blockId(b.state()).startsWith("minecraft:fire_coral");
            if(waterlogged&&resolved!=null&&!singleWetFireCoral){
                steps.add(new Step(world.x(),world.y(),world.z(),
                        BuilderWaterPass.waterlog(b.state()),
                        ignored?null:BuilderWaterPass.WATER_BUCKET,ignored));
                if(!ignored)quantities.merge(BuilderWaterPass.WATER_BUCKET,1L,Long::sum);
            }
        }
        steps.sort(java.util.Comparator.comparingInt(Step::y)
                .thenComparingInt(s->BuilderWaterPass.isWaterStep(s.encodedState())?1:0));
        if(steps.size()>BuilderPlacementSnapshot.MAX_STEPS)
            throw new IllegalArgumentException("At most 750,000 construction steps per build");
        for(String id:java.util.List.copyOf(quantities.keySet()))
            if(BuilderBlockResolver.reusableSupply(id))quantities.put(id,1L);
        return new Result(steps,quantities,unsupported);
    }
}

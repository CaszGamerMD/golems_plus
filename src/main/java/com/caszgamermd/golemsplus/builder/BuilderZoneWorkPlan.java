package com.caszgamermd.golemsplus.builder;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Compiles the COMPLETE placed schematic into ordered, disjoint per-worker
 * tasks ONCE. Runtime work orders are only material-staging windows into
 * these plans, not repeated global assignment decisions.
 *
 * The original construction steps already have their required lower-first
 * Y order; keep it, including same-layer supporting cells. Each worker's
 * subsequent route, stock and placement state is independent.
 */
public final class BuilderZoneWorkPlan {
    private final Map<UUID,List<Integer>> byWorker;
    private final List<UUID> roster;

    private BuilderZoneWorkPlan(List<UUID> roster,Map<UUID,List<Integer>> data){
        this.roster=List.copyOf(roster);
        var immutable=new LinkedHashMap<UUID,List<Integer>>();
        data.forEach((id,list)->immutable.put(id,List.copyOf(list)));
        this.byWorker=Map.copyOf(immutable);
    }
    public List<UUID> roster(){return roster;}
    public List<Integer> steps(UUID worker){
        return byWorker.getOrDefault(worker,List.of());
    }
    /** Material staging follows the chosen frontier, not schematic index
     * order. Keep only the closest bounded batch; no route probes here. */
    public static List<Integer> nearbyBatch(List<BuilderConstructionPlan.Step> steps,
            List<Integer> zone,int seed,int limit,java.util.function.IntPredicate eligible){
        var result=new ArrayList<Integer>();
        if(limit<=0||seed<0||seed>=steps.size())return result;
        result.add(seed);
        if(limit==1)return result;
        var anchor=steps.get(seed);
        java.util.Comparator<Integer> nearest=java.util.Comparator
                .<Integer>comparingDouble(i->distanceSquared(steps.get(i),anchor))
                .thenComparingInt(Integer::intValue);
        var bounded=new java.util.PriorityQueue<Integer>(nearest.reversed());
        for(int idx:zone){
            if(idx==seed||idx<0||idx>=steps.size()||!eligible.test(idx))continue;
            if(bounded.size()<limit-1)bounded.add(idx);
            else if(nearest.compare(idx,bounded.peek())<0){
                bounded.poll();bounded.add(idx);
            }
        }
        var local=new ArrayList<>(bounded);
        local.sort(nearest);
        result.addAll(local);
        return result;
    }
    private static double distanceSquared(BuilderConstructionPlan.Step a,BuilderConstructionPlan.Step b){
        double x=(double)a.x()-b.x(),y=(double)a.y()-b.y(),z=(double)a.z()-b.z();
        return x*x+y*y+z*z;
    }
    public static BuilderZoneWorkPlan compile(
            List<BuilderConstructionPlan.Step> steps,
            BuilderZones.Layout footprint,List<UUID> activeWorkers){
        return compile(steps,footprint,activeWorkers,false);
    }
    public static BuilderZoneWorkPlan compile(
            List<BuilderConstructionPlan.Step> steps,
            BuilderZones.Layout footprint,List<UUID> activeWorkers,
            boolean downward){
        if(steps==null||footprint==null||activeWorkers==null)
            throw new IllegalArgumentException("Builder plan missing");
        if(activeWorkers.isEmpty()||activeWorkers.size()>8)
            throw new IllegalArgumentException("Builder plan needs 1 to 8 workers");
        if(activeWorkers.stream().distinct().count()!=activeWorkers.size())
            throw new IllegalArgumentException("Duplicate builder in crew");
        var data=new LinkedHashMap<UUID,List<Integer>>();
        for(UUID id:activeWorkers)data.put(id,new ArrayList<>());
        int crew=activeWorkers.size(),columns=footprint.columns(crew),rows=crew/columns;
        long width=(long)footprint.maxX()-footprint.minX()+1,depth=(long)footprint.maxZ()-footprint.minZ()+1;
        for(int index=0;index<steps.size();index++){
            var step=steps.get(index);
            // Same rectangular partition as Layout.zone, with geometry
            // calculated once rather than repeating logarithms per step.
            int xi=(int)Math.clamp(((long)step.x()-footprint.minX())*columns/width,0,columns-1);
            int zi=(int)Math.clamp(((long)step.z()-footprint.minZ())*rows/depth,0,rows-1);
            int owner=zi*columns+xi;
            data.get(activeWorkers.get(owner)).add(index);
        }
        // Minimize travel within each independent Y layer. Build strips
        // alternate Z direction as X advances instead of bouncing to
        // arbitrary coordinates from the original litematic palette order.
        // Steps retain their original indices for world/save progress.
        for(var zone:data.values())zone.sort((left,right)->{
            var a=steps.get(left);
            var b=steps.get(right);
            int height=downward?Integer.compare(b.y(),a.y()):
                    Integer.compare(a.y(),b.y());
            if(height!=0)return height;
            int strip=Integer.compare(a.x(),b.x());
            if(strip!=0)return strip;
            return ((a.x()&1)==0?1:-1)*Integer.compare(a.z(),b.z());
        });
        return new BuilderZoneWorkPlan(activeWorkers,data);
    }
}

package com.caszgamermd.golemsplus.builder;

import java.util.*;

/** Immutable global step indices, with only five scheduling layers of
 * execution-ready per-worker queues resident. No world access or claims
 * are performed by preload; live support and collision are checked when
 * the Builder executes. A layer change retains four cached slices and
 * prepares the newly exposed slice once, not once per worker. */
public final class BuilderLayerWindow {
    public static final int LAYERS=5;
    public record Slice(List<Integer> all,Map<UUID,List<Integer>> zones,
            Map<String,Long> materials){}
    private final List<BuilderConstructionPlan.Step> steps;
    private final Map<Integer,List<Integer>> layerIndex;
    private final BuilderZones.Layout footprint;
    private final List<UUID> roster;
    private final boolean descending;
    private final Map<Integer,Slice> loaded=new LinkedHashMap<>();
    private int active=Integer.MAX_VALUE;
    private long prepared;
    public BuilderLayerWindow(List<BuilderConstructionPlan.Step> steps,
            Map<Integer,List<Integer>> layerIndex,BuilderZones.Layout footprint,
            List<UUID> roster,boolean descending){
        this.steps=steps;this.layerIndex=layerIndex;this.footprint=footprint;
        this.roster=List.copyOf(roster);this.descending=descending;
    }
    public void advance(int layer){
        if(active==layer)return;
        active=layer;
        if(layer==Integer.MAX_VALUE){loaded.clear();return;}
        int direction=descending?-1:1;
        loaded.keySet().removeIf(y->(y-layer)*direction<0||(y-layer)*direction>=LAYERS);
        for(int i=0;i<LAYERS;i++){
            int y=layer+direction*i;
            if(!loaded.containsKey(y)){loaded.put(y,prepare(y));prepared++;}
        }
    }
    private Slice prepare(int y){
        var all=layerIndex.getOrDefault(y,List.of());
        var byWorker=new LinkedHashMap<UUID,List<Integer>>();
        for(UUID worker:roster)byWorker.put(worker,new ArrayList<>());
        var materials=new LinkedHashMap<String,Long>();
        int columns=footprint.columns(roster.size()),rows=roster.size()/columns;
        long width=(long)footprint.maxX()-footprint.minX()+1;
        long depth=(long)footprint.maxZ()-footprint.minZ()+1;
        for(int index:all){
            var step=steps.get(index);
            if(step.ignorePlant())continue;
            int xi=(int)Math.clamp(((long)step.x()-footprint.minX())*columns/width,0,columns-1);
            int zi=(int)Math.clamp(((long)step.z()-footprint.minZ())*rows/depth,0,rows-1);
            byWorker.get(roster.get(zi*columns+xi)).add(index);
            if(step.requiredItem()!=null)materials.merge(step.requiredItem(),1L,Long::sum);
        }
        Comparator<Integer> order=(a,b)->{
            var x=steps.get(a);var z=steps.get(b);
            int height=descending?Integer.compare(z.y(),x.y()):Integer.compare(x.y(),z.y());
            if(height!=0)return height;
            int strip=Integer.compare(x.x(),z.x());
            return strip!=0?strip:((x.x()&1)==0?1:-1)*Integer.compare(x.z(),z.z());
        };
        byWorker.replaceAll((id,indices)->{indices.sort(order);return List.copyOf(indices);});
        materials.replaceAll((id,n)->BuilderBlockResolver.reusableSupply(id)?1L:n);
        return new Slice(all,Map.copyOf(byWorker),Map.copyOf(materials));
    }
    public List<Integer> activeZone(UUID worker){
        Slice slice=loaded.get(active);
        return slice==null?List.of():slice.zones().getOrDefault(worker,List.of());
    }
    public Set<Integer> loadedLayers(){return Set.copyOf(loaded.keySet());}
    public long preparedCount(){return prepared;}
    public Slice slice(int y){return loaded.get(y);}
}

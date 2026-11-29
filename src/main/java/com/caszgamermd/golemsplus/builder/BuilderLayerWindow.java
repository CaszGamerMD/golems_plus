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
    private Preparation pending;
    private long lastPrefetchTick=Long.MIN_VALUE;
    private long lastObservedTick=Long.MIN_VALUE,lastObservedNanos;
    static final int PRELOAD_BATCH=256;
    private static final long SLOW_TICK_NANOS=50_000_000L;
    public BuilderLayerWindow(List<BuilderConstructionPlan.Step> steps,
            Map<Integer,List<Integer>> layerIndex,BuilderZones.Layout footprint,
            List<UUID> roster,boolean descending){
        this.steps=steps;this.layerIndex=layerIndex;this.footprint=footprint;
        this.roster=List.copyOf(roster);this.descending=descending;
    }
    /** Always make the active slice ready. Future slices use a separate
     * shared budget, and never block execution on an unfinished preload. */
    public void advance(int layer){
        if(active==layer)return;
        active=layer;
        if(layer==Integer.MAX_VALUE){loaded.clear();pending=null;return;}
        int direction=descending?-1:1;
        loaded.keySet().removeIf(y->(y-layer)*direction<0||(y-layer)*direction>=LAYERS);
        if(pending!=null&&((pending.y-layer)*direction<0||(pending.y-layer)*direction>=LAYERS))
            pending=null;
        if(!loaded.containsKey(layer)){
            var current=pending!=null&&pending.y==layer?pending:new Preparation(layer);
            current.consume(Integer.MAX_VALUE);
            loaded.put(layer,current.finish());prepared++;
            if(current==pending)pending=null;
        }
    }

    /** One crew-wide slice of pure bookkeeping per tick. If the server is
     * already taking over 50ms/tick, skip discretionary preparation.
     * A late layer always has the synchronous active-layer fallback. */
    public void prefetch(long tick,long nanos){
        if(tick==lastPrefetchTick)return;
        lastPrefetchTick=tick;
        boolean slow=lastObservedTick!=Long.MIN_VALUE&&tick>lastObservedTick
                &&(nanos-lastObservedNanos)/(tick-lastObservedTick)>SLOW_TICK_NANOS;
        lastObservedTick=tick;lastObservedNanos=nanos;
        if(slow||active==Integer.MAX_VALUE)return;
        int direction=descending?-1:1;
        if(pending==null){
            for(int i=1;i<LAYERS;i++){
                int y=active+direction*i;
                if(!loaded.containsKey(y)){pending=new Preparation(y);break;}
            }
        }
        if(pending==null)return;
        pending.consume(PRELOAD_BATCH);
        if(pending.cursor==pending.all.size()){
            loaded.put(pending.y,pending.finish());prepared++;pending=null;
        }
    }

    private final class Preparation {
        final int y;
        final List<Integer> all;
        final Map<UUID,List<Integer>> byWorker=new LinkedHashMap<>();
        final Map<String,Long> materials=new LinkedHashMap<>();
        final int columns,rows;
        final long width,depth;
        int cursor;
        Preparation(int y){
            this.y=y;all=layerIndex.getOrDefault(y,List.of());
            for(UUID worker:roster)byWorker.put(worker,new ArrayList<>());
            columns=footprint.columns(roster.size());rows=roster.size()/columns;
            width=(long)footprint.maxX()-footprint.minX()+1;
            depth=(long)footprint.maxZ()-footprint.minZ()+1;
        }
        void consume(int budget){
            int end=cursor+Math.min(budget,all.size()-cursor);
            while(cursor<end){
                int index=all.get(cursor++);
                var step=steps.get(index);
                if(step.ignorePlant())continue;
                int xi=(int)Math.clamp(((long)step.x()-footprint.minX())*columns/width,0,columns-1);
                int zi=(int)Math.clamp(((long)step.z()-footprint.minZ())*rows/depth,0,rows-1);
                byWorker.get(roster.get(zi*columns+xi)).add(index);
                if(step.requiredItem()!=null)materials.merge(step.requiredItem(),1L,Long::sum);
            }
        }
        Slice finish(){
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
    }
    public List<Integer> activeZone(UUID worker){
        Slice slice=loaded.get(active);
        return slice==null?List.of():slice.zones().getOrDefault(worker,List.of());
    }
    public Set<Integer> loadedLayers(){return Set.copyOf(loaded.keySet());}
    public long preparedCount(){return prepared;}
    public Slice slice(int y){return loaded.get(y);}
}

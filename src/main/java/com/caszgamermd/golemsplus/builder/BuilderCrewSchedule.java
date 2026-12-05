package com.caszgamermd.golemsplus.builder;

import java.util.Collection;
import java.util.List;
import java.util.ArrayList;
import java.util.UUID;

/**
 * Deterministic server-thread-only shared Builder queue.
 * Completions may arrive out of order; the checkpoint never skips holes.
 */
public final class BuilderCrewSchedule {
    public record Progress(int cursor,long finishedAhead) {}
    /** Keep tiny layers uncrowded while using the crew for useful work:
     * 0-5 placements: one Builder; 6-8: two; then one more for each
     * additional three placements, capped by the available crew.
     * Ignored plants do not count as physical placements. */
    public static int workersForLayer(int blocks,int crewSize){
        if(blocks<=0||crewSize<=0)return 0;
        return Math.min(crewSize,blocks<=5?1:2+(blocks-6)/3);
    }
    /** Physical capacity of a compact layer. A 7x5 floating platform cannot
     * safely host all eight workers even if it has 27 blocks to place.
     * Allow one active Builder per roughly 3x3 accessible footprint area;
     * broad floors still use the existing block-based eight-worker tiers.
     * Width and depth describe this Y layer, not the full schematic. */
    public static int workersForFootprint(int blocks,int crewSize,
            int width,int depth){
        int requested=workersForLayer(blocks,crewSize);
        if(requested==0)return 0;
        long area=(long)Math.max(1,width)*Math.max(1,depth);
        int safeCapacity=(int)Math.min((long)crewSize,Math.max(1L,(area+8)/9));
        return Math.min(requested,safeCapacity);
    }
    /** For a cramped Y layer use the SAME ranked zone owners but park
     * surplus workers at OnSite; the selected workers share its cells. */
    public static List<UUID> staffForFootprint(List<UUID> roster,
            int physicalBlocks,int[] ownership,int width,int depth){
        List<UUID> ranked=staffForLayer(roster,physicalBlocks,ownership);
        if(physicalBlocks==0)return ranked;
        int safe=workersForFootprint(physicalBlocks,roster.size(),width,depth);
        return List.copyOf(ranked.subList(0,Math.min(safe,ranked.size())));
    }
    /** Prefer workers whose original X/Z zones own the most of this
     * layer. A stable roster-index tie breaker prevents golem churn.
     * Restricted crews then share all layer cells rather than leaving
     * parked teammates' original partitions inaccessible. */
    public static List<UUID> staffForLayer(List<UUID> roster,
            int physicalBlocks,int[] ownership){
        if(roster.size()!=ownership.length)
            throw new IllegalArgumentException("Layer ownership/crew mismatch");
        int limit=workersForLayer(physicalBlocks,roster.size());
        if(limit==0&&physicalBlocks==0&&!roster.isEmpty())limit=1;
        var ranked=new ArrayList<Integer>();
        for(int i=0;i<roster.size();i++)ranked.add(i);
        ranked.sort((a,b)->{
            int count=Integer.compare(ownership[b],ownership[a]);
            return count!=0?count:Integer.compare(a,b);
        });
        var chosen=new ArrayList<UUID>();
        for(int i=0;i<limit;i++)chosen.add(roster.get(ranked.get(i)));
        return List.copyOf(chosen);
    }
    /** Finish small frontiers without recruiting every idle worker.
     * Existing claims always survive the staffing decision. */
    static int finishingLimit(int pending,int crew){
        if(pending<=0||crew<=0)return 0;
        return Math.min(crew,pending==1?1:pending<=8?2:pending<=32?4:crew);
    }
    record Finisher(UUID id,boolean claimed,boolean eligible,boolean stocked,
            boolean previous,double distance){}
    static List<UUID> finishers(List<Finisher> candidates,int pending,boolean rotate){
        int limit=finishingLimit(pending,candidates.size());
        var ranked=new ArrayList<>(candidates);
        ranked.sort(java.util.Comparator.comparing(Finisher::claimed).reversed()
                .thenComparing(f->!f.eligible())
                .thenComparing(f->rotate&&f.previous())
                .thenComparing(f->!f.stocked())
                .thenComparingDouble(Finisher::distance));
        var result=new ArrayList<UUID>();
        for(var f:ranked)if(f.claimed()||f.eligible()&&result.size()<limit)result.add(f.id());
        return List.copyOf(result);
    }
    /** Only throttle repeated unsuccessful physical searches. A new job,
     * frontier, completed block or worker location immediately permits
     * another probe. Never extend a deadline merely by polling it. */
    static final class BlockedFrontier {
        private Object job,location;
        private int layer=Integer.MIN_VALUE,work,misses;
        private long next;
        boolean ready(Object job,int layer,int work,Object location,long now){
            if(!java.util.Objects.equals(this.job,job)||this.layer!=layer
                    ||this.work!=work||!java.util.Objects.equals(this.location,location)){
                this.job=job;this.layer=layer;this.work=work;this.location=location;
                reset();
            }
            return now>=next;
        }
        void failed(long now){
            misses=Math.min(3,misses+1);
            next=now+(20L<<(misses-1));
        }
        void reset(){misses=0;next=Long.MIN_VALUE;}
    }
    /** Exactly one crew member may start a costly full frontier search in
     * each five-tick work window. Turns rotate; an inaccessible task cannot
     * monopolize planning time at the next layer transition. */
    public static boolean frontierTurn(long gameTick,int rosterIndex,int crewSize){
        return crewSize>0&&rosterIndex>=0&&rosterIndex<crewSize
                &&Math.floorMod(Math.floorDiv(gameTick,5L),crewSize)==rosterIndex;
    }
    private BuilderCrewSchedule(){}

    public static int next(int cursor,int total,long finishedAhead,
            Collection<Integer> inFlight){
        int until=Math.min(total,cursor+32);
        for(int i=cursor;i<until;i++)
            if(((finishedAhead >>> (i-cursor))&1L)==0&&!inFlight.contains(i))
                return i;
        return -1;
    }
    public static Progress finish(int cursor,int total,long finishedAhead,int index){
        if(index<cursor||index>=total||index-cursor>=32
                ||((finishedAhead >>> (index-cursor))&1L)!=0)
            throw new IllegalArgumentException("Not a pending Builder step");
        long bits=finishedAhead | (1L<<(index-cursor));
        while((bits&1L)!=0 && cursor<total){bits>>>=1;cursor++;}
        return new Progress(cursor,bits);
    }
}

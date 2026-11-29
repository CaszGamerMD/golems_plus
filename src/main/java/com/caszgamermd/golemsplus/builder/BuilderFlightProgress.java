package com.caszgamermd.golemsplus.builder;

/** A route advances only on physical arrival at a waypoint or a new best
 * distance to that waypoint. Replanning is not itself progress. */
final class BuilderFlightProgress {
    private int leg=-1,stalledTicks;
    private double bestDistance;
    private long lastForward=-1;

    void start(int leg,double distance){
        this.leg=leg;bestDistance=distance;stalledTicks=0;lastForward=-1;
    }
    void clear(){leg=-1;stalledTicks=0;lastForward=-1;}
    void sample(int next,double distance,long now){
        if(next<leg||leg<0)return;
        if(next>leg||distance<bestDistance-.04){
            leg=next;bestDistance=distance;stalledTicks=0;lastForward=now;
        }else stalledTicks++;
    }
    void arrived(int next,long now){
        // Hovering at a completed route cannot continually renew the timer.
        if(leg>=0&&next>leg){
            leg=next;bestDistance=0;stalledTicks=0;lastForward=now;
        }
    }
    boolean recent(long now){return lastForward>=0&&now-lastForward<=20;}
    int stalledTicks(){return stalledTicks;}
}

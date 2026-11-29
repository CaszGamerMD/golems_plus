package com.caszgamermd.golemsplus.builder;

/** Test-only real elapsed-time watchdog. Recent measured throughput,
 * not the requested tick rate or the cumulative average. */
public final class BuilderTpsWatchdog {
    static final long SAMPLE_NS=10_000_000_000L;
    static final long GRACE_NS=300_000_000_000L;
    static final double MIN_TPS=15.0;
    private long sampleTick,sampleTime,lowSince=-1;
    private double recentTps=Double.NaN;
    public BuilderTpsWatchdog(long tick,long now){
        sampleTick=tick;sampleTime=now;
    }
    public boolean update(long tick,long now){
        if(now-sampleTime>=SAMPLE_NS){
            long start=sampleTime;
            recentTps=(tick-sampleTick)*1_000_000_000.0/(now-sampleTime);
            sampleTick=tick;sampleTime=now;
            if(recentTps<MIN_TPS){
                if(lowSince<0){
                    lowSince=start;
                    System.out.println("[LOW TPS WARNING] recentTPS="+recentTps+" graceSeconds=300");
                }
            }else if(lowSince>=0){
                System.out.println("[LOW TPS RECOVERED] recentTPS="+recentTps+" lowMs="+lowMillis(now));
                lowSince=-1;
            }
        }
        // Only decide at a completed sample, so a recovery at the deadline
        // can be observed before declaring sustained low throughput.
        return lowSince>=0&&sampleTime-lowSince>=GRACE_NS;
    }
    public double recentTps(){return recentTps;}
    public long lowMillis(long now){return lowSince<0?0:Math.max(0,now-lowSince)/1_000_000;}
}

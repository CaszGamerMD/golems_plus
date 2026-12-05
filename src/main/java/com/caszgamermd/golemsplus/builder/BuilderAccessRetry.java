package com.caszgamermd.golemsplus.builder;

import java.util.LinkedHashMap;

/** Bounded, expiring negative results. Never cache a positive permission,
 * never extend a deadline merely because another worker asks again. */
final class BuilderAccessRetry<K> {
    private final LinkedHashMap<K,Long> until=new LinkedHashMap<>();
    private final int capacity;
    private final long ttl;
    private long hits,misses,evictions;
    BuilderAccessRetry(int capacity,long ttl){
        if(capacity<1||ttl<1)throw new IllegalArgumentException();
        this.capacity=capacity;this.ttl=ttl;
    }
    boolean waiting(K key,long now){
        Long deadline=until.get(key);
        if(deadline==null){misses++;return false;}
        if(now<deadline){hits++;return true;}
        until.remove(key);misses++;return false;
    }
    void failed(K key,long now){
        Long deadline=until.get(key);
        if(deadline!=null&&now<deadline)return;
        if(deadline!=null)until.remove(key);
        if(until.size()>=capacity){until.remove(until.keySet().iterator().next());evictions++;}
        until.put(key,now+ttl);
    }
    String stats(){return "hits="+hits+" misses="+misses+" evictions="+evictions+" entries="+until.size();}
}

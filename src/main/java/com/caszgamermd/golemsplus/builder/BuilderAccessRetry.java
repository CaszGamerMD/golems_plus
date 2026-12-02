package com.caszgamermd.golemsplus.builder;

import java.util.LinkedHashMap;

/** Bounded, expiring negative results. Never cache a positive permission,
 * never extend a deadline merely because another worker asks again. */
final class BuilderAccessRetry<K> {
    private final LinkedHashMap<K,Long> until=new LinkedHashMap<>();
    private final int capacity;
    private final long ttl;
    BuilderAccessRetry(int capacity,long ttl){
        if(capacity<1||ttl<1)throw new IllegalArgumentException();
        this.capacity=capacity;this.ttl=ttl;
    }
    boolean waiting(K key,long now){
        Long deadline=until.get(key);
        if(deadline==null)return false;
        if(now<deadline)return true;
        until.remove(key);return false;
    }
    void failed(K key,long now){
        if(waiting(key,now))return;
        if(until.size()>=capacity)until.remove(until.keySet().iterator().next());
        until.put(key,now+ttl);
    }
}

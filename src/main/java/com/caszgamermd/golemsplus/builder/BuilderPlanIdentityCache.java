package com.caszgamermd.golemsplus.builder;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Objects;
import java.util.function.Supplier;

/** Cache immutable plans by object identity rather than structural hashing.
 * Weak keys avoid pinning abandoned schematics; the bounded cache also
 * limits retained derived geometry across concurrently loaded jobs.
 * Values must not retain the plan key itself. */
final class BuilderPlanIdentityCache<K,T,V> {
    private static final int MAX_ENTRIES=16;
    private record Entry<K,T,V>(WeakReference<K> key,T transform,V value){}
    private final ArrayList<Entry<K,T,V>> entries=new ArrayList<>();

    synchronized V get(K key,T transform,Supplier<V> create){
        Objects.requireNonNull(key);
        for(int i=entries.size()-1;i>=0;i--){
            var entry=entries.get(i);
            K cached=entry.key().get();
            if(cached==null){entries.remove(i);continue;}
            if(cached==key&&Objects.equals(entry.transform(),transform)){
                // Most recently used at the end; no plan hash or equals.
                if(i!=entries.size()-1){entries.remove(i);entries.add(entry);}
                return entry.value();
            }
        }
        V value=Objects.requireNonNull(create.get());
        entries.removeIf(e->e.key().get()==null);
        if(entries.size()>=MAX_ENTRIES)entries.removeFirst();
        entries.add(new Entry<>(new WeakReference<>(key),transform,value));
        return value;
    }
}

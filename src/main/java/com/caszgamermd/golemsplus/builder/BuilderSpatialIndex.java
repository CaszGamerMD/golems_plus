package com.caszgamermd.golemsplus.builder;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.core.BlockPos;

/** Read-only schematic geometry with mixed 64-bit position keys.
 * BlockPos.hashCode has many collisions on regular X/Y/Z grids.
 * Map.copyOf uses an open-addressed table without collision mixing;
 * a dense tower can spend most of its tick searching its probe chains.
 * This index uses the same packed coordinates as Minecraft's world
 * storage, with fastutil's long-key hash mixing, and no per-read boxing.
 */
final class BuilderSpatialIndex<V> extends AbstractMap<BlockPos,V> {
    private final Long2ObjectOpenHashMap<V> cells;
    private BuilderSpatialIndex(Long2ObjectOpenHashMap<V> cells){this.cells=cells;}

    private static boolean encodable(BlockPos p){
        return p.getX()>=-33_554_432&&p.getX()<33_554_432
                &&p.getZ()>=-33_554_432&&p.getZ()<33_554_432
                &&p.getY()>=-2048&&p.getY()<2048;
    }

    static final class Builder<V>{
        private Long2ObjectOpenHashMap<V> cells;
        Builder(int expected){cells=new Long2ObjectOpenHashMap<>(expected);}
        void put(BlockPos pos,V value){
            if(cells==null)throw new IllegalStateException("Already frozen");
            if(!encodable(pos))throw new IllegalArgumentException("Position outside Minecraft packed coordinate range: "+pos);
            cells.put(pos.asLong(),Objects.requireNonNull(value));
        }
        BuilderSpatialIndex<V> freeze(){
            if(cells==null)throw new IllegalStateException("Already frozen");
            var result=new BuilderSpatialIndex<>(cells);
            cells=null;
            return result;
        }
    }
    @Override public V get(Object key){
        return key instanceof BlockPos pos&&encodable(pos)?cells.get(pos.asLong()):null;
    }
    @Override public boolean containsKey(Object key){
        return key instanceof BlockPos pos&&encodable(pos)&&cells.containsKey(pos.asLong());
    }
    @Override public int size(){return cells.size();}
    @Override public Set<Map.Entry<BlockPos,V>> entrySet(){
        return new AbstractSet<>(){
            @Override public int size(){return cells.size();}
            @Override public Iterator<Map.Entry<BlockPos,V>> iterator(){
                var iterator=cells.long2ObjectEntrySet().iterator();
                return new Iterator<>(){
                    @Override public boolean hasNext(){return iterator.hasNext();}
                    @Override public Map.Entry<BlockPos,V> next(){
                        var e=iterator.next();
                        return Map.entry(BlockPos.of(e.getLongKey()),e.getValue());
                    }
                };
            }
        };
    }
}

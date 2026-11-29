package com.caszgamermd.golemsplus.builder;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BuilderSpatialIndexTest {
    @Test void denseHandSizedGeometryHasExactHitsAndMisses(){
        var builder=new BuilderSpatialIndex.Builder<Integer>(250_000);
        var expected=new HashMap<BlockPos,Integer>();
        // A regular 3D grid reproduces the overlapping BlockPos hashes.
        // Include negative Y/Z and an off-origin X, as in the physical tests.
        for(int y=-48;y<168;y++)
            for(int x=0;x<40;x++)
                for(int z=0;z<29;z++){
                    var p=new BlockPos(2048+x,y,-2048+z);
                    int value=expected.size()+1;
                    expected.put(p,value);builder.put(p,value);
                }
        Map<BlockPos,Integer> map=builder.freeze();
        assertEquals(expected.size(),map.size());
        expected.forEach((p,value)->assertEquals(value,map.get(p)));
        for(int y=-48;y<168;y++)
            for(int x=0;x<40;x++)
                assertNull(map.get(new BlockPos(2048+x,y,-2019)));
        assertEquals(expected,map);
    }
    @Test void coordinatePackingPreservesBoundariesAndReplacement(){
        var builder=new BuilderSpatialIndex.Builder<String>(4);
        var a=new BlockPos(-30_000_000,-64,29_999_999);
        var b=new BlockPos(29_999_999,319,-30_000_000);
        builder.put(a,"dry");builder.put(b,"other");builder.put(a,"wet");
        Map<BlockPos,String> map=builder.freeze();
        assertEquals(2,map.size());
        assertEquals("wet",map.get(a));assertEquals("other",map.get(b));
        assertNull(map.get(new BlockPos(a.getX(),a.getY()+4096,a.getZ())));
        assertFalse(map.containsKey("not a position"));
        assertThrows(IllegalStateException.class,()->builder.put(a,"changed"));
        assertThrows(UnsupportedOperationException.class,()->map.put(a,"changed"));
        assertThrows(UnsupportedOperationException.class,()->map.entrySet().iterator().next().setValue("changed"));
        assertThrows(UnsupportedOperationException.class,()->map.remove(a));
    }
}

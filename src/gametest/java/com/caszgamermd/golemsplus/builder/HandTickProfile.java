package com.caszgamermd.golemsplus.builder;

import java.nio.file.Path;
import jdk.jfr.Configuration;
import jdk.jfr.Recording;

/** Optional sampled JVM recording for the real physical Hand run.
 * Does not touch Minecraft world state or change watchdog thresholds. */
final class HandTickProfile {
    private Recording recording;
    private Path output;
    static HandTickProfile start(){
        var result=new HandTickProfile();
        String path=System.getenv("HAND_PROFILE_PATH");
        if(path==null||path.isBlank())return result;
        try{
            result.output=Path.of(path);
            result.recording=new Recording(Configuration.getConfiguration("profile"));
            result.recording.setName("HAND physical construction");
            result.recording.setMaxSize(64L*1024*1024);
            result.recording.setDestination(result.output);
            result.recording.setDumpOnExit(true);
            result.recording.start();
        }catch(Exception e){
            System.out.println("[HAND PROFILE UNAVAILABLE] "+e);
            if(result.recording!=null)result.recording.close();
            result.recording=null;
        }
        return result;
    }
    void finish(){
        if(recording==null)return;
        try{
            recording.stop();
            System.out.println("[HAND PROFILE SAVED] "+output);
        }catch(Exception e){System.out.println("[HAND PROFILE ERROR] "+e);}
        finally{recording.close();recording=null;}
    }
}

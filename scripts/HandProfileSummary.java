import java.nio.file.Path;
import java.util.*;
import jdk.jfr.consumer.*;

/** Summarize actual sampled stacks, not just top-of-stack leaf methods. */
class HandProfileSummary {
    static void print(String title,Map<String,Long> counts,long total){
        System.out.println(title+" (samples="+total+")");
        counts.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed())
            .limit(20).forEach(e->System.out.printf(Locale.ROOT,"%8d %6.2f%% %s%n",
                e.getValue(),100.0*e.getValue()/Math.max(1,total),e.getKey()));
    }
    static String name(RecordedFrame frame){
        var m=frame.getMethod();
        return m.getType().getName()+"."+m.getName();
    }
    public static void main(String[] args)throws Exception{
        Map<String,Long> threads=new HashMap<>(),callers=new HashMap<>(),project=new HashMap<>();
        long total=0,server=0,probes=0;
        try(var file=new RecordingFile(Path.of(args[0]))){
            while(file.hasMoreEvents()){
                var event=file.readEvent();
                if(!event.getEventType().getName().equals("jdk.ExecutionSample"))continue;
                total++;
                var thread=event.getThread("sampledThread");
                String threadName=thread==null?"unknown":thread.getJavaName();
                if(threadName==null)threadName="unknown";
                threads.merge(threadName,1L,Long::sum);
                if(!threadName.equals("Server thread"))continue;
                server++;
                var trace=event.getStackTrace();
                if(trace==null)continue;
                var frames=trace.getFrames();
                var seen=new HashSet<String>();
                boolean probe=false;
                String caller=null;
                for(var frame:frames){
                    String method=name(frame);
                    if(method.equals("java.util.ImmutableCollections$MapN.probe"))probe=true;
                    if(method.startsWith("com.caszgamermd.golemsplus.")){
                        if(caller==null)caller=method;
                        if(seen.add(method))project.merge(method,1L,Long::sum);
                    }
                }
                if(probe){probes++;callers.merge(caller==null?"no mod caller in stack":caller,1L,Long::sum);}
            }
        }
        print("[PROFILE THREAD SAMPLES]",threads,total);
        print("[PROFILE SERVER MOD INCLUSIVE STACKS]",project,server);
        print("[PROFILE MAPN PROBE MOD CALLERS]",callers,probes);
    }
}

package vmcompat;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.file.Files;
import java.util.*;

/** Diagnostic only, off unless stackSampler=true. Samples the render thread while Viewpoint draws and
 *  writes where its wall time goes, split by whether the thread was using the CPU between two samples.
 *  It answers one question the frame counters cannot: which call the render thread is blocked in. */
final class StackSampler {
    static final boolean ENABLED=Boolean.parseBoolean(Options.value("stackSampler","false"));
    private static final long PERIOD_MS=4,RUN_NS=90_000_000_000L;
    private static volatile Thread target;private static boolean started;
    private StackSampler(){}

    /** Called on the render thread once per frame. */
    static void frame(boolean viewpoint){
        if(!ENABLED||started||!viewpoint)return;
        started=true;target=Thread.currentThread();
        Thread t=new Thread(StackSampler::run,"VMCompat stack sampler");t.setDaemon(true);t.setPriority(Thread.MAX_PRIORITY);t.start();
    }

    private static String frame(StackTraceElement e){return e.getClassName()+"."+e.getMethodName();}

    private static void run(){
        Thread thread=target;ThreadMXBean bean=ManagementFactory.getThreadMXBean();
        boolean cpu=bean.isThreadCpuTimeSupported();long id=thread.threadId();
        Map<String,long[]> top=new HashMap<>(),owners=new HashMap<>(),stacks=new HashMap<>();
        long end=System.nanoTime()+RUN_NS,lastCpu=cpu?bean.getThreadCpuTime(id):0,lastWall=System.nanoTime(),samples=0,blocked=0,nextWrite=System.nanoTime()+15_000_000_000L;
        try{
            while(System.nanoTime()<end&&thread.isAlive()){
                Thread.sleep(PERIOD_MS);
                StackTraceElement[] stack=thread.getStackTrace();if(stack.length==0)continue;
                long now=System.nanoTime(),cpuNow=cpu?bean.getThreadCpuTime(id):0;
                // Blocked: the thread used less than a quarter of the wall time since the previous sample.
                boolean waiting=cpu&&(cpuNow-lastCpu)*4<(now-lastWall);lastCpu=cpuNow;lastWall=now;
                samples++;if(waiting)blocked++;
                String leaf=frame(stack[0]);
                String owner="(none)";for(StackTraceElement e:stack){String c=e.getClassName();if(c.startsWith("vmcompat.")||c.startsWith("viewpoint.")){owner=frame(e);break;}}
                String pass="(none)";for(StackTraceElement e:stack){String c=e.getClassName();if(c.startsWith("viewpoint.render.")&&c.endsWith("Pass")){pass=frame(e);break;}}
                StringBuilder key=new StringBuilder();for(int i=0;i<Math.min(stack.length,14);i++)key.append(i==0?"":" < ").append(frame(stack[i]));
                add(top,leaf,waiting);add(owners,owner+"  ["+pass+"]",waiting);add(stacks,key.toString(),waiting);
                if(now>nextWrite){write(samples,blocked,top,owners,stacks,false);nextWrite=now+15_000_000_000L;}
            }
        }catch(Throwable error){Log.failure("stack sampler",error);}
        write(samples,blocked,top,owners,stacks,true);
    }
    private static void add(Map<String,long[]> map,String key,boolean waiting){long[] v=map.computeIfAbsent(key,k->new long[2]);v[0]++;if(waiting)v[1]++;}
    private static void section(StringBuilder out,String title,Map<String,long[]> map,long samples,int limit){
        out.append("\n== ").append(title).append(" (share of samples, of which blocked) ==\n");
        map.entrySet().stream().sorted((a,b)->Long.compare(b.getValue()[0],a.getValue()[0])).limit(limit).forEach(e->out.append(String.format(Locale.ROOT,"%5.1f%%  blocked %5.1f%%  %s%n",100.0*e.getValue()[0]/samples,100.0*e.getValue()[1]/samples,e.getKey())));
    }
    private static void write(long samples,long blocked,Map<String,long[]> top,Map<String,long[]> owners,Map<String,long[]> stacks,boolean done){
        if(samples==0)return;
        try{StringBuilder out=new StringBuilder("VMCompat "+Agent.VERSION+" render thread samples: "+samples+", blocked "+blocked+(done?" (complete)":" (running)")+"\n");
            section(out,"leaf call",top,samples,40);section(out,"nearest vmcompat/viewpoint frame [pass]",owners,samples,60);section(out,"stacks",stacks,samples,40);
            Files.createDirectories(Log.ROOT);Files.writeString(Log.ROOT.resolve("stack-samples.txt"),out.toString());
        }catch(Exception error){Log.failure("write stack samples",error);}
    }
}

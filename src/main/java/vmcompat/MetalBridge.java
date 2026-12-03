package vmcompat;

import java.nio.file.*;

/** Milestone A of a Metal path: load libvmmetal.dylib next to the mod jar and open a Metal device. Off unless metal=true. Draws nothing. */
public final class MetalBridge {
    static final boolean ENABLED=Boolean.parseBoolean(Options.value("metal","false"));
    private static boolean tried;
    static native String open();
    static native double probe(int draws);
    private MetalBridge(){}
    /** Called once from the render thread after the GL context exists. */
    static void start(){
        if(!ENABLED||tried)return;tried=true;
        try{
            Path jar=WorkshopBootstrap.selfFromResource();Path lib=jar.getParent().resolve("native").resolve("libvmmetal.dylib");
            if(!Files.isRegularFile(lib)){Log.info("Metal bridge: "+lib+" not found");return;}
            System.load(lib.toAbsolutePath().toString());
            Log.info("Metal bridge loaded: "+open());
            double ms=probe(10000);Log.info("Metal bridge probe: 10000 state changes encoded in "+String.format(java.util.Locale.ROOT,"%.2f",ms)+" ms on the game's render thread");
        }catch(Throwable error){Log.failure("Metal bridge",error);}
    }
}

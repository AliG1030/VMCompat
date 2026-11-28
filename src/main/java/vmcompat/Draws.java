package vmcompat;
import java.nio.*;
import java.util.*;
import org.lwjgl.opengl.*;

/** Straight compatibility translation: every indirect row becomes its original GL draw. */
public final class Draws{
    private static final class Binding{int buffer,stride,advance,divisor;long offset;}
    private static final class Attribute{int binding,size=4,type=GL11.GL_FLOAT,relative;boolean normalized,integer;}
    private static final class Vao{Instanced[] prepared;final Map<Integer,Binding> bindings=new HashMap<>();final Map<Integer,Attribute> attributes=new HashMap<>();final Map<Integer,Pointer> live=new HashMap<>();final Map<Integer,Integer> divisors=new HashMap<>();}
    private static final class Pointer {int buffer,size,type,stride;long offset;boolean normalized,integer;
        Pointer(int buffer,int size,int type,int stride,long offset,boolean normalized,boolean integer){set(buffer,size,type,stride,offset,normalized,integer);}
        void set(int buffer,int size,int type,int stride,long offset,boolean normalized,boolean integer){this.buffer=buffer;this.size=size;this.type=type;this.stride=stride;this.offset=offset;this.normalized=normalized;this.integer=integer;}}

    private record Locations(long revision,int base,int draw){}
    private static final class State{int vao,defaultVao,preparedProgram;final Map<Integer,Locations> locations=new HashMap<>();final Map<Integer,Vao> vaos=new HashMap<>();}
    private static final StateStore<State> STATES=new StateStore<>(State::new);
    private static Vao vao(){State s=STATES.get();return s.vaos.computeIfAbsent(s.vao,k->new Vao());}
    static int logicalVao(){return STATES.get().vao;}public static void initialize(){glBindVertexArray(0);}
    public static int vertexArrayBinding(){State s=STATES.get();int id=GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);return id==s.defaultVao?0:id;}
    public static void glBindVertexArray(int id){State s=STATES.get();s.vao=id;if(id==0&&s.defaultVao==0)s.defaultVao=GL30.glGenVertexArrays();GL30.glBindVertexArray(id==0?s.defaultVao:id);}
    public static void glBindVertexBuffer(int index,int buffer,long offset,int stride){Binding b=vao().bindings.computeIfAbsent(index,k->new Binding());b.buffer=buffer;b.offset=offset;b.stride=stride;b.advance=stride;applyBinding(index,0);}
    public static void glVertexAttribBinding(int index,int binding){Attribute a=vao().attributes.computeIfAbsent(index,k->new Attribute());a.binding=binding;apply(index,a,0);}
    public static void glVertexAttribFormat(int index,int size,int type,boolean normalized,int relative){Attribute a=vao().attributes.computeIfAbsent(index,k->new Attribute());a.size=size;a.type=type;a.normalized=normalized;a.relative=relative;a.integer=false;apply(index,a,0);}
    public static void glVertexAttribIFormat(int index,int size,int type,int relative){Attribute a=vao().attributes.computeIfAbsent(index,k->new Attribute());a.size=size;a.type=type;a.relative=relative;a.integer=true;apply(index,a,0);}
    public static void glVertexBindingDivisor(int index,int divisor){vao().bindings.computeIfAbsent(index,k->new Binding()).divisor=divisor;applyBinding(index,0);}
    private static void applyBinding(int binding,int base){Vao v=vao();v.prepared=null;for(var e:v.attributes.entrySet())if(e.getValue().binding==binding)apply(e.getKey(),e.getValue(),base);}
    private static void apply(int index,Attribute a,int base){Vao v=vao();v.prepared=null;Binding binding=v.bindings.get(a.binding);if(binding==null||binding.buffer==0)return;int saved=GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);try{GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER,binding.buffer);pointer(v,index,a,binding,base);}finally{GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER,saved);}}
    private static void pointer(Vao vao,int index,Attribute a,Binding binding,int base){
        long offset=binding.offset+a.relative+(binding.divisor==0?0:(long)base*binding.advance);
        Pointer old=vao.live.get(index);
        boolean same=old!=null&&old.buffer==binding.buffer&&old.size==a.size&&old.type==a.type&&old.stride==binding.stride&&old.offset==offset&&old.normalized==a.normalized&&old.integer==a.integer;
        if(!Options.BATCH||!same){if(a.integer)GL30.glVertexAttribIPointer(index,a.size,a.type,binding.stride,offset);else GL20.glVertexAttribPointer(index,a.size,a.type,a.normalized,binding.stride,offset);if(Options.INSTANCE_GROUPS&&old!=null)old.set(binding.buffer,a.size,a.type,binding.stride,offset,a.normalized,a.integer);else{vao.live.put(index,new Pointer(binding.buffer,a.size,a.type,binding.stride,offset,a.normalized,a.integer));Counters.add(Counters.Key.POINTER_STATE_ALLOCATIONS,1);}Counters.add(Counters.Key.POINTER_UPDATES,1);}else Counters.add(Counters.Key.POINTER_CACHE_HITS,1);
        Integer divisor=vao.divisors.get(index);if(!Options.BATCH||divisor==null||divisor!=binding.divisor){GL33.glVertexAttribDivisor(index,binding.divisor);vao.divisors.put(index,binding.divisor);Counters.add(Counters.Key.DIVISOR_UPDATES,1);}
    }
    private static void rawPointer(int index,int size,int type,boolean normalized,int stride,long offset,boolean integer){
        Vao v=vao();v.prepared=null;Attribute a=v.attributes.computeIfAbsent(index,k->new Attribute());Binding old=v.bindings.get(a.binding);int divisor=old==null?0:old.divisor;
        Binding binding=v.bindings.computeIfAbsent(index,k->new Binding());binding.buffer=GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);binding.stride=stride;binding.advance=stride==0?size*(type==GL11.GL_BYTE||type==GL11.GL_UNSIGNED_BYTE?1:type==GL11.GL_SHORT||type==GL11.GL_UNSIGNED_SHORT||type==GL30.GL_HALF_FLOAT?2:type==GL11.GL_DOUBLE?8:4):stride;binding.offset=offset;binding.divisor=divisor;
        a.binding=index;a.relative=0;a.size=size;a.type=type;a.normalized=normalized;a.integer=integer;v.live.remove(index);
    }
    public static void glVertexAttribPointer(int index,int size,int type,boolean normalized,int stride,long pointer){GL20.glVertexAttribPointer(index,size,type,normalized,stride,pointer);rawPointer(index,size,type,normalized,stride,pointer,false);}
    public static void glVertexAttribIPointer(int index,int size,int type,int stride,long pointer){GL30.glVertexAttribIPointer(index,size,type,stride,pointer);rawPointer(index,size,type,false,stride,pointer,true);}
    public static void glVertexAttribDivisor(int index,int divisor){GL33.glVertexAttribDivisor(index,divisor);Vao v=vao();v.prepared=null;Attribute a=v.attributes.get(index);if(a!=null){Binding binding=v.bindings.get(a.binding);if(binding!=null)binding.divisor=divisor;}v.divisors.remove(index);}
    private static int currentProgram(){Counters.add(Counters.Key.PROGRAM_QUERIES,1);return GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);}
    private static Locations locations(State state,int program){
        long revision=ContextResources.programRevision(program);Locations cached=state.locations.get(program);
        if(Options.LOCATIONS&&cached!=null&&cached.revision==revision){Counters.add(Counters.Key.LOCATIONS_HITS,1);return cached;}
        Counters.add(Counters.Key.LOCATIONS_MISSES,1);long started=Counters.now();
        Locations result;try{result=new Locations(revision,GL20.glGetUniformLocation(program,"vmcompatBaseInstance"),GL20.glGetUniformLocation(program,"vmcompatDrawId"));}finally{Counters.add(Counters.Key.LOCATION_CALLS,2);Counters.elapsed(Counters.Key.LOCATION_NS,started);}
        if(Options.LOCATIONS)state.locations.put(program,result);return result;
    }
    private record Instanced(int index,Attribute attribute,Binding binding){}
    private static final class InstanceBatch implements AutoCloseable {
        final State state;final Vao vertex;final int program;final Locations fixed;final Instanced[] attributes;int saved,current,lastBase=Integer.MIN_VALUE,lastDraw=Integer.MIN_VALUE;
        InstanceBatch(){long at=Counters.now();state=STATES.get();vertex=state.vaos.computeIfAbsent(state.vao,k->new Vao());program=state.preparedProgram;fixed=Options.BATCH&&Options.LOCATIONS?locations(state,program):null;
            if(Options.INSTANCE_GROUPS&&vertex.prepared!=null){attributes=vertex.prepared;Counters.add(Counters.Key.INSTANCE_GROUP_HITS,1);}
            else {ArrayList<Instanced> list=new ArrayList<>();for(var e:vertex.attributes.entrySet()){Binding binding=vertex.bindings.get(e.getValue().binding);if(binding!=null&&binding.buffer!=0&&binding.divisor!=0)list.add(new Instanced(e.getKey(),e.getValue(),binding));}
                if(Options.INSTANCE_GROUPS)list.sort(Comparator.comparingInt((Instanced x)->x.binding.buffer).thenComparingInt(x->x.attribute.binding).thenComparingInt(x->x.index));attributes=list.toArray(Instanced[]::new);if(Options.INSTANCE_GROUPS)vertex.prepared=attributes;Counters.add(Counters.Key.INSTANCE_GROUP_BUILDS,1);}
            int groups=0,lastBinding=-1;for(Instanced a:attributes)if(lastBinding!=a.attribute.binding){groups++;lastBinding=a.attribute.binding;}Counters.add(Counters.Key.INSTANCED_ATTRIBUTES,attributes.length);Counters.add(Counters.Key.INSTANCED_BINDING_GROUPS,groups);
            if(Options.BATCH&&attributes.length!=0)saved=current=GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
            Counters.elapsed(Counters.Key.BATCH_SETUP_NS,at);
        }
        void set(int base,int draw){
            long at=Counters.now();if(lastBase!=base)Counters.add(Counters.Key.BASE_CHANGES,1);
            int selected=Options.BATCH?program:currentProgram();Locations l=fixed!=null?fixed:locations(state,selected);
            if(l.base>=0&&(!Options.BATCH||lastBase!=base))GL20.glUniform1i(l.base,base);
            if(l.draw>=0&&(!Options.BATCH||lastDraw!=draw))GL20.glUniform1i(l.draw,draw);
            if(!Options.BATCH){for(var e:vertex.attributes.entrySet()){Binding binding=vertex.bindings.get(e.getValue().binding);if(binding!=null&&binding.divisor!=0)apply(e.getKey(),e.getValue(),base);}}
            else if(lastBase!=base)for(Instanced a:attributes){if(current!=a.binding.buffer){GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER,a.binding.buffer);current=a.binding.buffer;Counters.add(Counters.Key.ARRAY_BUFFER_SWITCHES,1);}pointer(vertex,a.index,a.attribute,a.binding,base);}
            lastBase=base;lastDraw=draw;Counters.elapsed(Counters.Key.INSTANCE_STATE_NS,at);
        }
        public void close(){long at=Counters.now();try{set(0,0);}finally{if(Options.BATCH&&attributes.length!=0&&current!=saved)GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER,saved);Counters.elapsed(Counters.Key.BATCH_FINISH_NS,at);}}
    }
    static boolean farLayout(int id,int buffer){Vao v=STATES.get().vaos.get(id);if(v==null)return false;int[] sizes={3,2,4,3,1,1},types={GL11.GL_FLOAT,GL11.GL_FLOAT,GL11.GL_UNSIGNED_SHORT,GL11.GL_BYTE,GL11.GL_FLOAT,GL11.GL_INT},offsets={0,12,20,28,32,36};for(int i=0;i<6;i++){Attribute a=v.attributes.get(i);if(a==null)return false;Binding b=v.bindings.get(a.binding);if(b==null||b.buffer!=buffer||b.stride!=40||b.divisor!=0||b.offset+a.relative!=offsets[i]||a.size!=sizes[i]||a.type!=types[i]||a.integer!=(i==5)||a.normalized!=(i==2||i==3))return false;}return true;}
    static void farArrays(int mode,IntBuffer first,IntBuffer count){int p=prepare();long at=Counters.now();int issued=0;for(int i=count.position();i<count.limit();i++)if(count.get(i)>0)issued++;try{if(!skip)GL14.glMultiDrawArrays(mode,first,count);Counters.add(Counters.Key.BATCHES,1);Counters.add(Counters.Key.NATIVE_DRAWS,1);Counters.add(Counters.Key.LOGICAL_DRAWS,issued);Counters.add(Counters.Key.ROWS_SINGLE,issued);Telemetry.indirect(count.remaining(),issued);PassTiming.nativeDraw();}finally{Counters.elapsed(Counters.Key.DRAW_SUBMIT_NS,at);PassTiming.submit(at);finish(p,mode);}}

    /** Set while the prepared program cannot be drawn (see Packing.Oversized); cleared by the next prepare. Render thread only. */
    static boolean skip;
    private static int prepare(){skip=false;HangTrace.step("texture-views");Textures.synchronizeViews();HangTrace.step("buffer-ranges");Buffers.synchronizeRanges();HangTrace.step("legacy-prepare");int previous=currentProgram();int p=Legacy.prepare(previous);HangTrace.program(p);STATES.get().preparedProgram=p;HangTrace.step("storage-buffers");StorageBuffers.prepare(p);HangTrace.step("sampler-bindings");Samplers.beforeDraw(p);HangTrace.step("feedback");FeedbackSnapshots.prepare(p);HangTrace.step("prepared");return previous;}
    private static void finish(int old,int mode){HangTrace.step("idle");if(old==0)GL20.glUseProgram(0);Textures.markDraw(mode,old);}
    private static void arrayNative(int mode,int first,int count,int instances){if(skip)return;HangTrace.draw(mode,count,instances);try{Counters.add(Counters.Key.NATIVE_DRAWS,1);PassTiming.nativeDraw();if(Options.SINGLE_INSTANCE&&instances==1)GL11.glDrawArrays(mode,first,count);else GL31.glDrawArraysInstanced(mode,first,count,instances);}finally{HangTrace.step("native-return");}}
    private static void arrays(int mode,int first,int count,int instances){long at=Counters.now();Counters.add(Counters.Key.LOGICAL_DRAWS,1);Counters.add(instances==1?Counters.Key.ROWS_SINGLE:Counters.Key.ROWS_MULTI,1);try{if(mode==GL11.GL_QUADS){for(int i=0;i+3<count;i+=4)arrayNative(GL11.GL_TRIANGLE_FAN,first+i,4,instances);}else arrayNative(mode,first,count,instances);}finally{Counters.elapsed(Counters.Key.DRAW_SUBMIT_NS,at);PassTiming.submit(at);}}
    private static int indexBytes(int type){return switch(type){case GL11.GL_UNSIGNED_BYTE->1;case GL11.GL_UNSIGNED_SHORT->2;case GL11.GL_UNSIGNED_INT->4;default->throw new IllegalArgumentException("Index type");};}
    private static void elementNative(int mode,int count,int type,long at,int instances,int base){if(skip)return;HangTrace.draw(mode,count,instances);try{Counters.add(Counters.Key.NATIVE_DRAWS,1);PassTiming.nativeDraw();if(Options.SINGLE_INSTANCE&&instances==1)GL32.glDrawElementsBaseVertex(mode,count,type,at,base);else GL32.glDrawElementsInstancedBaseVertex(mode,count,type,at,instances,base);}finally{HangTrace.step("native-return");}}
    private static void elements(int mode,int count,int type,long at,int instances,int base){long started=Counters.now();Counters.add(Counters.Key.LOGICAL_DRAWS,1);Counters.add(instances==1?Counters.Key.ROWS_SINGLE:Counters.Key.ROWS_MULTI,1);try{if(mode==GL11.GL_QUADS){int size=indexBytes(type);for(int i=0;i+3<count;i+=4)elementNative(GL11.GL_TRIANGLE_FAN,4,type,at+(long)i*size,instances,base);}else elementNative(mode,count,type,at,instances,base);}finally{Counters.elapsed(Counters.Key.DRAW_SUBMIT_NS,started);PassTiming.submit(started);}}
    public static void glDrawArrays(int mode,int first,int count){glDrawArraysInstanced(mode,first,count,1);}
    public static void glDrawArraysInstanced(int mode,int first,int count,int instances){if(Opaque.direct())return;int p=prepare();try{arrays(mode,first,count,instances);}finally{finish(p,mode);}}
    public static void glDrawElements(int mode,int count,int type,long at){glDrawElementsInstancedBaseVertex(mode,count,type,at,1,0);}
    public static void glDrawElementsBaseVertex(int mode,int count,int type,long at,int base){glDrawElementsInstancedBaseVertex(mode,count,type,at,1,base);}
    public static void glDrawRangeElements(int mode,int start,int end,int count,int type,long at){glDrawElements(mode,count,type,at);}
    public static void glDrawElementsInstanced(int mode,int count,int type,long at,int instances){glDrawElementsInstancedBaseVertex(mode,count,type,at,instances,0);}
    public static void glDrawElementsInstancedBaseVertex(int mode,int count,int type,long at,int instances,int base){if(Opaque.direct())return;int p=prepare();try{elements(mode,count,type,at,instances,base);}finally{finish(p,mode);}}
    public static void glDrawArraysInstancedBaseInstance(int mode,int first,int count,int instances,int base){if(Opaque.direct())return;int p=prepare();try(InstanceBatch batch=new InstanceBatch()){batch.set(base,0);arrays(mode,first,count,instances);}finally{finish(p,mode);}}
    private static final class Survey{long calls,rows,single,multiInstance,duplicateBaseVertex,unsortedBaseVertex,sharedBase,indexCount;int maxRows;String pass="";}
    private static final Map<String,Survey> SURVEYS=new HashMap<>();private static final Set<Integer> SURVEYED=new HashSet<>();private static long surveyLogged;
    /** One line per distinct program and instanced layout: what a merged draw would have to reproduce. */
    private static void survey(InstanceBatch batch,int mode,int type,ByteBuffer data,int count,int step,boolean indexed){
        StringBuilder key=new StringBuilder("program=").append(batch.program).append(" mode=").append(mode).append(indexed?" indexed type="+type:" arrays").append(" drawId=").append(batch.fixed!=null&&batch.fixed.draw>=0).append(" baseUniform=").append(batch.fixed!=null&&batch.fixed.base>=0).append(" instanced=[");
        Map<Integer,Integer> buffers=new HashMap<>();
        for(Instanced a:batch.attributes)key.append(a.index).append(':').append(a.attribute.size).append('x').append(a.attribute.type).append(a.attribute.integer?"i":a.attribute.normalized?"n":"").append("+rel").append(a.attribute.relative).append("/stride").append(a.binding.stride).append("/div").append(a.binding.divisor).append("/b").append(buffers.computeIfAbsent(a.binding.buffer,k->buffers.size())).append(' ');
        key.append(']');
        Survey s=SURVEYS.computeIfAbsent(key.toString(),k->new Survey());if(s.calls==0&&SURVEYED.add(batch.program))Shaders.dumpProgram(batch.program,"survey");s.calls++;s.maxRows=Math.max(s.maxRows,count);
        if(s.pass.isEmpty())for(StackTraceElement e:Thread.currentThread().getStackTrace())if(e.getClassName().startsWith("viewpoint.render.")&&e.getClassName().endsWith("Pass")){s.pass=e.getClassName().substring(17)+"."+e.getMethodName();break;}
        Set<Integer> vertices=new HashSet<>(),bases=new HashSet<>();int last=Integer.MIN_VALUE;
        for(int i=0;i<count;i++){int at=i*step,n=data.getInt(at),instances=data.getInt(at+4);if(n==0||instances==0)continue;s.rows++;s.indexCount+=n;if(instances==1)s.single++;else s.multiInstance++;
            int baseVertex=indexed?data.getInt(at+12):data.getInt(at+8),base=data.getInt(at+(indexed?16:12));
            if(!vertices.add(baseVertex))s.duplicateBaseVertex++;if(baseVertex<last)s.unsortedBaseVertex++;last=baseVertex;if(!bases.add(base))s.sharedBase++;}
        long now=System.nanoTime();if(surveyLogged==0)surveyLogged=now;
        if(now-surveyLogged>30_000_000_000L){surveyLogged=now;
            SURVEYS.entrySet().stream().sorted((x,y)->Long.compare(y.getValue().rows,x.getValue().rows)).limit(40).forEach(e->{Survey v=e.getValue();Log.info("Batch survey: pass="+v.pass+" calls="+v.calls+" rows="+v.rows+" maxRows="+v.maxRows+" single="+v.single+" multiInstance="+v.multiInstance+" duplicateBaseVertex="+v.duplicateBaseVertex+" unsortedBaseVertex="+v.unsortedBaseVertex+" sharedBase="+v.sharedBase+" indices/row="+(v.indexCount/Math.max(1,v.rows))+" "+e.getKey());});
            SURVEYS.clear();}
    }
    // Render thread only.
    private static final long[] LOOKUP_KEYS=new long[Shaders.MERGE_ROWS];private static final java.nio.IntBuffer LOOKUP_TABLE=org.lwjgl.BufferUtils.createIntBuffer(Shaders.MERGE_ROWS*2);
    private static final Map<Long,int[]> MESH_LOCATIONS=new HashMap<>();
    private static final long[] MESH_SORT=new long[Shaders.MESH_ROWS];private static final int[] MESH_BASES=new int[Shaders.MESH_ROWS];
    private static final java.nio.IntBuffer MESH_KEYS=org.lwjgl.BufferUtils.createIntBuffer(Shaders.MESH_ROWS),MESH_FIRSTS=org.lwjgl.BufferUtils.createIntBuffer(Shaders.MESH_ROWS),MESH_COUNTS=org.lwjgl.BufferUtils.createIntBuffer(Shaders.MESH_ROWS);
    private static final java.nio.FloatBuffer MESH_DATA=org.lwjgl.BufferUtils.createFloatBuffer(Shaders.MESH_ROWS*12);
    private static final long[] meshStats=new long[8];private static long meshLogged;
    private static int refuseMesh(int reason){meshStats[reason]++;return -1;}
    /** The surface batches: every row is one instance and takes aMesh, aMeshFade and aMeshBelow from one 48-byte record. Issued as multi-draws of up to 64 rows when the records are known on the CPU and the rows start at distinct vertices. Returns the rows issued, or -1. */
    private static int lookupMesh(InstanceBatch batch,int mode,int type,ByteBuffer data,int count,int step,boolean indexed){
        long started=System.nanoTime();
        if(started-meshLogged>20_000_000_000L){if(meshLogged!=0)Log.info("Merge mesh: calls="+meshStats[0]+" rows="+meshStats[1]+" native="+meshStats[2]+" ns/row="+(meshStats[3]/Math.max(1,meshStats[1]))+" refused: layout="+meshStats[4]+" instances="+meshStats[5]+" unknownRecords="+meshStats[6]+" duplicateVertex="+meshStats[7]);meshLogged=started;Arrays.fill(meshStats,0);}
        if(count<2||batch.fixed==null||batch.fixed.draw>=0||batch.fixed.base>=0||batch.attributes.length!=3)return refuseMesh(4);
        Binding binding=batch.attributes[0].binding;if(binding.divisor!=1||binding.advance!=48)return refuseMesh(4);
        for(int k=0;k<3;k++){Instanced a=batch.attributes[k];if(a.binding.buffer!=binding.buffer||a.binding.offset!=binding.offset||a.binding.advance!=48||a.binding.divisor!=1||a.attribute.size!=4||a.attribute.type!=GL11.GL_FLOAT||a.attribute.integer||a.attribute.relative!=k*16)return refuseMesh(4);}
        int[] where=MESH_LOCATIONS.computeIfAbsent(((long)batch.program<<32)^ContextResources.programRevision(batch.program),k->new int[]{GL20.glGetUniformLocation(batch.program,"vmMeshCount"),GL20.glGetUniformLocation(batch.program,"vmMeshKeys[0]"),GL20.glGetUniformLocation(batch.program,"vmMeshData[0]")});
        if(where[0]<0||where[1]<0||where[2]<0)return refuseMesh(4);
        int baseAt=indexed?16:12,rows=0,low=Integer.MAX_VALUE,high=Integer.MIN_VALUE;
        for(int i=0;i<count;i++){int at=i*step,n=data.getInt(at),instances=data.getInt(at+4);if(n==0||instances==0)continue;if(instances!=1)return refuseMesh(5);int base=data.getInt(at+baseAt);if(base<0)return refuseMesh(5);low=Math.min(low,base);high=Math.max(high,base);rows++;}
        if(rows<2)return refuseMesh(4);
        long span=((long)high-low+1)*48;if(span>1<<20)return refuseMesh(6);
        ByteBuffer records=Buffers.known(binding.buffer,binding.offset+(long)low*48,(int)span);if(records==null)return refuseMesh(6);
        Run run=indexed?RUNS.get():null;if(run!=null)run.reset(Math.min(rows,Shaders.MESH_ROWS));
        for(int pass=0;pass<2;pass++){int filled=0;if(run!=null)run.clear();MESH_FIRSTS.clear();MESH_COUNTS.clear();
            for(int i=0;i<=count;i++){
                boolean row=false;int n=0,first=0,key=0,base=0;
                if(i<count){int at=i*step;n=data.getInt(at);row=n!=0&&data.getInt(at+4)!=0;if(row){first=data.getInt(at+8);key=indexed?data.getInt(at+12):first;base=data.getInt(at+baseAt);}}
                if(row){if(key<0)return refuseMesh(7);MESH_SORT[filled]=((long)key<<32)|filled;MESH_BASES[filled]=base;filled++;
                    if(pass==1){if(run!=null)run.add(n,Integer.toUnsignedLong(first)*indexBytes(type),key);else{MESH_FIRSTS.put(first);MESH_COUNTS.put(n);}}}
                if(filled==Shaders.MESH_ROWS||i==count&&filled>0){
                    Arrays.sort(MESH_SORT,0,filled);for(int k=1;k<filled;k++)if(MESH_SORT[k]>>>32==MESH_SORT[k-1]>>>32)return refuseMesh(7);
                    if(pass==1){MESH_KEYS.clear();MESH_DATA.clear();
                        for(int k=0;k<filled;k++){MESH_KEYS.put((int)(MESH_SORT[k]>>>32));int from=(MESH_BASES[(int)MESH_SORT[k]]-low)*48;for(int f=0;f<12;f++)MESH_DATA.put(records.getFloat(from+f*4));}
                        MESH_KEYS.flip();MESH_DATA.flip();
                        GL20.glUniform1iv(where[1],MESH_KEYS);GL20.glUniform4fv(where[2],MESH_DATA);GL20.glUniform1i(where[0],filled);
                        Counters.add(Counters.Key.LOGICAL_DRAWS,filled);Counters.add(Counters.Key.ROWS_SINGLE,filled);long at=Counters.now();
                        try{if(!skip){HangTrace.draw(mode,filled,1);Counters.add(Counters.Key.NATIVE_DRAWS,1);PassTiming.nativeDraw();
                            if(run!=null){run.counts.flip();run.bases.flip();run.offsets.flip();GL32.glMultiDrawElementsBaseVertex(mode,run.counts,type,run.offsets,run.bases);}
                            else{MESH_FIRSTS.flip();MESH_COUNTS.flip();GL14.glMultiDrawArrays(mode,MESH_FIRSTS,MESH_COUNTS);}}}
                        finally{HangTrace.step("native-return");Counters.elapsed(Counters.Key.DRAW_SUBMIT_NS,at);PassTiming.submit(at);meshStats[2]++;}}
                    filled=0;if(run!=null)run.clear();MESH_FIRSTS.clear();MESH_COUNTS.clear();}
            }
        }
        GL20.glUniform1i(where[0],0);
        meshStats[0]++;meshStats[1]+=rows;meshStats[3]+=System.nanoTime()-started;return rows;
    }
    private static final Map<Long,int[]> MERGE_LOCATIONS=new HashMap<>();
    private static final long[] lookupStats=new long[8];private static long lookupLogged;
    private static int refuse(int reason){lookupStats[reason]++;return -1;}
    /** Issues the whole batch as multi-draws when each row is one instance, the only instanced attribute is one int, the base vertices are distinct and the ints are known on the CPU. Returns the rows issued, or -1 to leave the batch to the per-row path. */
    private static int lookup(InstanceBatch batch,int mode,int type,ByteBuffer data,int count,int step){
        long started=System.nanoTime();
        if(started-lookupLogged>20_000_000_000L){if(lookupLogged!=0)Log.info("Merge lookup: calls="+lookupStats[0]+" rows="+lookupStats[1]+" native="+lookupStats[2]+" ns/row="+(lookupStats[3]/Math.max(1,lookupStats[1]))+" refused: layout="+lookupStats[4]+" instances="+lookupStats[5]+" unknownIds="+lookupStats[6]+" duplicateVertex="+lookupStats[7]);lookupLogged=started;Arrays.fill(lookupStats,0);}
        if(count<2||batch.fixed==null||batch.fixed.draw>=0||batch.fixed.base>=0||batch.attributes.length!=1)return refuse(4);
        Instanced a=batch.attributes[0];if(a.attribute.size!=1||a.attribute.type!=GL11.GL_INT||!a.attribute.integer||a.binding.divisor!=1||a.binding.advance!=4)return refuse(4);
        int[] where=MERGE_LOCATIONS.computeIfAbsent(((long)batch.program<<32)^ContextResources.programRevision(batch.program),k->new int[]{GL20.glGetUniformLocation(batch.program,"vmMergeCount"),GL20.glGetUniformLocation(batch.program,"vmMergeRows[0]")});
        if(where[0]<0||where[1]<0)return refuse(4);
        int rows=0,low=Integer.MAX_VALUE,high=Integer.MIN_VALUE;
        for(int i=0;i<count;i++){int at=i*step,n=data.getInt(at),instances=data.getInt(at+4);if(n==0||instances==0)continue;if(instances!=1)return refuse(5);int base=data.getInt(at+16);if(base<0)return refuse(5);low=Math.min(low,base);high=Math.max(high,base);rows++;}
        if(rows<2)return refuse(4);
        long span=((long)high-low+1)*4;if(span>1<<20)return refuse(6);
        ByteBuffer ids=Buffers.known(a.binding.buffer,a.binding.offset+a.attribute.relative+(long)low*4,(int)span);if(ids==null)return refuse(6);
        Run run=RUNS.get();run.reset(Math.min(rows,Shaders.MERGE_ROWS));long[] keys=LOOKUP_KEYS;java.nio.IntBuffer table=LOOKUP_TABLE;
        // First pass over every chunk: nothing is drawn unless all of them have distinct base vertices.
        for(int pass=0;pass<2;pass++){int filled=0;
            for(int i=0;i<=count;i++){
                boolean row=false;int n=0,first=0,baseVertex=0,base=0;
                if(i<count){int at=i*step;n=data.getInt(at);row=n!=0&&data.getInt(at+4)!=0;if(row){first=data.getInt(at+8);baseVertex=data.getInt(at+12);base=data.getInt(at+16);}}
                if(row){if(baseVertex<0)return refuse(7);keys[filled++]=((long)baseVertex<<32)|(ids.getInt((base-low)*4)&0xffffffffL);if(pass==1)run.add(n,Integer.toUnsignedLong(first)*indexBytes(type),baseVertex);}
                if(filled==Shaders.MERGE_ROWS||i==count&&filled>0){
                    Arrays.sort(keys,0,filled);for(int k=1;k<filled;k++)if(keys[k]>>>32==keys[k-1]>>>32)return refuse(7);
                    if(pass==1){table.clear();for(int k=0;k<filled;k++){table.put((int)(keys[k]>>>32)).put((int)keys[k]);}table.flip();
                        GL20.glUniform2iv(where[1],table);GL20.glUniform1i(where[0],filled);
                        Counters.add(Counters.Key.LOGICAL_DRAWS,filled);Counters.add(Counters.Key.ROWS_SINGLE,filled);long at=Counters.now();
                        try{if(!skip){HangTrace.draw(mode,filled,1);Counters.add(Counters.Key.NATIVE_DRAWS,1);PassTiming.nativeDraw();run.counts.flip();run.bases.flip();run.offsets.flip();GL32.glMultiDrawElementsBaseVertex(mode,run.counts,type,run.offsets,run.bases);}}
                        finally{HangTrace.step("native-return");Counters.elapsed(Counters.Key.DRAW_SUBMIT_NS,at);PassTiming.submit(at);run.clear();lookupStats[2]++;}}
                    filled=0;}
            }
        }
        GL20.glUniform1i(where[0],0);
        lookupStats[0]++;lookupStats[1]+=rows;lookupStats[3]+=System.nanoTime()-started;return rows;
    }
    private static final class Run{
        java.nio.IntBuffer counts,bases;org.lwjgl.PointerBuffer offsets;int length,base,row,capacity;
        void reset(int rows){if(rows>capacity){capacity=Math.max(rows,capacity*2);counts=org.lwjgl.BufferUtils.createIntBuffer(capacity);bases=org.lwjgl.BufferUtils.createIntBuffer(capacity);offsets=org.lwjgl.BufferUtils.createPointerBuffer(capacity);}clear();}
        void clear(){length=0;counts.clear();bases.clear();offsets.clear();}
        void add(int count,long offset,int baseVertex){counts.put(count);offsets.put(offset);bases.put(baseVertex);length++;}
    }
    private static final ThreadLocal<Run> RUNS=ThreadLocal.withInitial(Run::new);
    private static long mergedRows,mergedCalls,mergedNs,mergeLogged;
    private static void flush(Run run,InstanceBatch batch,int mode,int type){
        if(run.length==0)return;
        batch.set(run.base,run.row);
        if(run.length==1){elements(mode,run.counts.get(0),type,run.offsets.get(0),1,run.bases.get(0));run.clear();return;}
        long started=Counters.now();Counters.add(Counters.Key.LOGICAL_DRAWS,run.length);Counters.add(Counters.Key.ROWS_SINGLE,run.length);
        try{if(!skip){HangTrace.draw(mode,run.length,1);Counters.add(Counters.Key.NATIVE_DRAWS,1);PassTiming.nativeDraw();run.counts.flip();run.bases.flip();run.offsets.flip();GL32.glMultiDrawElementsBaseVertex(mode,run.counts,type,run.offsets,run.bases);}}
        finally{HangTrace.step("native-return");Counters.elapsed(Counters.Key.DRAW_SUBMIT_NS,started);PassTiming.submit(started);
            long now=System.nanoTime();mergedRows+=run.length;mergedCalls++;mergedNs+=now-started;
            if(now-mergeLogged>20_000_000_000L){if(mergeLogged!=0)Log.info("Merged runs: calls="+mergedCalls+" rows="+mergedRows+" ns/row="+(mergedNs/Math.max(1,mergedRows))+" ns/call="+(mergedNs/Math.max(1,mergedCalls)));mergeLogged=now;mergedRows=mergedCalls=mergedNs=0;}
            run.clear();}
    }
    private static void multi(int mode,int type,long offset,int count,int stride,boolean indexed){HangTrace.step("indirect-commands");
        if(count<0)throw new IllegalArgumentException("Negative draw count");if(count==0)return;
        int row=indexed?20:16,step=stride==0?row:stride;if(step<row||step%4!=0)throw new IllegalArgumentException("Indirect stride");
        ByteBuffer data=Buffers.commands(GL40.GL_DRAW_INDIRECT_BUFFER,offset,Math.addExact(Math.multiplyExact(count-1,step),row));
        int issued=0;int p=prepare();if(Opaque.capture(mode,data,count,stride,indexed)){finish(p,mode);return;}Counters.add(Counters.Key.BATCHES,1);try(InstanceBatch batch=new InstanceBatch()){
            // A run is a stretch of consecutive single-instance rows with one base instance. The program must not read the draw id, which a merged call cannot vary.
            if(Options.BATCH_SURVEY)survey(batch,mode,type,data,count,step,indexed);
            int merged=Options.MERGE_LOOKUP&&indexed&&mode!=GL11.GL_QUADS?lookup(batch,mode,type,data,count,step):-1;if(merged<0&&Options.MERGE_MESH&&mode!=GL11.GL_QUADS)merged=lookupMesh(batch,mode,type,data,count,step,indexed);if(merged>=0){issued=merged;return;}
            boolean merge=Options.MERGE_RUNS&&indexed&&mode!=GL11.GL_QUADS&&batch.fixed!=null&&batch.fixed.draw<0;Run run=merge?RUNS.get():null;if(run!=null)run.reset(count);
            for(int i=0;i<count;i++){int at=i*step,n=data.getInt(at),instances=data.getInt(at+4);if(n==0||instances==0)continue;issued++;int first=data.getInt(at+8),base=data.getInt(at+(indexed?16:12));
                if(merge&&instances==1){if(run.length>0&&run.base!=base)flush(run,batch,mode,type);if(run.length==0){run.base=base;run.row=i;}run.add(n,Integer.toUnsignedLong(first)*indexBytes(type),data.getInt(at+12));continue;}
                if(run!=null)flush(run,batch,mode,type);
                batch.set(base,i);if(indexed)elements(mode,n,type,Integer.toUnsignedLong(first)*indexBytes(type),instances,data.getInt(at+12));else arrays(mode,first,n,instances);}
            if(run!=null)flush(run,batch,mode,type);}
        finally{Telemetry.indirect(count,issued);finish(p,mode);}
    }
    public static void glMultiDrawArraysIndirect(int mode,long at,int count,int stride){multi(mode,0,at,count,stride,false);}
    public static void glMultiDrawElementsIndirect(int mode,int type,long at,int count,int stride){multi(mode,type,at,count,stride,true);}
    public static void glDeleteVertexArrays(int id){STATES.get().vaos.remove(id);GL30.glDeleteVertexArrays(id);}
    public static void glDeleteVertexArrays(int[] ids){for(int id:ids)glDeleteVertexArrays(id);}
    public static void glDeleteVertexArrays(IntBuffer ids){for(int i=ids.position();i<ids.limit();i++)glDeleteVertexArrays(ids.get(i));}
    public static void glEnableVertexAttribArray(int index){GL20.glEnableVertexAttribArray(index);vao().prepared=null;}
    public static void glDisableVertexAttribArray(int index){GL20.glDisableVertexAttribArray(index);vao().prepared=null;}
    public static void bufferDeleted(int id){State s=STATES.get();for(Vao v:s.vaos.values()){v.prepared=null;v.live.entrySet().removeIf(e->e.getValue().buffer==id);}}
    public static void deletedProgram(int p){STATES.get().locations.remove(p);}
    public static void divisorsUnknown(){Vao v=vao();v.prepared=null;v.live.clear();v.divisors.clear();}
}

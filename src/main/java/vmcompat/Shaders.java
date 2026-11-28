package vmcompat;

import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import org.lwjgl.opengl.*;

public final class Shaders {
    private static final Map<Integer,Boolean> GEOMETRY=new HashMap<>();
    public static boolean triangleOutput(int program){return Boolean.FALSE.equals(GEOMETRY.get(program));}
    private static final Map<Integer,String> SOURCES=new HashMap<>();
    private static final Map<Integer,String> FRAGMENTS=new HashMap<>();
    private static final Map<Integer,String> VERTEX_SOURCES=new HashMap<>();
    public static String fragmentSource(int program){return FRAGMENTS.get(program);}
    public static String vertexSource(int program){return VERTEX_SOURCES.get(program);}
    private static final Map<Integer,List<Integer>> ATTACHED=new HashMap<>();
    private static final Set<Integer> LEGACY_PROGRAMS=new HashSet<>();
    private static final Map<Integer,Integer> LEGACY_ATTRIBUTES=new HashMap<>();
    private static final Set<Integer> LEGACY_SHADERS=new HashSet<>();
    private static final Map<Integer,Boolean> VERTICES=new HashMap<>();
    private static final Set<Integer> VP_SHADERS=new HashSet<>();
    public static boolean legacy(int program){return LEGACY_PROGRAMS.contains(program);}
    public static int legacyAttributes(int program){return LEGACY_ATTRIBUTES.getOrDefault(program,0);}
    public static void gameSource(int shader,CharSequence source){source(shader,source.toString(),true,false);}
    public static void vpSource(int shader,CharSequence source){source(shader,source.toString(),false,true);}
    public static void coreSource(int shader,CharSequence source){source(shader,source.toString(),false,false);}
    private static void source(int shader,String text,boolean game,boolean vp){
        int kind=GL20.glGetShaderi(shader,GL20.GL_SHADER_TYPE);
        VERTICES.put(shader,kind==GL20.GL_VERTEX_SHADER);LEGACY_SHADERS.remove(shader);VP_SHADERS.remove(shader);if(vp)VP_SHADERS.add(shader);
        String converted=convert(text,kind==GL20.GL_VERTEX_SHADER,game);
        if(game&&converted.contains("vmcompat"))LEGACY_SHADERS.add(shader);
        SOURCES.put(shader,converted);GL20.glShaderSource(shader,converted);
    }
    public static String convert(String input,boolean vertex,boolean game){
        String source=NativeSamplers.rewrite(WordStorage.convert(StorageBuffers.convert(input))).replace("\uFEFF","");
        source="#version 410 core\n"+source.replaceAll("(?m)^\\s*#version\\s+\\d+[^\\n]*", "");
        source=source.replaceAll("(?m)^\\s*#extension\\s+GL_ARB_(?:shading_language_420pack|shader_draw_parameters|explicit_uniform_location)\\s*:[^\\n]*", "");
        source=source.replaceAll("layout\\s*\\(\\s*binding\\s*=\\s*\\d+\\s*\\)", "");
        source=source.replaceAll(",\\s*binding\\s*=\\s*\\d+", "");
        source=source.replaceAll("binding\\s*=\\s*\\d+\\s*,", "");
        // GLSL 4.1 reserves `sample`; older shader sources use it as a parameter name.
        if(Pattern.compile("\\b(?:int|uint|float|[iub]?vec[234])\\s+sample\\b").matcher(source).find())source=source.replaceAll("\\bsample\\b","vmcompatSampleIndex");
        source=source.replaceAll("(?m)^(\\s*)#if\\s+REFLECTED_CLOUDS\\s*$", "$1#ifndef REFLECTED_CLOUDS\n#define REFLECTED_CLOUDS 0\n#endif\n#if REFLECTED_CLOUDS");
        if(!source.contains("lib/model_textures.glsl has a case for each of 16 slots"))source=source.replaceAll("(?m)(#define\\s+MODEL_TEXTURES\\s+)16\\b", "$16");
        if(!source.contains("lib/atlas_pages.glsl has a case for each of 8 slots"))source=source.replaceAll("(?m)(#define\\s+ATLAS_SLOTS\\s+)8\\b", "$14");
        source=source.replaceAll("\\bgl_BaseInstance(?:ARB)?\\b", "vmcompatBaseInstance").replaceAll("\\bgl_DrawID(?:ARB)?\\b", "vmcompatDrawId");
        String declarations="";
        if(source.contains("vmcompatBaseInstance")&&!source.contains("uniform int vmcompatBaseInstance;"))declarations+="uniform int vmcompatBaseInstance;\n";
        if(source.contains("vmcompatDrawId")&&!source.contains("uniform int vmcompatDrawId;"))declarations+="uniform int vmcompatDrawId;\n";
        if(game){
            source=source.replaceAll("\\battribute\\b","in").replaceAll("\\bvarying\\b",vertex?"out":"in");
            if(source.contains("texture2D")){for(String prefix:new String[]{"","i","u"}){String vector=prefix.isEmpty()?"vec4":prefix+"vec4";declarations+=vector+" vmcompatTexture2D("+prefix+"sampler2D s,vec2 p){return texture(s,p);}\n";declarations+=vector+" vmcompatTexture2D("+prefix+"sampler2D s,vec2 p,float b){return "+(vertex?"textureLod":"texture")+"(s,p,b);}\n";}source=source.replaceAll("\\btexture2D\\b","vmcompatTexture2D");}
            if(source.contains("texture2DLod")){declarations+="vec4 vmcompatTexture2DLod(sampler2D s,vec2 p,float l){return textureLod(s,p,l);}\n";source=source.replaceAll("\\btexture2DLod\\b","vmcompatTexture2DLod");}
            if(source.contains("textureCube")){declarations+="vec4 vmcompatTextureCube(samplerCube s,vec3 p){return texture(s,p);}\n";source=source.replaceAll("\\btextureCube\\b","vmcompatTextureCube");}
            if(source.contains("gl_TexCoord")){declarations+=(vertex?"out":"in")+" vec4 vmcompatTexCoord[8];\n";source=source.replace("gl_TexCoord","vmcompatTexCoord");}
            if(source.contains("gl_FrontColor")){declarations+="out vec4 vmcompatFrontColor;\n";source=source.replace("gl_FrontColor","vmcompatFrontColor");}
            if(!vertex&&source.contains("gl_Color")){declarations+="in vec4 vmcompatFrontColor;\n";source=source.replace("gl_Color","vmcompatFrontColor");}
            if(vertex){
                if(Pattern.compile("\\bgl_Vertex\\b|\\bftransform\\s*\\(").matcher(source).find()){declarations+="layout(location=0) in vec3 vmcompatPosition;\n";source=source.replaceAll("\\bgl_Vertex\\b","vec4(vmcompatPosition,1.0)").replaceAll("\\bftransform\\s*\\(\\s*\\)","(vmcompatMvp * vec4(vmcompatPosition,1.0))");}
                if(source.contains("gl_Color")){declarations+="layout(location=1) in vec4 vmcompatColor;\n";source=source.replace("gl_Color","vmcompatColor");}
                if(source.contains("gl_MultiTexCoord0")){declarations+="layout(location=2) in vec2 vmcompatUV;\n";source=source.replace("gl_MultiTexCoord0","vec4(vmcompatUV,0.0,1.0)");}
                if(source.contains("gl_MultiTexCoord1")){declarations+="layout(location=3) in vec2 vmcompatUV2;\n";source=source.replace("gl_MultiTexCoord1","vec4(vmcompatUV2,0.0,1.0)");}
                source=source.replace("gl_ModelViewProjectionMatrix","vmcompatMvp").replace("gl_ModelViewMatrix","vmcompatModel").replace("gl_ProjectionMatrix","vmcompatProjection");
                if(source.contains("vmcompatMvp"))declarations+="uniform mat4 vmcompatMvp;\n";
                if(source.contains("vmcompatModel"))declarations+="uniform mat4 vmcompatModel;\n";
                if(source.contains("vmcompatProjection"))declarations+="uniform mat4 vmcompatProjection;\n";
            }else if(source.contains("gl_FragColor")){
                declarations+="out vec4 vmcompatFragment;uniform vec2 vmcompatAlpha;\n";
                source=source.replace("gl_FragColor","vmcompatFragment").replaceFirst("void\\s+main\\s*\\(","void vmcompatMain(");
                source+="\nvoid main(){vmcompatMain();float a=vmcompatFragment.a;int f=int(vmcompatAlpha.x);float r=vmcompatAlpha.y;bool pass=f==519||(f==513&&a<r)||(f==514&&a==r)||(f==515&&a<=r)||(f==516&&a>r)||(f==517&&a!=r)||(f==518&&a>=r);if(!pass)discard;}\n";
            }
        }else{source=compatibility(source,vertex);if(vertex&&Options.MERGE_LOOKUP)source=mergeLookup(source);if(vertex&&Options.MERGE_MESH)source=mergeMesh(source);}
        return insertDeclarations(source,declarations);
    }
    static final int MERGE_ROWS=192;
    static final int MESH_ROWS=64;
    private static final Pattern MESH_ATTRIBUTES=Pattern.compile("(?m)^[ \\t]*layout\\s*\\(\\s*location\\s*=\\s*\\d+\\s*\\)\\s*in\\s+vec4\\s+aMesh\\s*;\\s*\\n[ \\t]*layout\\s*\\(\\s*location\\s*=\\s*\\d+\\s*\\)\\s*in\\s+vec4\\s+aMeshFade\\s*;(\\s*\\n[ \\t]*layout\\s*\\(\\s*location\\s*=\\s*\\d+\\s*\\)\\s*in\\s+vec4\\s+aMeshBelow\\s*;)?");
    /** As mergeLookup, for the three per-mesh vec4 of the surface programs. With vmMeshCount 0 the shader behaves as written. */
    static String mergeMesh(String source){
        Matcher attributes=MESH_ATTRIBUTES.matcher(source);if(!attributes.find()||source.contains("vmMeshCount"))return source;
        Matcher main=MERGE_MAIN.matcher(source);if(!main.find(attributes.end()))return source;
        boolean below=attributes.group(1)!=null;
        String helper="\nuniform int vmMeshCount;\nuniform int vmMeshKeys["+MESH_ROWS+"];\nuniform vec4 vmMeshData["+MESH_ROWS*3+"];\nvec4 vmMesh0,vmMesh1,vmMesh2;\nvoid vmMeshResolve(){\n  if(vmMeshCount<=0){vmMesh0=aMesh;vmMesh1=aMeshFade;"+(below?"vmMesh2=aMeshBelow;":"vmMesh2=vec4(0.0);")+"return;}\n  int lo=0,hi=vmMeshCount-1;\n  for(int i=0;i<6;i++){int mid=(lo+hi+1)>>1;if(vmMeshKeys[mid]<=gl_VertexID)lo=mid;else hi=mid-1;}\n  vmMesh0=vmMeshData[lo*3];vmMesh1=vmMeshData[lo*3+1];vmMesh2=vmMeshData[lo*3+2];\n}\n#define aMesh vmMesh0\n#define aMeshFade vmMesh1\n"+(below?"#define aMeshBelow vmMesh2\n":"");
        return source.substring(0,attributes.end())+helper+source.substring(attributes.end(),main.end())+"vmMeshResolve();"+source.substring(main.end());
    }
    private static final Pattern MERGE_ATTRIBUTE=Pattern.compile("(?m)^([ \\t]*layout\\s*\\(\\s*location\\s*=\\s*\\d+\\s*\\)\\s*in\\s+int\\s+aDraw\\s*;)"),MERGE_MAIN=Pattern.compile("void\\s+main\\s*\\(\\s*(?:void)?\\s*\\)\\s*\\{");
    /** Lets one multi-draw stand for many single-instance rows: with vmMergeCount set, aDraw comes from the row that owns gl_VertexID instead of the instanced attribute. With vmMergeCount 0 the shader behaves as written. */
    static String mergeLookup(String source){
        // Far shells only: their rows are whole meshes with their own vertices. Characters and vehicles also have an aDraw but are few, and are left to the per-row path.
        if(!source.contains("uShellRecords"))return source;
        Matcher attribute=MERGE_ATTRIBUTE.matcher(source);if(!attribute.find()||source.contains("vmMergeCount"))return source;
        Matcher main=MERGE_MAIN.matcher(source);if(!main.find(attribute.end()))return source;
        String helper="\nuniform int vmMergeCount;\nuniform ivec2 vmMergeRows["+MERGE_ROWS+"];\nint vmMergeDraw;\nvoid vmMergeResolve(){\n  if(vmMergeCount<=0){vmMergeDraw=aDraw;return;}\n  int lo=0,hi=vmMergeCount-1;\n  for(int i=0;i<8;i++){int mid=(lo+hi+1)>>1;if(vmMergeRows[mid].x<=gl_VertexID)lo=mid;else hi=mid-1;}\n  vmMergeDraw=vmMergeRows[lo].y;\n}\n#define aDraw vmMergeDraw\n";
        return source.substring(0,attribute.end())+helper+source.substring(attribute.end(),main.end())+"vmMergeResolve();"+source.substring(main.end());
    }
    private static final Pattern COMPATIBILITY=Pattern.compile("\\b(?:texture(?:1D|2D|3D|Cube)(?:Lod|Proj|Grad|GradARB|ProjLod)?|texelFetch[123]D|shadow2D(?:Lod|Proj)?|gl_FragData|gl_FragColor)\\b");
    /** Viewpoint hands Minecraft shader packs over in compatibility-profile GLSL, which a macOS core context rejects. Only sources that use those names are touched. */
    static String compatibility(String source,boolean vertex){
        if(!COMPATIBILITY.matcher(source).find())return source;
        source=source.replaceAll("(?m)^\\s*#extension\\s+GL_ARB_(?:shader_texture_lod|uniform_buffer_object|explicit_attrib_location|shading_language_packing|texture_gather|gpu_shader5)\\s*:[^\\n]*", "");
        StringBuilder d=new StringBuilder();
        for(String[] m:new String[][]{{"texture1D","texture"},{"texture2D","texture"},{"texture3D","texture"},{"textureCube","texture"},{"texture1DLod","textureLod"},{"texture2DLod","textureLod"},{"texture3DLod","textureLod"},{"textureCubeLod","textureLod"},{"texture2DProj","textureProj"},{"texture2DProjLod","textureProjLod"},{"texture2DGrad","textureGrad"},{"texture2DGradARB","textureGrad"},{"textureCubeGradARB","textureGrad"},{"texelFetch1D","texelFetch"},{"texelFetch2D","texelFetch"},{"texelFetch3D","texelFetch"}})
            if(Pattern.compile("\\b"+m[0]+"\\b").matcher(source).find())d.append("#ifndef ").append(m[0]).append("\n#define ").append(m[0]).append(' ').append(m[1]).append("\n#endif\n");
        if(Pattern.compile("\\bshadow2D\\b").matcher(source).find())d.append("#ifndef shadow2D\n#define shadow2D(s,p) vec4(texture(s,p))\n#endif\n");
        if(Pattern.compile("\\bshadow2DLod\\b").matcher(source).find())d.append("#ifndef shadow2DLod\n#define shadow2DLod(s,p,l) vec4(textureLod(s,p,l))\n#endif\n");
        if(Pattern.compile("\\bshadow2DProj\\b").matcher(source).find())d.append("#ifndef shadow2DProj\n#define shadow2DProj(s,p) vec4(textureProj(s,p))\n#endif\n");
        source=source.replaceAll("\\battribute\\b","in").replaceAll("\\bvarying\\b",vertex?"out":"in");
        if(!vertex&&Pattern.compile("\\bgl_Frag(?:Data|Color)\\b").matcher(source).find()){
            d.append("layout(location=0) out vec4 vmcompatFragData[8];\n");
            source=source.replaceAll("\\bgl_FragData\\b","vmcompatFragData").replaceAll("\\bgl_FragColor\\b","vmcompatFragData[0]");
        }
        return insertDeclarations(source,d.toString());
    }
    static String insertDeclarations(String source,String declarations){int version=source.indexOf("#version"),newline=source.indexOf('\n',version);Matcher extensions=Pattern.compile("(?m)^\\s*#extension[^\\n]*\\n").matcher(source);while(extensions.find())newline=Math.max(newline,extensions.end()-1);if(newline<0)return source+"\n"+declarations;return source.substring(0,newline+1)+declarations+source.substring(newline+1);}
    public static void glAttachShader(int program,int shader){GEOMETRY.put(program,GEOMETRY.getOrDefault(program,false)||GL20.glGetShaderi(shader,GL20.GL_SHADER_TYPE)==GL32.GL_GEOMETRY_SHADER);ATTACHED.computeIfAbsent(program,k->new ArrayList<>()).add(shader);GL20.glAttachShader(program,shader);}
    /** Diagnostic: keeps the sources a linked program was built from. */
    static void dumpProgram(int program,String step){
        Map<Integer,String> sources=new LinkedHashMap<>();for(int shader:ATTACHED.getOrDefault(program,List.of()))if(SOURCES.containsKey(shader))sources.put(shader,SOURCES.get(shader));
        try{Path dir=Log.ROOT.resolve("shader-failures");Files.createDirectories(dir);
            for(var e:sources.entrySet())Files.writeString(dir.resolve(step+"-"+program+(VERTICES.getOrDefault(e.getKey(),true)?"-vertex-":"-fragment-")+e.getKey()+".glsl"),e.getValue());
        }catch(Exception e){Log.failure("save program sources",e);}
    }
    /** With shaderErrorDumps=true, keeps the sources of a program whose link failed, one file per stage. */
    private static void dumpLink(int program,String step,Map<Integer,String> sources,String log){
        try{if(!Boolean.parseBoolean(Options.value("shaderErrorDumps","false")))return;
            Path dir=Log.ROOT.resolve("shader-failures");Files.createDirectories(dir);String base="link-"+program+"-"+step;
            Files.writeString(dir.resolve(base+".log"),log);
            for(var e:sources.entrySet())Files.writeString(dir.resolve(base+(VERTICES.getOrDefault(e.getKey(),true)?"-vertex-":"-fragment-")+e.getKey()+".glsl"),e.getValue());
        }catch(Exception e){Log.failure("save link diagnostics",e);}
    }
    public static void glCompileShader(int shader){
        GL20.glCompileShader(shader);
        if(GL20.glGetShaderi(shader,GL20.GL_COMPILE_STATUS)==0){
            String source=SOURCES.getOrDefault(shader,"source unavailable"),error=GL20.glGetShaderInfoLog(shader);
            String key=Integer.toUnsignedString(source.hashCode(),16);
            Path path=Log.ROOT.resolve("shader-failures").resolve(key+".glsl");
            try{if(Boolean.parseBoolean(Options.value("shaderErrorDumps","false"))){Files.createDirectories(path.getParent());Files.writeString(path,source);Files.writeString(path.resolveSibling(key+".log"),error);}}catch(Exception e){Log.failure("save shader diagnostics",e);}
            Log.info("Shader compilation failed ["+key+"]: "+error+"; source: "+path);
        }
    }
    public static int glCreateProgram(){int p=GL20.glCreateProgram();ContextResources.programChanged(p);return p;}
    public static void glLinkProgram(int program){
        ContextResources.programChanged(program);Draws.deletedProgram(program);Samplers.deleted(program);Packing.deleted(program);Samplers.invalidate();
        Map<Integer,String> sources=new LinkedHashMap<>();for(int shader:ATTACHED.getOrDefault(program,List.of()))if(SOURCES.containsKey(shader))sources.put(shader,SOURCES.get(shader));
        bridgeLegacyOutputs(sources);
        if(FarShaders.patch(sources,VERTICES))recompile(sources);
        boolean packed=false;
        
        GL20.glLinkProgram(program);
        if(!packed&&GL20.glGetProgrami(program,GL20.GL_LINK_STATUS)==0&&Packing.canLower(sources)){
            String error=GL20.glGetProgramInfoLog(program).toLowerCase(Locale.ROOT);
            if(error.contains("sampler")||error.contains("texture")){boolean linked=false;dumpLink(program,"first",sources,error);
                for(int recipe=0;recipe<Packing.RECIPES&&!linked;recipe++)try{Map<Integer,String> lowered=Packing.lower(program,sources,VERTICES,recipe);recompile(lowered);GL20.glLinkProgram(program);linked=GL20.glGetProgrami(program,GL20.GL_LINK_STATUS)!=0;if(!linked){String log=GL20.glGetProgramInfoLog(program);Log.info("Partial packing link retry "+recipe+": "+log);dumpLink(program,"partial"+recipe,lowered,log);}}catch(IllegalStateException partialFailure){Log.info("Partial packing compile retry "+recipe+": "+partialFailure.getMessage());}
                if(!linked){recompile(Packing.lowerAll(program,sources,VERTICES));GL20.glLinkProgram(program);}}
        }
        if(GL20.glGetProgrami(program,GL20.GL_LINK_STATUS)==0)sources=LightingSamplerFallback.retry(program,sources,VERTICES,Shaders::recompile);
        if(GL20.glGetProgrami(program,GL20.GL_LINK_STATUS)==0){Log.info("Shader link failed: "+GL20.glGetProgramInfoLog(program));dumpLink(program,"final",sources,GL20.glGetProgramInfoLog(program));return;}
        
        String fragment=sources.entrySet().stream().filter(e->!VERTICES.getOrDefault(e.getKey(),true)).map(Map.Entry::getValue).reduce("",(a,b)->a+b);
        if(!fragment.isEmpty())FRAGMENTS.put(program,fragment);
        String vertex=sources.entrySet().stream().filter(e->VERTICES.getOrDefault(e.getKey(),false)).map(Map.Entry::getValue).reduce("",(a,b)->a+b);if(!vertex.isEmpty())VERTEX_SOURCES.put(program,vertex);
        if(ATTACHED.getOrDefault(program,List.of()).stream().anyMatch(LEGACY_SHADERS::contains))LEGACY_PROGRAMS.add(program);
        int attributes=0;for(var entry:sources.entrySet())if(VERTICES.getOrDefault(entry.getKey(),false)){if(entry.getValue().contains("in vec4 vmcompatColor;"))attributes|=1;if(entry.getValue().contains("in vec2 vmcompatUV;"))attributes|=2;}LEGACY_ATTRIBUTES.put(program,attributes);
        Legacy.deletedProgram(program);Draws.deletedProgram(program);Samplers.linked(program);StorageBuffers.linked(program);Packing.linked(program);
    }
    public static void glUseProgram(int program){GL20.glUseProgram(program);}
    public static int glGetUniformLocation(int program,CharSequence name){int cell=WordStorage.location(program,name.toString());if(cell>=0)return cell;int virtual=Packing.location(program,name.toString());return virtual>=0?virtual:GL20.glGetUniformLocation(program,name);}
    public static void glDeleteProgram(int program){StorageBuffers.deleted(program);ContextResources.programChanged(program);GEOMETRY.remove(program);VERTEX_SOURCES.remove(program);FRAGMENTS.remove(program);ATTACHED.remove(program);LEGACY_PROGRAMS.remove(program);LEGACY_ATTRIBUTES.remove(program);Samplers.deleted(program);Draws.deletedProgram(program);Legacy.deletedProgram(program);Packing.deleted(program);GL20.glDeleteProgram(program);}
    private static void bridgeLegacyOutputs(Map<Integer,String> sources){
        String fragments=sources.entrySet().stream().filter(e->!VERTICES.getOrDefault(e.getKey(),false)).map(Map.Entry::getValue).reduce("",(a,b)->a+"\n"+b);
        for(var entry:sources.entrySet()){
            if(!LEGACY_SHADERS.contains(entry.getKey())||!VERTICES.getOrDefault(entry.getKey(),false))continue;
            String source=entry.getValue(),declarations="",assignments="";
            if(source.contains("out vec4 vmcompatTexCoord[")&&Pattern.compile("\\bin\\s+vec2\\s+vUV1\\s*;").matcher(fragments).find()&&!Pattern.compile("\\bout\\s+vec2\\s+vUV1\\s*;").matcher(source).find()){
                declarations+="out vec2 vUV1;\n";assignments+="vUV1=vmcompatTexCoord[0].xy;";
            }
            if(source.contains("out vec4 vmcompatFrontColor;")&&Pattern.compile("\\bin\\s+vec4\\s+vColor\\s*;").matcher(fragments).find()&&!Pattern.compile("\\bout\\s+vec4\\s+vColor\\s*;").matcher(source).find()){
                declarations+="out vec4 vColor;\n";assignments+="vColor=vmcompatFrontColor;";
            }
            if(assignments.isEmpty())continue;
            source=source.replaceFirst("void\\s+main\\s*\\(","void vmcompatVertexMain(");
            source=insertDeclarations(source,declarations)+"\nvoid main(){vmcompatVertexMain();"+assignments+"}\n";
            GL20.glShaderSource(entry.getKey(),source);glCompileShader(entry.getKey());entry.setValue(source);
        }
    }
    private static void recompile(Map<Integer,String> sources){for(var entry:sources.entrySet()){GL20.glShaderSource(entry.getKey(),entry.getValue());GL20.glCompileShader(entry.getKey());if(GL20.glGetShaderi(entry.getKey(),GL20.GL_COMPILE_STATUS)==0)throw new IllegalStateException("Packed shader compilation: "+GL20.glGetShaderInfoLog(entry.getKey()));}}
    public static int compileRaw(int kind,String source){int s=GL20.glCreateShader(kind);GL20.glShaderSource(s,source);GL20.glCompileShader(s);if(GL20.glGetShaderi(s,GL20.GL_COMPILE_STATUS)==0){String error=GL20.glGetShaderInfoLog(s);GL20.glDeleteShader(s);throw new IllegalStateException(error+"\n"+source);}return s;}
    private Shaders(){}
}

// VMCompat Metal bridge, milestone A: load inside the game and open a Metal device next to the game's OpenGL context.
// Build on macOS: clang -dynamiclib -O2 -fobjc-arc -framework Metal -framework Foundation -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/darwin" vmmetal.m -o libvmmetal.dylib
#import <Foundation/Foundation.h>
#import <Metal/Metal.h>
#include <jni.h>
static id<MTLDevice> device;static id<MTLCommandQueue> queue;
JNIEXPORT jstring JNICALL Java_vmcompat_MetalBridge_open(JNIEnv*env,jclass c){@autoreleasepool{
 if(!device){device=MTLCreateSystemDefaultDevice();if(!device)return (*env)->NewStringUTF(env,"no Metal device");queue=[device newCommandQueue];}
 NSString*s=[NSString stringWithFormat:@"%@, unified memory=%d, max threadgroup memory=%lu",device.name,device.hasUnifiedMemory,(unsigned long)device.maxThreadgroupMemoryLength];
 return (*env)->NewStringUTF(env,s.UTF8String);}}
JNIEXPORT jdouble JNICALL Java_vmcompat_MetalBridge_probe(JNIEnv*env,jclass c,jint draws){@autoreleasepool{
 // Encodes an empty render pass with the given number of no-op state changes, to time encoding from the game's render thread.
 if(!queue)return -1;MTLTextureDescriptor*d=[MTLTextureDescriptor texture2DDescriptorWithPixelFormat:MTLPixelFormatRGBA8Unorm width:64 height:64 mipmapped:NO];d.usage=MTLTextureUsageRenderTarget;d.storageMode=MTLStorageModePrivate;
 id<MTLTexture> t=[device newTextureWithDescriptor:d];MTLRenderPassDescriptor*rp=[MTLRenderPassDescriptor renderPassDescriptor];rp.colorAttachments[0].texture=t;rp.colorAttachments[0].loadAction=MTLLoadActionClear;
 NSDate*t0=[NSDate date];id<MTLCommandBuffer> cb=[queue commandBuffer];id<MTLRenderCommandEncoder> e=[cb renderCommandEncoderWithDescriptor:rp];
 float v[4]={0};for(int i=0;i<draws;i++){v[0]=i;[e setVertexBytes:v length:16 atIndex:1];}
 [e endEncoding];[cb commit];double ms=-[t0 timeIntervalSinceNow]*1000;[cb waitUntilCompleted];return ms;}}

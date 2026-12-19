"""Run the backports' paged upload code against recording OpenGL stubs.

The test uses the real GPU owner, page plan, byte digest and staged close
method. Actual GL drivers and performance require a separate native check.
"""
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
RENDER = ROOT/'src/client/java/dev/ringworld/client/render'
STUBS = {
    'org.joml.Matrix4f': 'public class Matrix4f {}',
    'com.mojang.blaze3d.vertex.BufferUploader':
        'public class BufferUploader {public static void invalidate(){}}',
    'com.mojang.blaze3d.vertex.DefaultVertexFormat': '''
public class DefaultVertexFormat {
    public static final DefaultVertexFormat POSITION_TEX_COLOR = new DefaultVertexFormat();
    public int getVertexSize(){return 24;}
    public void setupBufferState(){}
}''',
    'com.mojang.blaze3d.systems.RenderSystem': '''
public class RenderSystem {
    public static void assertOnRenderThread(){}
    public static int getShaderTexture(int n){return n;}
    public static float[] getShaderColor(){return null;}
    public static float[] getShaderFogColor(){return null;}
}''',
    'com.mojang.blaze3d.platform.GlStateManager': '''
public class GlStateManager {
    public static int next, bound, vao, deletedBuffers, deletedArrays;
    public static boolean failClose;
    public static int _glGenBuffers(){return ++next;}
    public static int _glGenVertexArrays(){return ++next;}
    public static void _glBindBuffer(int target,int id){bound=id;}
    public static void _glBindVertexArray(int id){vao=id;}
    public static void _glDeleteBuffers(int id){deletedBuffers++;}
    public static void _glDeleteVertexArrays(int id){
        deletedArrays++;
        if(failClose)throw new IllegalStateException("gpu");
    }
}''',
    'net.minecraft.client.renderer.ShaderInstance': '''
public class ShaderInstance {
    public void clear(){} public void apply(){} public void setSampler(String s,Object v){}
    public ShaderInstance safeGetUniform(String s){return this;}
    public void set(Object value){}
}''',
    'org.lwjgl.system.MemoryStack': '''
public class MemoryStack implements AutoCloseable {
    public static MemoryStack stackPush(){return new MemoryStack();}
    public java.nio.IntBuffer mallocInt(int count){return java.nio.IntBuffer.allocate(count);}
    public void close(){}
}''',
    'org.lwjgl.system.MemoryUtil': '''
public class MemoryUtil {
    public static int frees;
    public static java.nio.ByteBuffer memAlloc(int n){return java.nio.ByteBuffer.allocate(n);}
    public static void memFree(java.nio.ByteBuffer b){frees++;}
}''',
    'org.lwjgl.opengl.GL11': '''
public class GL11 {public static final int GL_TRIANGLES=4;
    public static void glDrawArrays(int mode,int start,int length){}
}''',
    'org.lwjgl.opengl.GL14': '''
public class GL14 {
    public static void glMultiDrawArrays(int mode,java.nio.IntBuffer starts,java.nio.IntBuffer sizes){}
}''',
    'org.lwjgl.opengl.GL15': '''
import com.mojang.blaze3d.platform.GlStateManager;
public class GL15 {
    public static final int GL_ARRAY_BUFFER=1, GL_STATIC_DRAW=2;
    public static boolean fail;
    public static int bytes;
    public static final java.io.ByteArrayOutputStream data = new java.io.ByteArrayOutputStream();
    public static void glBufferData(int target,java.nio.ByteBuffer buffer,int usage){
        if(GlStateManager.bound==0 || GlStateManager.vao==0)throw new AssertionError("no target");
        if(fail)throw new IllegalStateException("transfer");
        byte[] chunk=new byte[buffer.remaining()];
        buffer.get(chunk);
        bytes+=chunk.length;
        data.writeBytes(chunk);
    }
}''',
    'dev.ringworld.world.RingSurfacePatch': '''
public record RingSurfacePatch(boolean retain) {public boolean skipsPage(int i){return retain;}}''',
    'dev.ringworld.world.RingLayerBand': '''
public class RingLayerBand {
    public static int bandWidth(){return 1;}
    public static double drawRangeBlocks(int chunks,int width){return 1;}
}''',
    'dev.ringworld.world.RingSurfaceMesh': '''
public class RingSurfaceMesh {
    public interface VertexConsumer {
        void underlayDrop(int n); void structure(boolean b); void sideColor(int rgb);
        void intrinsic(float x,float y,float z); void vertex(float x,float y,float z,float u,float v);
    }
    public record Mesh(int vertexCount, RingSurfacePatch patch) {
        public int packedVertexCount(){return patch.retain()?0:vertexCount;}
        public int[] layerOffsets(){return null;}
        public void emitTriangles(VertexConsumer c){throw new AssertionError("unexpected packing");}
    }
}''',
    'dev.ringworld.client.render.RingSurfaceStructures': '''
class RingSurfaceStructures {
    static java.util.BitSet scan(java.nio.ByteBuffer bytes,int first,int count){
        throw new AssertionError("unexpected structure layers");
    }
}''',
}

HARNESS = r'''
import java.nio.ByteBuffer;
import java.util.Arrays;
import com.mojang.blaze3d.platform.GlStateManager;
import org.lwjgl.opengl.GL15;
import org.lwjgl.system.MemoryUtil;
import dev.ringworld.world.*;

public class UploadRegression {
    static void require(boolean ok){if(!ok)throw new AssertionError();}
    static void rejects(Runnable action){
        try{action.run();throw new AssertionError("accepted invalid operation");}
        catch(IllegalStateException expected){}
    }
    static void checkUnbound(){
        require(GlStateManager.bound==0 && GlStateManager.vao==0);
    }
    static class Owner {
        int closes;
        boolean fail;
        void close(){closes++; if(fail)throw new IllegalStateException("build");}
    }
    static class Stage {
        final Owner surface=new Owner(), wall=new Owner(), build=new Owner();
        RingSurfaceGpu.Upload upload;
        STAGED_CLOSE
    }
    public static void main(String[] args) {
        String mode=args[0];
        int size=mode.equals("oversize")?360000:200001;
        int count=mode.equals("oversize")?size:size*2+3;
        ByteBuffer bytes=ByteBuffer.allocate(count*24+16);
        bytes.position(8);
        for(int i=0;i<count*24;i++)bytes.put((byte)(i*23));
        bytes.limit(bytes.position()).position(8);
        var mesh=new RingSurfaceMesh.Mesh(count,new RingSurfacePatch(false));
        var plan=new RingSurfaceGpu.Plan(mesh,size,bytes,null);
        var packed=new RingSurfaceGpu.PackedMesh(bytes,plan);
        var upload=RingSurfaceGpu.beginUpload(packed,null);
        rejects(upload::take);
        if(mode.equals("oversize")){
            rejects(upload::advance);
            require(GlStateManager.next==0 && GL15.bytes==0);
        } else {
            if(mode.equals("transfer") || mode.equals("allocation")){
                GL15.fail=true;
                rejects(upload::advance);
                checkUnbound();
                require(GlStateManager.deletedBuffers==1 && GlStateManager.deletedArrays==1);
                require(GL15.bytes==0 && MemoryUtil.frees==0 && !upload.complete());
                GL15.fail=false;
            }
            if(!mode.equals("allocation")){
                upload.advance();
                checkUnbound();
                require(!upload.complete() && GL15.bytes==size*24);
                if(mode.startsWith("stage")){
                    var stage=new Stage();
                    stage.upload=upload;
                    stage.build.fail=mode.equals("stage-build");
                    GlStateManager.failClose=mode.equals("stage-gpu");
                    if(mode.equals("stage"))stage.close(); else rejects(stage::close);
                    require(stage.build.closes==1 && stage.wall.closes==1 && stage.surface.closes==1);
                    require(GlStateManager.deletedBuffers==1 && GlStateManager.deletedArrays==1);
                } else if(!mode.equals("abort")){
                    int prior=GL15.bytes;
                    upload.advance();
                    checkUnbound();
                    require(upload.complete() && GL15.bytes-prior<=RingSurfaceGpu.Upload.BYTES_PER_RENDER_CALL);
                    require(Arrays.equals(GL15.data.toByteArray(),Arrays.copyOfRange(bytes.array(),8,8+count*24)));
                    require(bytes.position()==8 && bytes.limit()==count*24+8);
                    var gpu=upload.take();
                    rejects(upload::take);
                    upload.close();
                    int deleted=GlStateManager.deletedBuffers;
                    require(deleted==(mode.equals("transfer")?1:0));
                    if(mode.equals("reuse")){
                        var empty=ByteBuffer.allocate(0);
                        var reuse=new RingSurfaceMesh.Mesh(count,new RingSurfacePatch(true));
                        var next=new RingSurfaceGpu.Plan(reuse,size,empty,plan);
                        var shared=new RingSurfaceGpu.PackedMesh(empty,next);
                        rejects(()->RingSurfaceGpu.beginUpload(shared,null));
                        var second=RingSurfaceGpu.beginUpload(shared,gpu);
                        second.advance();
                        require(second.complete() && GL15.bytes==count*24);
                        gpu.close();
                        require(GlStateManager.deletedBuffers==0);
                        second.close();
                        shared.close();
                    } else gpu.close();
                    require(GlStateManager.deletedBuffers==deleted+3);
                }
            }
        }
        upload.close();
        upload.close();
        rejects(upload::take);
        checkUnbound();
        require(GlStateManager.deletedArrays==GlStateManager.deletedBuffers);
        require(GlStateManager.next==2*GlStateManager.deletedBuffers);
        packed.close();
        packed.close();
        require(MemoryUtil.frees==(mode.equals("reuse")?2:1));
    }
}
'''

class SurfaceGpuUploadLifecycleTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        temp = tempfile.TemporaryDirectory()
        cls.addClassCleanup(temp.cleanup)
        cls.build = Path(temp.name)
        home = os.environ.get('JAVA_HOME')
        javac, cls.java = [str(Path(home)/'bin'/(tool+'.exe')) if home and os.name=='nt'
                           else shutil.which(tool) for tool in ('javac','java')]
        if not javac or not cls.java:
            raise RuntimeError('JDK required for the upload ownership regression')
        renderer = (RENDER/'RingSurfaceTextureRenderer.java').read_text(encoding='utf-8')
        stage = renderer.index('private static final class StagedTextureBuild ')
        stop = renderer.index('\n    }', stage)
        start = renderer.index('@Override public void close()', stage, stop)
        close = renderer[start:stop].removeprefix('@Override ')
        files = dict(STUBS)
        files['dev.ringworld.client.render.UploadRegression'] = HARNESS.replace('STAGED_CLOSE', close)
        sources = []
        for name, body in files.items():
            package, _, title = name.rpartition('.')
            path = cls.build/(title+'.java')
            path.write_text('package '+package+';\n'+body, encoding='utf-8')
            sources.append(str(path))
        sources += [str(RENDER/'RingSurfaceGpu.java'),
                    str(ROOT/'src/main/java/dev/ringworld/world/RingSurfaceMeshBytes.java')]
        subprocess.run([javac,'-encoding','UTF-8','-d',str(cls.build),*sources],check=True,timeout=60)

    def run_case(self, mode):
        subprocess.run([self.java,'-cp',str(self.build),'dev.ringworld.client.render.UploadRegression',mode],
                       check=True,timeout=30)

    def test_exact_bounded_bytes_and_single_publication(self): self.run_case('complete')
    def test_abandonment_retires_both_owners_once(self): self.run_case('abort')
    def test_failed_transfer_does_not_skip_bytes(self): self.run_case('transfer')
    def test_allocation_failure_retires_gpu_without_consuming_cpu_owner(self): self.run_case('allocation')
    def test_oversized_page_rejected_before_gl_allocation(self): self.run_case('oversize')
    def test_shared_pages_live_until_last_retirement(self): self.run_case('reuse')
    def test_actual_staged_owner_normal_close(self): self.run_case('stage')
    def test_actual_staged_owner_gpu_failure_closes_build(self): self.run_case('stage-gpu')
    def test_actual_staged_owner_build_failure_closes_gpu(self): self.run_case('stage-build')


if __name__ == '__main__':
    unittest.main()

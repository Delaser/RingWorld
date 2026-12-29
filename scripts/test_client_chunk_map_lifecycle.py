"""Compile the real storage lookup and exercise client chunk ownership.

Minecraft types are minimal compile stubs; the implementation under test is the
unchanged repository source. Storage intentionally points back to its owner,
matching vanilla's private chunk storage and its loaded chunk/level graph.
"""
import os,shutil,subprocess,tempfile,unittest
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
STUBS={
 'org/jetbrains/annotations/Nullable.java':'package org.jetbrains.annotations; public @interface Nullable {}',
 'dev/ringworld/RingWorldMod.java':r'''
package dev.ringworld;
public final class RingWorldMod {
    public static final Logger LOGGER=new Logger();
    public static final class Logger {
        public void warn(String message,Throwable cause){throw new AssertionError(message,cause);}
    }
}
''',
 'net/minecraft/client/multiplayer/ClientChunkCache.java':r'''
package net.minecraft.client.multiplayer;
import dev.ringworld.client.chunk.RingClientChunkMapAccess;
import dev.ringworld.client.chunk.RingClientChunkMaps;
import java.lang.invoke.MethodHandles;
public final class ClientChunkCache {
    private volatile Storage storage;
    private static final class Storage implements RingClientChunkMapAccess {
        final ClientChunkCache owner;
        Storage(ClientChunkCache owner) {
            this.owner=owner;
            // Bind from the merged class, before the owner installs this storage.
            RingClientChunkMaps.bind(MethodHandles.lookup());
        }
        public int ringworld$centerChunkX(){return 7;}
        public int ringworld$centerChunkZ(){return -9;}
        // Model a one-chunk radius around the test view centre.
        @Override public boolean ringworld$accepts(int x,int z){
            return Math.abs((long)x-ringworld$centerChunkX())<=1
                    && Math.abs((long)z-ringworld$centerChunkZ())<=1;
        }
        public void ringworld$clearAllChunks(){}
    }
    public RingClientChunkMapAccess install(){return storage=new Storage(this);}
    public RingClientChunkMapAccess auxiliary(){return new Storage(this);}
}
''',
 'dev/ringworld/client/chunk/ChunkMapOwnershipRegression.java':r'''
package dev.ringworld.client.chunk;
import java.lang.ref.Reference;
import java.lang.ref.WeakReference;
import net.minecraft.client.multiplayer.ClientChunkCache;
public final class ChunkMapOwnershipRegression {
    private static WeakReference<?>[] abandonedCycle() {
        ClientChunkCache owner=new ClientChunkCache();
        var map=owner.install();
        if(RingClientChunkMaps.get(owner)!=map)throw new AssertionError("Owner lookup failed");
        return new WeakReference<?>[]{new WeakReference<>(owner),new WeakReference<>(map)};
    }
    private static void awaitCollected(WeakReference<?>... references)throws Exception {
        long deadline=System.nanoTime()+3_000_000_000L;
        while(System.nanoTime()<deadline) {
            System.gc();boolean cleared=true;
            for(var reference:references)cleared &= reference.get()==null;
            if(cleared)return;
            Thread.sleep(20);
        }
        throw new AssertionError("Storage lookup retained an abandoned owner/storage cycle after bounded full GC");
    }
    private static void liveOwner() throws Exception {
        ClientChunkCache owner=new ClientChunkCache();
        var expected=new WeakReference<>(owner.install());
        for(int i=0;i<5;i++) {
            System.gc();
            if(expected.get()==null||RingClientChunkMaps.get(owner)!=expected.get())
                throw new AssertionError("Live native storage association vanished");
        }
        Reference.reachabilityFence(owner);
    }
    private static WeakReference<RingClientChunkMapAccess> replace(ClientChunkCache owner) {
        var previous=new WeakReference<>(owner.install());
        if(RingClientChunkMaps.get(owner)!=previous.get())throw new AssertionError("Wrong initial storage");
        var current=owner.install();
        if(RingClientChunkMaps.get(owner)!=current)throw new AssertionError("Storage replacement missed");
        return previous;
    }
    public static void main(String[] arguments)throws Exception {
        switch(arguments[0]) {
            case "abandoned" -> awaitCollected(abandonedCycle());
            case "live" -> liveOwner();
            case "replacement" -> {
                ClientChunkCache owner=new ClientChunkCache();
                var previous=replace(owner);
                var current=RingClientChunkMaps.get(owner);
                awaitCollected(previous);
                if(RingClientChunkMaps.get(owner)!=current)throw new AssertionError("Replacement lost current map");
                Reference.reachabilityFence(owner);
            }
            case "auxiliary" -> {
                ClientChunkCache owner=new ClientChunkCache();
                var current=owner.install();
                var detached=owner.auxiliary();
                var other=new ClientChunkCache();
                var second=other.install();
                if(RingClientChunkMaps.get(owner)!=current||RingClientChunkMaps.get(other)!=second)
                    throw new AssertionError("An auxiliary view or second owner replaced the active storage");
                Reference.reachabilityFence(detached);
            }
            default -> throw new AssertionError("Unknown ownership scenario");
        }
    }
}
'''}
class ClientChunkMapLifecycleTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.temp=tempfile.TemporaryDirectory();cls.addClassCleanup(cls.temp.cleanup);cls.build=Path(cls.temp.name)
        suffix='.exe' if os.name=='nt' else ''
        java_home=Path(os.environ.get('JAVA_HOME',''))
        cls.java=str(java_home/'bin'/('java'+suffix));javac=str(java_home/'bin'/('javac'+suffix))
        if not Path(javac).is_file():javac,cls.java=shutil.which('javac'),shutil.which('java')
        if not javac or not cls.java:raise AssertionError('JDK17 or newer required for client ownership regression')
        for name,source in STUBS.items():
            path=cls.build/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(source,encoding='utf-8')
        source=ROOT/'src/client/java/dev/ringworld/client/chunk/RingClientChunkMaps.java'
        interface=ROOT/'src/client/java/dev/ringworld/client/chunk/RingClientChunkMapAccess.java'
        result=subprocess.run([javac,'--release','17','-d',str(cls.build),*map(str,cls.build.rglob('*.java')),str(source),str(interface)],capture_output=True,text=True,timeout=60)
        if result.returncode:raise AssertionError(result.stdout+result.stderr)
    def run_scenario(self,name):
        result=subprocess.run([self.java,'-Xmx64M','-cp',str(self.build),'dev.ringworld.client.chunk.ChunkMapOwnershipRegression',name],capture_output=True,text=True,timeout=15)
        self.assertEqual(result.returncode,0,result.stdout+result.stderr)
    def test_abandoned_owner_and_storage_are_collectible(self):self.run_scenario('abandoned')
    def test_live_owner_keeps_current_storage(self):self.run_scenario('live')
    def test_replaced_storage_can_collect(self):self.run_scenario('replacement')
    def test_auxiliary_storage_does_not_replace_active_map(self):self.run_scenario('auxiliary')
if __name__=='__main__':unittest.main()

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import net.minecraftforge.srgutils.IMappingFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;

/** Emit declaration-only named classes for javac. Never put this output on a runtime classpath. */
class TargetSignatures {
    public static void main(String[] args) throws Exception {
        var mapping = IMappingFile.load(new File(args[0])).reverse();
        var remapper = new Remapper() {
            @Override
            public String map(String name) {
                return mapping.remapClass(name);
            }

            @Override
            public String mapFieldName(String owner, String name, String descriptor) {
                var entry = mapping.getClass(owner);
                return entry == null ? name : entry.remapField(name);
            }

            @Override
            public String mapMethodName(String owner, String name, String descriptor) {
                var entry = mapping.getClass(owner);
                return entry == null ? name : entry.remapMethod(name, descriptor);
            }
        };
        try (var input = new ZipFile(args[1]);
             var output = new ZipOutputStream(new FileOutputStream(args[2]))) {
            output.setLevel(1);
            var files = input.entries();
            while (files.hasMoreElements()) {
                var file = files.nextElement();
                if (!file.getName().endsWith(".class")) continue;
                try (InputStream stream = input.getInputStream(file)) {
                    var reader = new ClassReader(stream);
                    var writer = new ClassWriter(0);
                    reader.accept(new ClassRemapper(writer, remapper),
                            ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                    output.putNextEntry(new ZipEntry(remapper.map(reader.getClassName()) + ".class"));
                    output.write(writer.toByteArray());
                    output.closeEntry();
                }
            }
        }
    }
}

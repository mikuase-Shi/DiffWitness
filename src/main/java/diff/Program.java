package diff;

import pascal.taie.World;
import pascal.taie.ir.IR;
import pascal.taie.language.classes.JMethod;

import javax.tools.ToolProvider;
import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Compile each revision in isolation. Freeze its IR before Tai-e changes worlds. */
record Program(String name, String source, Method method, IR entry, Map<String, IR> bodies) {
    static Map<Path, Program> load(List<Path> files, String methodName, Path root) throws Exception {
        Path bin = Files.createDirectories(root.resolve("classes"));
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("A JDK is required");
        var args = new ArrayList<>(List.of("-g", "-parameters", "-proc:none", "-encoding", "UTF-8",
                "--release", "17", "-classpath", bin.toString(), "-d", bin.toString()));
        files.forEach(f -> args.add(f.toString()));
        if (compiler.run(null, null, null, args.toArray(String[]::new)) != 0)
            throw new IllegalArgumentException("Compilation failed");
        List<String> names;
        try (var paths = Files.walk(bin)) {
            names = paths.filter(p -> p.toString().endsWith(".class"))
                    .map(p -> bin.relativize(p).toString().replace('/', '.').replaceFirst("[.]class$", ""))
                    .sorted().toList();
        }
        if (names.size() != files.size()) throw new IllegalArgumentException("Use one class per file");
        World.reset();
        pascal.taie.Main.buildWorld("-cp", bin.toString(), "--input-classes", String.join(",", names),
                "--output-dir", root.resolve("ir").toString());
        Map<Path, Program> programs = new HashMap<>();
        try (var loader = new URLClassLoader(new URL[]{bin.toUri().toURL()}, ClassLoader.getPlatformClassLoader())) {
            for (Path file : files) {
                String simple = file.getFileName().toString().replaceFirst("[.]java$", "");
                String name = names.stream().filter(n -> n.equals(simple) || n.endsWith("." + simple))
                        .findFirst().orElseThrow();
                Class<?> cls = Class.forName(name, false, loader);
                var methods = Arrays.stream(cls.getDeclaredMethods())
                        .filter(m -> Modifier.isPublic(m.getModifiers()) && Modifier.isStatic(m.getModifiers())
                                && m.getName().equals(methodName)).toList();
                if (methods.size() != 1 || !Modifier.isPublic(cls.getModifiers()) || cls.getSuperclass()!=Object.class)
                    throw new IllegalArgumentException("Need a public class with one public static " + methodName);
                Method target = methods.get(0);
                if (target.getReturnType()!=int.class && target.getReturnType()!=void.class)
                    throw new IllegalArgumentException("Entry must return int or void");
                var bodies = new HashMap<String, IR>();
                IR entry = null;
                for (JMethod m : World.get().getClassHierarchy().getClass(name).getDeclaredMethods()) {
                    if (!m.isStatic()) continue;
                    if (m.isStaticInitializer() || m.isNative() || !m.getIR().getExceptionEntries().isEmpty())
                        throw new IllegalArgumentException("Static initializers, native code and handlers unsupported");
                    if (m.isPublic() && m.getName().equals(methodName)) entry = m.getIR();
                    bodies.put(m.getSignature(), m.getIR());
                }
                programs.put(file, new Program(name, Files.readString(file), target,
                        Objects.requireNonNull(entry), bodies));
            }
        }
        return programs;
    }

    static void clean(Path root) throws IOException {
        try (var files = Files.walk(root)) {
            for (var path : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
        }
    }
}

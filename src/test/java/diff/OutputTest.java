package diff;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.ToolProvider;
import java.io.IOException;
import java.nio.file.*;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class OutputTest {
    @TempDir Path root;

    @Test void refuseCollisionsEvenWithForce() throws Exception {
        var input = Files.writeString(root.resolve("input"), "unchanged");
        var link = Files.createLink(root.resolve("hardlink"), input);
        var alias = Files.createSymbolicLink(root.resolve("symbolic"), input);
        for (Path target : List.of(input, link, alias))
            assertThrows(IOException.class, () -> Outputs.check(List.of(input), List.of(target), true));
        var fresh = root.resolve("fresh");
        assertThrows(IOException.class, () -> Outputs.check(List.of(input), List.of(fresh, fresh), true));
        assertEquals("unchanged", Files.readString(input));
    }

    @Test void benchProtectsBothManifestAndSources() throws Exception {
        var manifest = Files.writeString(root.resolve("cases.tsv"), "Tiny\tmath\tRETURN\n");
        var source = Files.writeString(Files.createDirectory(root.resolve("before")).resolve("Tiny.java"), "marker");
        for (var output : List.of(manifest, source))
            assertThrows(IOException.class, () -> Benchmark.run(manifest, output, 5, 42, true));
        assertEquals("marker", Files.readString(source));
    }

    @Test void protectHandwrittenTestBeforeWritingHtml() throws Exception {
        var test = Files.writeString(root.resolve("RegressionTest.java"), "// mine");
        var html = root.resolve("index.html");
        String[] args = {"compare","examples/discount/before/Original.java","examples/discount/after/Modified.java",
                "--method","discount","--report",html.toString()};
        assertThrows(FileAlreadyExistsException.class, () -> Main.run(args));
        assertEquals("// mine", Files.readString(test));
        assertFalse(Files.exists(html));
        assertEquals(0, Main.run(java.util.stream.Stream.concat(java.util.Arrays.stream(args),
                java.util.stream.Stream.of("--force")).toArray(String[]::new)));
        assertTrue(Files.readString(test).contains("Modified.discount"));
    }

    @Test void compileDespiteTestClassNameCollisions() throws Exception {
        for (String name : List.of("Test", "RegressionTest")) {
            Path dir = Files.createDirectory(root.resolve(name));
            String src = "public class " + name + " { public static int run(int x) { return x";
            var a = Files.writeString(Files.createDirectory(dir.resolve("a")).resolve(name+".java"), src+"; } }");
            var b = Files.writeString(Files.createDirectory(dir.resolve("b")).resolve(name+".java"), src+"+1; } }");
            assertEquals(0, Main.run(new String[]{"compare",a.toString(),b.toString(),"--method","run",
                    "--report",dir.resolve("r.html").toString()}));
            String file = name.equals("Test") ? "RegressionTest.java" : "DiffWitnessRegressionTest.java";
            assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, "-proc:none",
                    "-classpath", System.getProperty("test.compile.path"), "-d", dir.toString(),
                    b.toString(), dir.resolve(file).toString()));
        }
    }
}

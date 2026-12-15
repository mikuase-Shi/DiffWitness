package diff;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;
import org.opentest4j.AssertionFailedError;

import javax.tools.ToolProvider;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;

class ComparisonTest {
    private static final Path CASES = Path.of("benchmarks");
    @TempDir static Path root;
    static Map<Path, Program> old, next;
    static List<String[]> data;
    static final Map<String, Path> directories = new HashMap<>();

    @BeforeAll static void compile() throws Exception {
        data = new ArrayList<>();
        for (Path dir : List.of(CASES, CASES.resolve("history"))) {
            for (String line : Files.readAllLines(dir.resolve("cases.tsv"))) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] row = line.split("\t");
                assertNull(directories.put(row[0], dir));
                data.add(row);
            }
        }
        old = programs("before");
        next = programs("after");
    }

    private static Map<Path, Program> programs(String version) throws Exception {
        List<Path> paths = data.stream().map(row -> path(version, row[0])).toList();
        return Program.load(paths, "run", root.resolve(version));
    }

    private static Path path(String version, String id) {
        return directories.get(id).resolve(version).resolve(id + ".java");
    }

    static Comparison.Result run(String id, Limits limits) {
        return Comparison.compare(old.get(path("before", id)), next.get(path("after", id)), limits);
    }

    @TestFactory List<DynamicTest> labeledPairs() {
        return data.stream().map(row -> DynamicTest.dynamicTest(row[0], () -> {
            var result = run(row[0], Limits.defaults());
            assertTrue(result.warnings().isEmpty(), result.warnings().toString());
            var w = result.witness();
            assertEquals(row[2], w == null ? result.status() : w.kind());
            if (w != null) {
                String test = Regression.junit(next.get(path("after",row[0])), result);
                executeGeneratedTest(test, "before", row[0], false);
                executeGeneratedTest(test, "after", row[0], true);
            }
        })).toList();
    }

    // Compile the same source twice with independent classloaders. A setup failure
    // cannot count as detecting a change: require a Jupiter assertion failure.
    private void executeGeneratedTest(String source, String version, String id, boolean failure) throws Exception {
        Path dir = Files.createDirectories(root.resolve("tests").resolve(id).resolve(version));
        Path file = Files.writeString(dir.resolve("RegressionTest.java"), source);
        int status = ToolProvider.getSystemJavaCompiler().run(null, null, null, "-proc:none",
                "-classpath", System.getProperty("test.compile.path"), "-d", dir.toString(),
                file.toString(), path(version, id).toString());
        assertEquals(0, status);
        try (var loader = new URLClassLoader(new URL[]{dir.toUri().toURL()}, getClass().getClassLoader())) {
            var request = LauncherDiscoveryRequestBuilder.request()
                    .selectors(selectClass(loader.loadClass("RegressionTest"))).build();
            var listener = new SummaryGeneratingListener();
            LauncherFactory.create().execute(request, listener);
            var summary = listener.getSummary();
            assertEquals(1, summary.getTestsStartedCount());
            if (failure) {
                assertEquals(1, summary.getTestsFailedCount());
                assertInstanceOf(AssertionFailedError.class, summary.getFailures().get(0).getException());
            } else assertEquals(1, summary.getTestsSucceededCount());
        }
    }

    @Test void aliasPartitions() {
        Class<?>[] types = {int[].class, int.class, int[].class, int[].class};
        assertEquals(5, Inputs.shapes(types, true).size());
        assertEquals(1, Inputs.shapes(types, false).size());
    }

    @Test void sharingAndWritesAreBothRequired() {
        var single = new Limits(10000, 4, 8, 4, 128, 5000, false, true);
        var pure = new Limits(10000, 4, 8, 4, 128, 5000, true, false);
        assertEquals("NO_DIFF_WITHIN_BOUNDS", run("Snapshot", single).status());
        assertEquals("NO_DIFF_WITHIN_BOUNDS", run("Snapshot", pure).status());
        var full = run("Snapshot", Limits.defaults());
        assertTrue(full.sharingRequired());
        assertFalse(run("AliasedRead", single).sharingRequired());
        assertEquals(2, full.partitions().size());
        var w = full.witness();
        assertSame(w.arguments()[0], w.arguments()[1]);
        assertEquals(1, w.cells());
        assertEquals(1, w.magnitude());
        assertEquals(w.before().output().returned(), w.after().output().returned());
    }

    @Test void cutoffCannotProveAbsence() {
        var limit = new Limits(10, 4, 0, 0, 128, 1000, true, true);
        assertEquals("UNKNOWN", run("OrderSum", limit).status());
        assertEquals("UNKNOWN", run("RecursiveLimit", limit).status());
    }

    @Test void boundsAreEnforced() {
        var limited = new Limits(99, 0, 8, 4, 128, 1000, true, true);
        assertEquals("NO_DIFF_WITHIN_BOUNDS", run("FreeDelivery", limited).status());
        assertEquals(100, run("FreeDelivery", Limits.defaults()).witness().arguments()[0]);
        assertEquals(2148, run("ScaleOverflow", Limits.defaults()).witness().magnitude());
    }

    @Test void unsupportedLibraryCallIsInconclusive() throws Exception {
        var path = Files.writeString(root.resolve("Abs.java"),
                "public class Abs { public static int run(int x) { return Math.abs(x); } }");
        var p = Program.load(List.of(path), "run", root.resolve("unsupported")).get(path);
        assertEquals("UNKNOWN", Comparison.compare(p,p,Limits.defaults()).status());
    }

    @Test void incompatibleSignaturesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> Comparison.compare(
                old.get(path("before","ExamPass")), next.get(path("after","EmptyHead")), Limits.defaults()));
    }
}

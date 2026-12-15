package diff;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class DiagnosticsTest {
    @TempDir Path root;

    Comparison.Result compare(Path left, Path right, Limits limits) throws Exception {
        var old = Program.load(List.of(left), "run", root.resolve("a")).get(left);
        var next = Program.load(List.of(right), "run", root.resolve("b")).get(right);
        return Comparison.compare(old, next, limits);
    }

    @Test void separateReturnAndWriteRules() throws Exception {
        var r = compare(Path.of("examples/trio/before/Trio.java"), Path.of("examples/trio/after/Trio.java"),
                Limits.defaults());
        assertEquals("PROVEN_WITHIN_BOUNDS", r.minimality());
        assertEquals(5, r.partitions().size());
        assertTrue(r.sharingRequired());
        for (var p : r.partitions()) {
            var s = p.owners();
            assertEquals(s[0] == s[1] || s[0] == s[2], p.evidence().containsKey("RETURN"));
            assertEquals(p.shared(), p.evidence().containsKey("MUTATION"));
            p.evidence().values().forEach(w -> assertArrayEquals(s, w.owners()));
        }
        var rules = new HashMap<String, Set<String>>();
        for (var rule : r.aliasRules()) {
            assertTrue(rule.complete());
            rules.put(rule.kind(), Set.of(rule.condition().split(" [|][|] ")));
        }
        assertEquals(Set.of("arg0 == arg1", "arg0 == arg2"), rules.get("RETURN"));
        assertEquals(Set.of("arg0 == arg1", "arg0 == arg2", "arg1 == arg2"), rules.get("MUTATION"));
    }

    @Test void partialSearchCanVerifyAChangeWithoutProvingMinimality() throws Exception {
        Path a = root.resolve("A.java"), b = root.resolve("B.java");
        Files.writeString(a, "public class A { public static int run(int x){ return 0; } }");
        Files.writeString(b, "public class B { public static int run(int x){ if(x==2)return 1; return Math.abs(x); } }");
        var result = compare(a, b, Limits.defaults());
        assertEquals("DIFFERENT", result.status());
        assertEquals("UNCONFIRMED", result.minimality());
        assertEquals("SUFFICIENT", result.partitions().get(0).triggers().get("RETURN").coverage());
        assertFalse(result.partitions().get(0).warnings().isEmpty());
    }

    @Test void proveRangeAndEqualityTogether() throws Exception {
        var result = compare(Path.of("examples/eligibility/before/Eligibility.java"),
                Path.of("examples/eligibility/after/Eligibility.java"), Limits.defaults());
        var trigger = result.partitions().get(0).triggers().get("RETURN");
        assertEquals("arg0 == 18 && arg1 >= 100", trigger.condition());
        assertEquals("EXACT_WITHIN_BOUNDS", trigger.coverage());
    }

    @Test void disconnectedSetIsNotOneInterval() throws Exception {
        Path a = root.resolve("A.java"), b = root.resolve("B.java");
        Files.writeString(a, "public class A { public static int run(int x){ return 0; } }");
        Files.writeString(b, "public class B { public static int run(int x){ return x < -1 || x > 1 ? 1 : 0; } }");
        var result = compare(a, b, Limits.defaults());
        var trigger = result.partitions().get(0).triggers().get("RETURN");
        assertEquals("SUFFICIENT", trigger.coverage());
        assertTrue(Set.of("arg0 <= -2", "arg0 >= 2").contains(trigger.condition()));
    }
}

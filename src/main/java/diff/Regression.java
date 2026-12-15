package diff;

import java.util.*;
import static diff.Comparison.*;

/** Encode the baseline observation as an oracle for the candidate implementation. */
final class Regression {
    static String className(Program candidate) {
        return candidate.method().getDeclaringClass().getSimpleName().equals("RegressionTest")
                ? "DiffWitnessRegressionTest" : "RegressionTest";
    }

    static String junit(Program candidate, Result result) {
        Witness w = result.witness();
        Replay.Output expected = w.before().output();
        var src = new StringBuilder();
        String pkg = candidate.method().getDeclaringClass().getPackageName();
        if (!pkg.isEmpty()) src.append("package ").append(pkg).append(";\n\n");
        src.append("""
                import static org.junit.jupiter.api.Assertions.*;

                public class %s {
                    @org.junit.jupiter.api.Test
                    void preservesBaselineBehavior() {
                """.formatted(className(candidate)));
        var names = new StringJoiner(", ");
        for (int i = 0; i < w.arguments().length; i++) {
            String name = "arg" + i;
            names.add(name);
            Object arg = w.arguments()[i];
            src.append("        ");
            if (arg instanceof int[] a) {
                String init = w.owners()[i] == i ? literal(a) : "arg" + w.owners()[i];
                src.append("int[] ").append(name).append(" = ").append(init);
            } else {
                src.append("int ").append(name).append(" = ").append(arg);
            }
            src.append(";\n");
        }
        String call = candidate.name() + "." + candidate.method().getName() + "(" + names + ")";
        src.append("        ");
        if (expected.exception() != null)
            src.append("assertThrowsExactly(").append(expected.exception()).append(".class, () -> ").append(call).append(")");
        else if (expected.returned() != null) {
            src.append("int actual = assertDoesNotThrow(() -> ").append(call).append(");\n");
            src.append("        assertEquals(").append(expected.returned()).append(", actual)");
        } else src.append("assertDoesNotThrow(() -> ").append(call).append(")");
        src.append(";\n");
        if (result.limits().mutations()) expected.arrays().forEach((idx, array) -> {
            if (w.owners()[idx] == idx)
                src.append("        assertArrayEquals(").append(literal(array)).append(", arg").append(idx).append(");\n");
        });
        return src.append("    }\n}\n").toString();
    }

    private static String literal(int[] a) {
        return "new int[]{" + String.join(", ", Arrays.stream(a).mapToObj(String::valueOf).toList()) + "}";
    }
}

package diff;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.*;

/** Execute with fresh arguments, preserving identity inside each call. */
final class Replay {
    record Output(Integer returned, String exception, Map<Integer, int[]> arrays) {
        String summary() {
            return exception != null ? "throws " + exception : returned == null ? "void" : "return " + returned;
        }

        Set<String> changes(Output next) {
            var changes = new LinkedHashSet<String>();
            String primary = difference(next, false);
            if (primary != null) changes.add(primary);
            if (arrays.keySet().stream().anyMatch(i -> !Arrays.equals(arrays.get(i), next.arrays.get(i))))
                changes.add("MUTATION");
            return changes;
        }

        String difference(Output next, boolean mutations) {
            if (!Objects.equals(exception, next.exception)) return "EXCEPTION";
            if (!Objects.equals(returned, next.returned)) return "RETURN";
            if (mutations) for (int i : arrays.keySet()) {
                if (!Arrays.equals(arrays.get(i), next.arrays.get(i))) return "MUTATION";
            }
            return null;
        }
    }

    static Output run(Method method, Object[] args) {
        Object[] copy = args.clone();
        Map<int[], int[]> clones = new IdentityHashMap<>();
        Map<Integer, int[]> observed = new TreeMap<>();
        for (int i = 0; i < copy.length; i++) {
            if (args[i] instanceof int[] a) {
                int[] b = clones.computeIfAbsent(a, key -> key.clone());
                copy[i] = b;
                observed.put(i, b);
            }
        }
        try {
            return new Output((Integer) method.invoke(null, copy), null, observed);
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof Error error) throw error;
            return new Output(null, e.getCause().getClass().getName(), observed);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    static int cells(Object[] args) {
        return Arrays.stream(args).filter(int[].class::isInstance).distinct().mapToInt(a -> ((int[]) a).length).sum();
    }

    static int magnitude(Object[] args) {
        int sum = 0;
        Set<int[]> seen = new HashSet<>();
        for (Object v : args) {
            if (v instanceof Integer n) sum += Math.abs(n);
            else if (seen.add((int[]) v)) for (int x : (int[]) v) sum += Math.abs(x);
        }
        return sum;
    }
}

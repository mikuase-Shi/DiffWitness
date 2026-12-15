package diff;

import java.lang.reflect.*;
import java.util.*;

/**
 * Independent finite oracle for the study. No Inputs, Replay, Z3 or IR calls.
 * An identity map records the first position of each distinct concrete array.
 */
final class Exhaustive {
    record Cost(int cells, int l1) implements Comparable<Cost> {
        @Override public int compareTo(Cost other) {
            return cells != other.cells ? Integer.compare(cells, other.cells) : Integer.compare(l1, other.l1);
        }
    }

    private record Outcome(Object value, Class<?> error, Object[] args) {}
    private final Method old, next;
    private final int bound, length;
    private final Object[] args;
    private final Map<String, Map<String, Cost>> minima = new TreeMap<>();
    private int inputs;

    Exhaustive(Method old, Method next, int bound, int length) {
        this.old = old;
        this.next = next;
        this.bound = bound;
        this.length = length;
        args = new Object[old.getParameterCount()];
    }

    int inputs() { return inputs; }
    Map<String, Map<String, Cost>> enumerate() throws ReflectiveOperationException {
        visit(0);
        return minima;
    }

    private void visit(int pos) throws ReflectiveOperationException {
        if (pos == args.length) {
            observe();
        } else if (old.getParameterTypes()[pos] == int.class) {
            for (int x = -bound; x <= bound; x++) {
                args[pos] = x;
                visit(pos + 1);
            }
        } else {
            var used = Collections.newSetFromMap(new IdentityHashMap<int[], Boolean>());
            for (int j = 0; j < pos; j++) if (args[j] instanceof int[] a && used.add(a)) {
                args[pos] = a;
                visit(pos + 1);
            }
            for (int n = 0; n <= length; n++) {
                int[] fresh = new int[n];
                args[pos] = fresh;
                fill(pos, fresh, 0);
            }
        }
    }

    private void fill(int pos, int[] array, int index) throws ReflectiveOperationException {
        if (index == array.length) visit(pos + 1);
        else for (int x = -bound; x <= bound; x++) {
            array[index] = x;
            fill(pos, array, index + 1);
        }
    }

    private Outcome execute(Method method) throws ReflectiveOperationException {
        Object[] copy = args.clone();
        for (int i = 0; i < args.length; i++) if (args[i] instanceof int[] a) {
            int first = 0;
            while (args[first] != a) first++;
            copy[i] = first == i ? a.clone() : copy[first];
        }
        try {
            return new Outcome(method.invoke(null, copy), null, copy);
        } catch (InvocationTargetException ex) {
            if (ex.getCause() instanceof Error error) throw error;
            return new Outcome(null, ex.getCause().getClass(), copy);
        }
    }

    private void observe() throws ReflectiveOperationException {
        inputs++;
        var owner = new IdentityHashMap<int[], Integer>();
        int[] ids = new int[args.length];
        int cells = 0, l1 = 0;
        for (int i = 0; i < args.length; i++) {
            if (args[i] instanceof int[] a) {
                if (owner.putIfAbsent(a, i) == null) {
                    cells += a.length;
                    for (int x : a) l1 += Math.abs(x);
                }
                ids[i] = owner.get(a);
            } else {
                ids[i] = -1;
                l1 += Math.abs((Integer) args[i]);
            }
        }
        var costs = minima.computeIfAbsent(Arrays.toString(ids), k -> new TreeMap<>());
        var cost = new Cost(cells, l1);
        Outcome a = execute(old), b = execute(next);
        if (a.error != b.error) costs.merge("EXCEPTION", cost, Exhaustive::minPair);
        else if (!Objects.equals(a.value, b.value)) costs.merge("RETURN", cost, Exhaustive::minPair);
        if (!Arrays.deepEquals(a.args, b.args)) costs.merge("MUTATION", cost, Exhaustive::minPair);
    }

    private static Cost minPair(Cost a, Cost b) { return a.compareTo(b) <= 0 ? a : b; }
}

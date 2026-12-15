package diff;

import com.microsoft.z3.*;
import java.util.*;

/** Both versions start with identical formulas. A shape maps arguments to object owners. */
final class Inputs {
    sealed interface Value permits Num, Ref {}
    record Num(BitVecExpr bits) implements Value {}
    record Ref(int id) implements Value {}
    record Buffer(BitVecExpr length, ArrayExpr<BitVecSort, BitVecSort> data) {}

    static List<int[]> shapes(Class<?>[] types, boolean aliases) {
        if (types.length > 8 || Arrays.stream(types).filter(t -> t == int[].class).count() > 3)
            throw new IllegalArgumentException("At most eight parameters including three arrays");
        List<int[]> result = new ArrayList<>();
        extend(types, aliases, new int[types.length], 0, result);
        return result;
    }

    // Restricted growth enumeration: reuse an earlier owner or allocate a fresh one.
    private static void extend(Class<?>[] types, boolean aliases, int[] shape, int i, List<int[]> out) {
        if (i == types.length) {
            out.add(shape.clone());
            return;
        }
        if (types[i] != int[].class && types[i] != int.class)
            throw new IllegalArgumentException("Only int and int[] parameters are supported");
        shape[i] = types[i] == int.class ? -1 : i;
        extend(types, aliases, shape, i + 1, out);
        if (aliases && types[i] == int[].class) {
            for (int j = 0; j < i; j++) if (shape[j] == j) {
                shape[i] = j;
                extend(types, true, shape, i + 1, out);
            }
        }
    }

    final Context z;
    final Value[] args;
    final Map<Ref, Buffer> heap = new LinkedHashMap<>();
    final List<BoolExpr> domain = new ArrayList<>();
    BitVecExpr cells, magnitude;

    Inputs(Context z, int[] shape, Limits limits) {
        this.z = z;
        args = new Value[shape.length];
        cells = magnitude = bv(0);
        for (int i = 0; i < shape.length; i++) {
            String name = "arg" + i;
            if (shape[i] < 0) {
                var x = z.mkBVConst(name, 32);
                args[i] = new Num(x);
                bound(x, limits.bound());
            } else if (shape[i] < i) {
                args[i] = args[shape[i]];
            } else {
                var ref = new Ref(i);
                args[i] = ref;
                var len = z.mkBVConst(name + "_len", 32);
                var sort = z.mkBitVecSort(32);
                var data = z.mkArrayConst(name, sort, sort);
                heap.put(ref, new Buffer(len, data));
                domain.add(z.mkBVULE(len, bv(limits.length())));
                cells = z.mkBVAdd(cells, len);
                for (int j = 0; j < limits.length(); j++) {
                    BitVecExpr v = (BitVecExpr) z.mkSelect(data, bv(j));
                    bound(v, limits.bound());
                    // Padding is not observable and must not affect minimization.
                    domain.add(z.mkImplies(z.mkBVULE(len, bv(j)), z.mkEq(v, bv(0))));
                }
            }
        }
    }

    private void bound(BitVecExpr x, int max) {
        domain.add(z.mkBVSGE(x, bv(-max)));
        domain.add(z.mkBVSLE(x, bv(max)));
        var abs = (BitVecExpr) z.mkITE(z.mkBVSLT(x, bv(0)), z.mkBVNeg(x), x);
        magnitude = z.mkBVAdd(magnitude, abs);
    }

    BitVecNum bv(int n) { return z.mkBV(n, 32); }

    int eval(Model m, Expr<BitVecSort> x) {
        return ((BitVecNum) m.eval(x, true)).getBigInteger().intValue();
    }

    int[] read(Model m, Buffer buf) {
        int[] a = new int[eval(m, buf.length())];
        for (int j = 0; j < a.length; j++) a[j] = eval(m, z.mkSelect(buf.data(), bv(j)));
        return a;
    }

    Object[] concrete(Model model) {
        Object[] values = new Object[args.length];
        Map<Ref, int[]> arrays = new HashMap<>();
        for (int i = 0; i < args.length; i++) {
            if (args[i] instanceof Num n) values[i] = eval(model, n.bits());
            else values[i] = arrays.computeIfAbsent((Ref) args[i], ref -> read(model, heap.get(ref)));
        }
        return values;
    }
}

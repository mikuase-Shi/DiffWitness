package diff;

import com.microsoft.z3.*;
import diff.Inputs.*;
import pascal.taie.ir.IR;
import pascal.taie.ir.exp.*;
import pascal.taie.ir.stmt.*;

import java.util.*;

/** Iterative, path-sensitive interpretation of Tai-e's three-address IR. */
final class Explorer {
    record Exit(BoolExpr condition, BitVecExpr result, String exception,
                Map<Ref, Buffer> heap, List<Integer> lines) {}

    private static final class Frame {
        final IR ir;
        final Var destination;
        final Map<Var, Value> locals = new HashMap<>();
        final Map<Long, Integer> backEdges = new HashMap<>();
        int pc;

        Frame(IR ir, Var destination) {
            this.ir = ir;
            this.destination = destination;
        }

        Frame copy() {
            Frame other = new Frame(ir, destination);
            other.pc = pc;
            other.locals.putAll(locals);
            other.backEdges.putAll(backEdges);
            return other;
        }
    }

    private static final class State {
        final Deque<Frame> stack = new ArrayDeque<>();
        final Map<Ref, Buffer> heap = new HashMap<>();
        final List<Integer> lines = new ArrayList<>();
        BoolExpr guard;

        State fork() {
            State other = new State();
            stack.forEach(f -> other.stack.addLast(f.copy()));
            other.heap.putAll(heap); // buffers are immutable, stores replace only one binding
            other.lines.addAll(lines);
            other.guard = guard;
            return other;
        }
    }

    private final Inputs in;
    private final Context z;
    private final Program program;
    private final Query q;
    private final Limits limits;
    private final List<Exit> exits = new ArrayList<>();
    private final Deque<State> todo = new ArrayDeque<>();
    private int nextRef;

    Explorer(Inputs in, Query q, Limits limits, Program program) {
        this.in = in;
        this.z = in.z;
        this.q = q;
        this.limits = limits;
        this.program = program;
        nextRef = in.args.length;
    }

    List<Exit> explore() {
        State start = new State();
        start.guard = z.mkTrue();
        start.heap.putAll(in.heap);
        Frame entry = new Frame(program.entry(), null);
        for (int i = 0; i < in.args.length; i++) entry.locals.put(entry.ir.getParam(i), in.args[i]);
        start.stack.push(entry);
        todo.push(start);
        int steps = 0;
        while (!todo.isEmpty()) {
            State state = todo.pop();
            try {
                while (true) {
                    if (exits.size() >= limits.paths() || ++steps > 30000) {
                        q.warnings.add("Path or step budget reached");
                        return exits;
                    }
                    Frame frame = state.stack.peek();
                    Stmt s = frame.ir.getStmt(frame.pc);
                    int line = s.getLineNumber();
                    if (line > 0 && (state.lines.isEmpty() || state.lines.get(state.lines.size()-1) != line))
                        state.lines.add(line);
                    if (!step(state, frame, s)) break;
                }
            } catch (UnsupportedOperationException e) {
                q.warnings.add(e.getMessage());
            }
        }
        return exits;
    }

    private boolean step(State s, Frame f, Stmt stmt) {
        if (stmt instanceof If branch) {
            BoolExpr cond = condition(branch.getCondition(), f);
            BoolExpr fall = z.mkAnd(s.guard, z.mkNot(cond));
            if (q.sat(fall)) {
                State sibling = s.fork();
                sibling.stack.peek().pc++;
                sibling.guard = fall;
                todo.push(sibling);
            }
            s.guard = z.mkAnd(s.guard, cond);
            return q.sat(s.guard) && jump(f, branch.getTarget().getIndex());
        }
        if (stmt instanceof Goto g) return jump(f, g.getTarget().getIndex());
        if (stmt instanceof Return ret) {
            Value result = ret.getValue() == null ? null : value(ret.getValue(), f);
            s.stack.pop();
            if (s.stack.isEmpty()) {
                exit(s, s.guard, result == null ? null : ((Num) result).bits(), null);
                return false;
            }
            if (f.destination != null) s.stack.peek().locals.put(f.destination, result);
            return true;
        }
        if (stmt instanceof Invoke call) {
            IR body = program.bodies().get(call.getMethodRef().toString());
            if (!call.isStatic() || body == null) throw unsupported(stmt);
            if (s.stack.size() > limits.calls()) {
                q.warnings.add("Call depth reached");
                return false;
            }
            Frame callee = new Frame(body, call.getResult());
            for (int i = 0; i < body.getParams().size(); i++)
                callee.locals.put(body.getParam(i), value(call.getInvokeExp().getArg(i), f));
            s.stack.push(callee);
        } else if (stmt instanceof AssignStmt<?, ?> a) {
            if (!assign(s, f, a)) return false;
        } else if (!(stmt instanceof Nop)) {
            throw unsupported(stmt);
        }
        f.pc++;
        return true;
    }

    private boolean jump(Frame f, int pc) {
        long edge = ((long) f.pc << 32) | pc;
        if (pc <= f.pc && f.backEdges.merge(edge, 1, Integer::sum) > limits.loops()) {
            q.warnings.add("Loop bound reached");
            return false;
        }
        f.pc = pc;
        return true;
    }

    private void exit(State s, BoolExpr guard, BitVecExpr result, String exception) {
        exits.add(new Exit(guard, result, exception, Map.copyOf(s.heap), List.copyOf(s.lines)));
    }

    // A failing instruction is observable, including all writes made before the exception.
    private boolean require(State s, BoolExpr valid, String exception) {
        BoolExpr error = z.mkAnd(s.guard, z.mkNot(valid));
        if (q.sat(error)) exit(s, error, null, "java.lang." + exception);
        s.guard = z.mkAnd(s.guard, valid);
        return q.sat(s.guard);
    }

    private boolean assign(State s, Frame f, AssignStmt<?, ?> a) {
        var left = a.getLValue();
        var right = a.getRValue();
        if (left instanceof ArrayAccess || right instanceof ArrayAccess) {
            var access = left instanceof ArrayAccess x ? x : (ArrayAccess) right;
            Ref ref = (Ref) value(access.getBase(), f);
            Buffer buf = s.heap.get(ref);
            var index = number(access.getIndex(), f);
            // An unsigned comparison also excludes negative indices for a nonnegative length.
            if (!require(s, z.mkBVULT(index, buf.length()), "ArrayIndexOutOfBoundsException")) return false;
            if (left instanceof ArrayAccess) {
                var updated = z.mkStore(buf.data(), index, number((Var) right, f));
                s.heap.put(ref, new Buffer(buf.length(), updated));
            } else {
                f.locals.put((Var) left, new Num((BitVecExpr) z.mkSelect(buf.data(), index)));
            }
            return true;
        }
        if (!(left instanceof Var dest)) throw unsupported(a);
        Value result;
        if (right instanceof NewArray alloc && alloc.getType().getName().equals("int[]")) {
            var len = number(alloc.getLength(), f);
            if (!require(s, z.mkBVSGE(len, in.bv(0)), "NegativeArraySizeException")) return false;
            var ref = new Ref(nextRef++);
            s.heap.put(ref, new Buffer(len, z.mkConstArray(z.mkBitVecSort(32), in.bv(0))));
            result = ref;
        } else if (right instanceof ArrayLengthExp length) {
            result = new Num(s.heap.get(value(length.getBase(), f)).length());
        } else if (right instanceof ArithmeticExp op) {
            var x = number(op.getOperand1(), f);
            var y = number(op.getOperand2(), f);
            if ((op.getOperator() == ArithmeticExp.Op.DIV || op.getOperator() == ArithmeticExp.Op.REM)
                    && !require(s, z.mkNot(z.mkEq(y, in.bv(0))), "ArithmeticException")) return false;
            result = new Num(switch (op.getOperator()) {
                case ADD -> z.mkBVAdd(x, y);
                case SUB -> z.mkBVSub(x, y);
                case MUL -> z.mkBVMul(x, y);
                case DIV -> z.mkBVSDiv(x, y);
                case REM -> z.mkBVSRem(x, y);
            });
        } else if (right instanceof NegExp neg) {
            result = new Num(z.mkBVNeg(number(neg.getOperand(), f)));
        } else if (right instanceof BitwiseExp op) {
            var x = number(op.getOperand1(), f);
            var y = number(op.getOperand2(), f);
            result = new Num(switch (op.getOperator()) {
                case AND -> z.mkBVAND(x, y);
                case OR -> z.mkBVOR(x, y);
                case XOR -> z.mkBVXOR(x, y);
            });
        } else if (right instanceof ShiftExp op) {
            var x = number(op.getOperand1(), f);
            var y = z.mkBVAND(number(op.getOperand2(), f), in.bv(31));
            result = new Num(switch (op.getOperator()) {
                case SHL -> z.mkBVSHL(x, y);
                case SHR -> z.mkBVASHR(x, y);
                case USHR -> z.mkBVLSHR(x, y);
            });
        } else if (right instanceof IntLiteral lit) {
            result = new Num(in.bv(lit.getValue()));
        } else if (right instanceof Var var) {
            result = value(var, f);
        } else throw unsupported(a);
        f.locals.put(dest, result);
        return true;
    }

    private Value value(Var v, Frame f) {
        if (v.isConst() && v.getConstValue() instanceof IntLiteral n) return new Num(in.bv(n.getValue()));
        Value result = f.locals.get(v);
        if (result == null) throw unsupported(v);
        return result;
    }

    private BitVecExpr number(Var v, Frame f) {
        if (value(v, f) instanceof Num n) return n.bits();
        throw unsupported(v);
    }

    private BoolExpr condition(ConditionExp e, Frame f) {
        Value a = value(e.getOperand1(), f), b = value(e.getOperand2(), f);
        if (a instanceof Ref && b instanceof Ref) {
            return switch (e.getOperator()) {
                case EQ -> z.mkBool(a.equals(b));
                case NE -> z.mkBool(!a.equals(b));
                default -> throw unsupported(e);
            };
        }
        var x = ((Num) a).bits();
        var y = ((Num) b).bits();
        return switch (e.getOperator()) {
            case EQ -> z.mkEq(x, y);
            case NE -> z.mkNot(z.mkEq(x, y));
            case LT -> z.mkBVSLT(x, y);
            case LE -> z.mkBVSLE(x, y);
            case GT -> z.mkBVSGT(x, y);
            case GE -> z.mkBVSGE(x, y);
        };
    }

    private UnsupportedOperationException unsupported(Object ir) {
        return new UnsupportedOperationException("Unsupported IR: " + ir);
    }
}

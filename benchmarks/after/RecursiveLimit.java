public class RecursiveLimit {
    public static int run(int x) {
        return step(x & 2);
    }
    static int step(int n) { return n <= 0 ? 0 : 1 + step(n - 1); }
}

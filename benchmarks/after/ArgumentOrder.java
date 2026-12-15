public class ArgumentOrder {
    public static int run(int x, int y) {
        return fee(y, x);
    }
    static int fee(int n, int k) { return n + 2 * k; }
}

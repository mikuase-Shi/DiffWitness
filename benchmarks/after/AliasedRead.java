public class AliasedRead {
    public static int run(int[] a, int[] b) {
        if (a.length == 0 || b.length == 0) return 0;
        a[0] = 0;
        return b[0];
    }
}

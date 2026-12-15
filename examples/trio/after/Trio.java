public class Trio {
    public static int run(int[] a, int[] b, int[] c) {
        if (a.length == 0 || b.length == 0 || c.length == 0) return 0;
        c[0] = 3;
        b[0] = 2;
        a[0] = 1;
        return a[0];
    }
}

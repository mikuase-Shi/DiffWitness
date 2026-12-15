public class CopyOrUpdate {
    public static int run(int[] a) {
        int[] tmp = a;
        if (a.length > 0) tmp[0] = 2;
        return 0;
    }
}

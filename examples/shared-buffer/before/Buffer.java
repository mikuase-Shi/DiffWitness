public class Buffer {
    public static int adjust(int[] source, int[] target) {
        if (source.length == 0 || target.length == 0) return 0;
        int snapshot = source[0];
        target[0] = 0;
        target[0] = snapshot + 1;
        return 1;
    }
}

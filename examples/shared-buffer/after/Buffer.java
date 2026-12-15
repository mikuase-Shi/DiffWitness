public class Buffer {
    public static int adjust(int[] source, int[] target) {
        if (source.length == 0 || target.length == 0) return 0;
        target[0] = 0;
        target[0] = source[0] + 1;
        return 1;
    }
}

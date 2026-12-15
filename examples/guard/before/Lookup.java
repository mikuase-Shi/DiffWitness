public class Lookup {
    public static int read(int[] values, int index) {
        if (index < 0 || index >= values.length) return -1;
        return values[index];
    }
}

public class Total {
    public static int sum(int[] values) {
        int s = 0;
        for (int i = 0; i < values.length; i++) s += values[i];
        return s;
    }
}

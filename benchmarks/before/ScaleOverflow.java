public class ScaleOverflow {
    public static int run(int x) {
        return x * 1000000 / 1000000;
    }
}

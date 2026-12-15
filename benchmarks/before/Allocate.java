public class Allocate {
    public static int run(int x) {
        if (x < 0) return 0;
        return new int[x].length;
    }
}

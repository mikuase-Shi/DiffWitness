import static org.junit.jupiter.api.Assertions.*;

public class RegressionTest {
    @org.junit.jupiter.api.Test
    void preservesBaselineBehavior() {
        int[] arg0 = new int[]{0};
        int[] arg1 = arg0;
        int[] arg2 = arg0;
        int actual = assertDoesNotThrow(() -> Trio.run(arg0, arg1, arg2));
        assertEquals(3, actual);
        assertArrayEquals(new int[]{3}, arg0);
    }
}

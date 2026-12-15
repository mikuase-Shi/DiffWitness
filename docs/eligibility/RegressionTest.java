import static org.junit.jupiter.api.Assertions.*;

public class RegressionTest {
    @org.junit.jupiter.api.Test
    void preservesBaselineBehavior() {
        int arg0 = 18;
        int arg1 = 100;
        int actual = assertDoesNotThrow(() -> Eligibility.run(arg0, arg1));
        assertEquals(1, actual);
    }
}

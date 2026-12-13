package fixture.cycle.beta;

import fixture.cycle.alpha.Alpha;

/**
 * Test fixture participating in a deliberate module cycle.
 */
public class Beta {

    public String name() {
        return "beta";
    }

    public String describeAlpha() {
        return new Alpha().name();
    }
}

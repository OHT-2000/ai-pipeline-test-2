package fixture.cycle.alpha;

import fixture.cycle.beta.Beta;

/**
 * Test fixture participating in a deliberate module cycle.
 */
public class Alpha {

    public String name() {
        return "alpha";
    }

    public String describeBeta() {
        return new Beta().name();
    }
}

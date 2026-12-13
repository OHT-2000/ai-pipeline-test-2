package fixture.illegal.alpha;

import fixture.illegal.beta.internal.Hidden;

/**
 * Test fixture that illegally reaches into another module's internal package.
 */
public class Alpha {

    public String value() {
        return new Hidden().value();
    }
}

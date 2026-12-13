package fixture.illegal.beta.internal;

/**
 * Non-exposed fixture type; another module must not depend on it.
 */
public class Hidden {

    public String value() {
        return "hidden";
    }
}

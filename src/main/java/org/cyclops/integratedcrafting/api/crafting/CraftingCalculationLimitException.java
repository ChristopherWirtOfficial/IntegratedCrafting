package org.cyclops.integratedcrafting.api.crafting;

/**
 * Thrown when calculating crafting jobs takes longer than it may.
 *
 * Calculating the jobs for a request walks through every way the network knows of to make what is needed,
 * which can grow without bound for deep recipe chains with many alternatives.
 * This is unchecked, so that it passes the places where the calculation catches its own errors to try other
 * recipes, and ends the whole calculation at once.
 * @author rubensworks
 */
public class CraftingCalculationLimitException extends RuntimeException {

    private final long limitMillis;

    public CraftingCalculationLimitException(long limitMillis) {
        super(String.format("Gave up working out how to craft this after %s seconds: the recipe chain is too large. " +
                "Craft some of the intermediate items first, or ask for fewer.", limitMillis / 1000.0));
        this.limitMillis = limitMillis;
    }

    /**
     * @return How long the calculation was allowed to take, in milliseconds.
     */
    public long getLimitMillis() {
        return limitMillis;
    }
}

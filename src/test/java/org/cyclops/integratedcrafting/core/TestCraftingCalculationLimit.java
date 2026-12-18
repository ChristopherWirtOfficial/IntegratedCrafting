package org.cyclops.integratedcrafting.core;

import org.cyclops.integratedcrafting.api.crafting.CraftingCalculationLimitException;
import org.junit.After;
import org.junit.Test;

import static org.hamcrest.CoreMatchers.equalTo;
import static org.junit.Assert.assertThat;
import static org.junit.Assert.fail;

public class TestCraftingCalculationLimit {

    private long now;

    @After
    public void cleanUp() {
        // Leave no limit behind for other tests on this thread
        for (int i = 0; i < 10; i++) {
            CraftingCalculationLimit.exit();
        }
    }

    @Test
    public void testNoLimitOutsideACalculation() {
        now = Long.MAX_VALUE / 2;
        CraftingCalculationLimit.check();
    }

    @Test
    public void testWithinTheLimit() {
        CraftingCalculationLimit.enter(() -> now, 500);
        now += 499_000_000L;
        CraftingCalculationLimit.check();
        CraftingCalculationLimit.exit();
    }

    @Test
    public void testPastTheLimit() {
        CraftingCalculationLimit.enter(() -> now, 500);
        now += 501_000_000L;
        try {
            CraftingCalculationLimit.check();
            fail("expected the limit to be reached");
        } catch (CraftingCalculationLimitException e) {
            assertThat(e.getLimitMillis(), equalTo(500L));
        } finally {
            CraftingCalculationLimit.exit();
        }
    }

    @Test
    public void testANestedCalculationSharesTheLimitOfTheOuterOne() {
        CraftingCalculationLimit.enter(() -> now, 500);
        now += 400_000_000L;
        // A nested calculation with a longer limit does not get a fresh one
        CraftingCalculationLimit.enter(() -> now, 20_000);
        now += 200_000_000L;
        try {
            CraftingCalculationLimit.check();
            fail("expected the outer limit to apply");
        } catch (CraftingCalculationLimitException e) {
            assertThat(e.getLimitMillis(), equalTo(500L));
        }
        CraftingCalculationLimit.exit();
        CraftingCalculationLimit.exit();
    }

    @Test
    public void testTheLimitEndsWithTheCalculation() {
        CraftingCalculationLimit.enter(() -> now, 500);
        CraftingCalculationLimit.exit();
        now += 10_000_000_000L;
        CraftingCalculationLimit.check();
        // A new calculation starts its own limit
        CraftingCalculationLimit.enter(() -> now, 500);
        CraftingCalculationLimit.check();
        CraftingCalculationLimit.exit();
    }

    @Test
    public void testTheClockWrappingAroundDoesNotEndACalculation() {
        now = Long.MAX_VALUE - 100_000_000L;
        CraftingCalculationLimit.enter(() -> now, 500);
        now += 200_000_000L; // wraps around to a negative value
        CraftingCalculationLimit.check();
        CraftingCalculationLimit.exit();
    }
}

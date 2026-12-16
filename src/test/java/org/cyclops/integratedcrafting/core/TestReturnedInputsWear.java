package org.cyclops.integratedcrafting.core;

import org.cyclops.commoncapabilities.api.ingredient.IPrototypedIngredient;
import org.cyclops.commoncapabilities.api.ingredient.PrototypedIngredient;
import org.cyclops.integratedcrafting.ingredient.ComplexStack;
import org.cyclops.integratedcrafting.ingredient.IngredientComponentStubs;
import org.junit.Test;

import static org.hamcrest.CoreMatchers.sameInstance;
import static org.junit.Assert.assertThat;

/**
 * Only items wear down, so for other kinds of ingredients nothing changes.
 * Items themselves need the game to be running, and are covered there.
 */
public class TestReturnedInputsWear {

    @Test
    public void testNonItemInputIsLeftAsIs() {
        IPrototypedIngredient<ComplexStack, Integer> prototype = new PrototypedIngredient<>(IngredientComponentStubs.COMPLEX,
                new ComplexStack(ComplexStack.Group.A, 0, 1, null), ComplexStack.Match.EXACT);

        assertThat(ReturnedInputs.ignoringWear(prototype), sameInstance(prototype));
    }

}

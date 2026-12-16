package org.cyclops.integratedcrafting.core;

import com.google.common.collect.Lists;
import org.cyclops.commoncapabilities.api.capability.recipehandler.IPrototypedIngredientAlternatives;
import org.cyclops.commoncapabilities.api.capability.recipehandler.IRecipeDefinition;
import org.cyclops.commoncapabilities.api.capability.recipehandler.PrototypedIngredientAlternativesList;
import org.cyclops.integratedcrafting.ingredient.ComplexStack;
import org.cyclops.integratedcrafting.ingredient.IngredientComponentStubs;
import org.junit.Test;

import java.util.List;

import static org.hamcrest.CoreMatchers.equalTo;
import static org.junit.Assert.assertThat;

/**
 * Only items can be handed back by a craft, so for other kinds of ingredients nothing changes.
 * Items themselves need the game to be running, and are covered there.
 */
public class TestReturnedInputs {

    private static final ComplexStack C_A = new ComplexStack(ComplexStack.Group.A, 0, 1, null);
    private static final ComplexStack C_B = new ComplexStack(ComplexStack.Group.A, 1, 1, null);

    @Test
    public void testNonItemInputDoesNotComeBack() {
        IRecipeDefinition recipe = RecipeHelpers.newSimpleRecipe(Lists.newArrayList(C_A, C_B), Lists.newArrayList(C_A));
        List<IPrototypedIngredientAlternatives<ComplexStack, Integer>> inputs = recipe.getInputs(IngredientComponentStubs.COMPLEX);

        assertThat(ReturnedInputs.comesBack(inputs, 0), equalTo(false));
        assertThat(ReturnedInputs.comesBack(inputs, 1), equalTo(false));
    }

    @Test
    public void testInputOutOfRangeDoesNotComeBack() {
        IRecipeDefinition recipe = RecipeHelpers.newSimpleRecipe(Lists.newArrayList(C_A), Lists.newArrayList(C_B));
        List<IPrototypedIngredientAlternatives<ComplexStack, Integer>> inputs = recipe.getInputs(IngredientComponentStubs.COMPLEX);

        assertThat(ReturnedInputs.comesBack(inputs, -1), equalTo(false));
        assertThat(ReturnedInputs.comesBack(inputs, 1), equalTo(false));
    }

    @Test
    public void testInputWithoutAlternativesDoesNotComeBack() {
        List<IPrototypedIngredientAlternatives<ComplexStack, Integer>> inputs = Lists.newArrayList(
                new PrototypedIngredientAlternativesList<>(Lists.newArrayList()));

        assertThat(ReturnedInputs.comesBack(inputs, 0), equalTo(false));
    }

    @Test
    public void testRecipeFlagStillCounts() {
        IRecipeDefinition recipe = RecipeHelpers.newSimpleRecipe(Lists.newArrayList(C_A, C_B), Lists.newArrayList(C_A));

        assertThat(CraftingHelpers.isInputReusable(recipe, IngredientComponentStubs.COMPLEX, 0), equalTo(false));
        assertThat(CraftingHelpers.isInputReusable(recipe, IngredientComponentStubs.COMPLEX, 1), equalTo(false));
    }

}

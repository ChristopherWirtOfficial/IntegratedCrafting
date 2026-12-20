package org.cyclops.integratedcrafting.core;

import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import org.cyclops.commoncapabilities.api.capability.recipehandler.IRecipeDefinition;
import org.cyclops.integratedcrafting.ingredient.ComplexStack;
import org.cyclops.integratedcrafting.ingredient.IngredientComponentStubs;
import org.junit.Before;
import org.junit.Test;

import java.util.List;
import java.util.Map;

import static org.hamcrest.CoreMatchers.equalTo;
import static org.junit.Assert.assertThat;

/**
 * Different recipes for the same output are tried in the order of the priority of their crafting interfaces.
 */
public class TestRecipeIndexPriority {

    private static final ComplexStack OUTPUT = new ComplexStack(ComplexStack.Group.A, 0, 1, null);

    private Map<IRecipeDefinition, Integer> priorities;
    private IRecipeDefinition recipe1;
    private IRecipeDefinition recipe2;
    private IRecipeDefinition recipe3;

    @Before
    public void beforeEach() {
        priorities = Maps.newIdentityHashMap();
        recipe1 = newRecipe(1);
        recipe2 = newRecipe(2);
        recipe3 = newRecipe(3);
    }

    private static IRecipeDefinition newRecipe(int input) {
        return RecipeHelpers.newSimpleRecipe(
                Lists.newArrayList(new ComplexStack(ComplexStack.Group.A, input, 1, null)), Lists.newArrayList(OUTPUT));
    }

    private List<IRecipeDefinition> getRecipes(RecipeIndexDefault recipeIndex) {
        recipeIndex.addRecipe(recipe1);
        recipeIndex.addRecipe(recipe2);
        recipeIndex.addRecipe(recipe3);
        return Lists.newArrayList(recipeIndex.getRecipes(IngredientComponentStubs.COMPLEX, OUTPUT, ComplexStack.Match.EXACT));
    }

    private RecipeIndexDefault newIndex() {
        return new RecipeIndexDefault(recipe -> priorities.getOrDefault(recipe, 0));
    }

    @Test
    public void testNoPriorities() {
        assertThat(getRecipes(new RecipeIndexDefault()), equalTo(Lists.newArrayList(recipe1, recipe2, recipe3)));
    }

    @Test
    public void testEqualPrioritiesKeepOrder() {
        assertThat(getRecipes(newIndex()), equalTo(Lists.newArrayList(recipe1, recipe2, recipe3)));
    }

    @Test
    public void testHigherPriorityFirst() {
        priorities.put(recipe3, 5);
        assertThat(getRecipes(newIndex()), equalTo(Lists.newArrayList(recipe3, recipe1, recipe2)));
    }

    @Test
    public void testNegativePriorityLast() {
        priorities.put(recipe1, -1);
        assertThat(getRecipes(newIndex()), equalTo(Lists.newArrayList(recipe2, recipe3, recipe1)));
    }

}

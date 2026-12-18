package org.cyclops.integratedcrafting.core;

import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import com.google.common.collect.Sets;
import org.cyclops.commoncapabilities.api.capability.recipehandler.IPrototypedIngredientAlternatives;
import org.cyclops.commoncapabilities.api.capability.recipehandler.PrototypedIngredientAlternativesList;
import org.cyclops.commoncapabilities.api.capability.recipehandler.RecipeDefinition;
import org.cyclops.commoncapabilities.api.ingredient.IngredientComponent;
import org.cyclops.commoncapabilities.api.ingredient.MixedIngredients;
import org.cyclops.commoncapabilities.api.ingredient.PrototypedIngredient;
import org.cyclops.commoncapabilities.api.ingredient.storage.IngredientComponentStorageEmpty;
import org.cyclops.integratedcrafting.api.crafting.CraftingCalculationLimitException;
import org.cyclops.integratedcrafting.api.crafting.CraftingJobDependencyGraph;
import org.cyclops.integratedcrafting.core.RecipeIndexDefault;
import org.cyclops.integratedcrafting.ingredient.ComplexStack;
import org.cyclops.integratedcrafting.ingredient.IngredientComponentStubs;
import org.junit.After;
import org.junit.Test;

import java.util.List;
import java.util.Map;

import static org.junit.Assert.fail;

/**
 * The limit has to stop the planner from deep inside a recipe chain, past the places where the planner catches
 * its own failures to try other recipes.
 */
public class TestCraftingCalculationLimitInPlanner {

    private long now;

    @After
    public void cleanUp() {
        for (int i = 0; i < 10; i++) {
            CraftingCalculationLimit.exit();
        }
    }

    private static RecipeDefinition recipe(int input, int output) {
        Map<IngredientComponent<?, ?>, List<IPrototypedIngredientAlternatives<?, ?>>> in = Maps.newIdentityHashMap();
        in.put(IngredientComponentStubs.COMPLEX, Lists.newArrayList(
                new PrototypedIngredientAlternativesList<>(Lists.newArrayList(
                        new PrototypedIngredient<>(IngredientComponentStubs.COMPLEX,
                                new ComplexStack(ComplexStack.Group.A, 0, 1, null), ComplexStack.Match.EXACT)))));
        Map<IngredientComponent<?, ?>, List<?>> out = Maps.newIdentityHashMap();
        out.put(IngredientComponentStubs.COMPLEX, Lists.newArrayList(new ComplexStack(ComplexStack.Group.B, 0, 1, null)));
        return new RecipeDefinition(in, new MixedIngredients(out));
    }

    @Test
    public void testTheLimitStopsAPlanInsideItsChain() throws Exception {
        // B is made from A, and nothing makes A, with nothing in storage.
        // Without a limit this ends with "A is missing"; with the limit reached while looking at A, it must end
        // with the limit instead of being caught on the way up.
        RecipeIndexDefault recipeIndex = new RecipeIndexDefault();
        recipeIndex.addRecipe(recipe(0, 1));
        CraftingCalculationLimit.enter(() -> now += 1_000_000L, 2);
        try {
            CraftingHelpers.calculateCraftingJobs(recipeIndex, 0, IngredientComponentStorageEmpty::new,
                    IngredientComponentStubs.COMPLEX, new ComplexStack(ComplexStack.Group.B, 0, 1, null), ComplexStack.Match.EXACT, true,
                    Maps.newIdentityHashMap(), Maps.newIdentityHashMap(), () -> 0, new CraftingJobDependencyGraph(),
                    Sets.newHashSet(), false);
            fail("expected the limit to stop the plan");
        } catch (CraftingCalculationLimitException e) {
            // As it should
        } finally {
            CraftingCalculationLimit.exit();
        }
    }
}

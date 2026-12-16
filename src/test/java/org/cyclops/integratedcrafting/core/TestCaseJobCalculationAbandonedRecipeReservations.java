package org.cyclops.integratedcrafting.core;

import com.google.common.collect.Iterables;
import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import com.google.common.collect.Sets;
import org.cyclops.commoncapabilities.api.capability.recipehandler.IPrototypedIngredientAlternatives;
import org.cyclops.commoncapabilities.api.capability.recipehandler.IRecipeDefinition;
import org.cyclops.commoncapabilities.api.capability.recipehandler.PrototypedIngredientAlternativesList;
import org.cyclops.commoncapabilities.api.capability.recipehandler.RecipeDefinition;
import org.cyclops.commoncapabilities.api.ingredient.IPrototypedIngredient;
import org.cyclops.commoncapabilities.api.ingredient.IngredientComponent;
import org.cyclops.commoncapabilities.api.ingredient.MixedIngredients;
import org.cyclops.commoncapabilities.api.ingredient.PrototypedIngredient;
import org.cyclops.commoncapabilities.api.ingredient.storage.IIngredientComponentStorage;
import org.cyclops.cyclopscore.datastructure.Wrapper;
import org.cyclops.cyclopscore.ingredient.collection.IIngredientCollectionMutable;
import org.cyclops.cyclopscore.ingredient.collection.IngredientCollectionPrototypeMap;
import org.cyclops.cyclopscore.ingredient.storage.IngredientComponentStorageCollectionWrapper;
import org.cyclops.integratedcrafting.api.crafting.CraftingJob;
import org.cyclops.integratedcrafting.api.crafting.CraftingJobDependencyGraph;
import org.cyclops.integratedcrafting.api.crafting.RecursiveCraftingRecipeException;
import org.cyclops.integratedcrafting.api.crafting.UnknownCraftingRecipeException;
import org.cyclops.integratedcrafting.ingredient.ComplexStack;
import org.cyclops.integratedcrafting.ingredient.IngredientComponentStubs;
import org.junit.Before;
import org.junit.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import static org.hamcrest.CoreMatchers.equalTo;
import static org.junit.Assert.assertThat;

/**
 * An item has two recipes that share an ingredient. The first recipe can not be completed,
 * the second one can. What the first recipe set aside while it was tried must be available to the second.
 */
public class TestCaseJobCalculationAbandonedRecipeReservations {

    private static final ComplexStack C_PRODUCT = new ComplexStack(ComplexStack.Group.A, 0, 1, null);
    private static final ComplexStack C_SHARED = new ComplexStack(ComplexStack.Group.A, 1, 1, null);
    private static final ComplexStack C_UNAVAILABLE = new ComplexStack(ComplexStack.Group.A, 2, 1, null);
    private static final ComplexStack C_AVAILABLE = new ComplexStack(ComplexStack.Group.A, 3, 1, null);

    private IRecipeDefinition recipeWithUnavailable;
    private IRecipeDefinition recipeWithAvailable;

    private RecipeIndexDefault recipeIndex;
    private Function<IngredientComponent<?, ?>, IIngredientComponentStorage> storageGetter;
    private Map<IngredientComponent<?, ?>, IngredientCollectionPrototypeMap<?, ?>> simulatedExtractionMemory;
    private Map<IngredientComponent<?, ?>, IIngredientCollectionMutable<?, ?>> simulatedExtractionMemoryReusable;
    private CraftingHelpers.IIdentifierGenerator identifierGenerator;
    private CraftingJobDependencyGraph craftingJobDependencyGraph;
    private Set<IPrototypedIngredient> parentDependencies;

    private void beforeEachCommon() {
        recipeIndex = new RecipeIndexDefault();
        simulatedExtractionMemory = Maps.newIdentityHashMap();
        simulatedExtractionMemoryReusable = Maps.newIdentityHashMap();
        Wrapper<Integer> id = new Wrapper<>(0);
        identifierGenerator = () -> {
            int last = id.get();
            id.set(last + 1);
            return last;
        };
        craftingJobDependencyGraph = new CraftingJobDependencyGraph();
        parentDependencies = Sets.newHashSet();
    }

    private IngredientComponentStorageCollectionWrapper<ComplexStack, Integer> newStorage(ComplexStack... contents) {
        IngredientComponentStorageCollectionWrapper<ComplexStack, Integer> storage = new IngredientComponentStorageCollectionWrapper<>(new IngredientCollectionPrototypeMap<>(IngredientComponentStubs.COMPLEX));
        for (ComplexStack content : contents) {
            storage.insert(content, false);
        }
        storageGetter = (c) -> storage;
        return storage;
    }

    private CraftingJob calculate(ComplexStack instance) throws UnknownCraftingRecipeException, RecursiveCraftingRecipeException {
        return CraftingHelpers.calculateCraftingJobs(recipeIndex, 0, storageGetter,
                IngredientComponentStubs.COMPLEX, instance, ComplexStack.Match.EXACT, true,
                simulatedExtractionMemory, simulatedExtractionMemoryReusable, identifierGenerator, craftingJobDependencyGraph, parentDependencies, true);
    }

    @Before
    public void beforeEach() {
        beforeEachCommon();

        // Recipes are tried in the order in which they are added
        recipeWithUnavailable = RecipeHelpers.newSimpleRecipe(
                Lists.newArrayList(C_SHARED, C_UNAVAILABLE),
                Lists.newArrayList(C_PRODUCT)
        );
        recipeIndex.addRecipe(recipeWithUnavailable);

        recipeWithAvailable = RecipeHelpers.newSimpleRecipe(
                Lists.newArrayList(C_SHARED, C_AVAILABLE),
                Lists.newArrayList(C_PRODUCT)
        );
        recipeIndex.addRecipe(recipeWithAvailable);
    }

    @Test
    public void testSecondRecipeCanUseWhatFirstRecipeReserved() throws UnknownCraftingRecipeException, RecursiveCraftingRecipeException {
        // Exactly enough for the second recipe
        newStorage(C_SHARED, C_AVAILABLE);

        CraftingJob jobMain = calculate(C_PRODUCT);

        assertThat(jobMain.getAmount(), equalTo(1));
        assertThat(jobMain.getRecipe(), equalTo(recipeWithAvailable));
        assertThat(Sets.newHashSet(jobMain.getIngredientsStorage().getInstances(IngredientComponentStubs.COMPLEX)), equalTo(Sets.newHashSet(
                C_SHARED, C_AVAILABLE
        )));
        assertThat(craftingJobDependencyGraph.getCraftingJobs().size(), equalTo(0));
    }

    @Test
    public void testSecondRecipeCanUseWhatFirstRecipeReservedMultiple() throws UnknownCraftingRecipeException, RecursiveCraftingRecipeException {
        // Exactly enough for three times the second recipe
        newStorage(C_SHARED.withAmount(3), C_AVAILABLE.withAmount(3));

        CraftingJob jobMain = calculate(C_PRODUCT.withAmount(3));

        assertThat(jobMain.getAmount(), equalTo(3));
        assertThat(jobMain.getRecipe(), equalTo(recipeWithAvailable));
        assertThat(Sets.newHashSet(jobMain.getIngredientsStorage().getInstances(IngredientComponentStubs.COMPLEX)), equalTo(Sets.newHashSet(
                C_SHARED.withAmount(3), C_AVAILABLE.withAmount(3)
        )));
    }

    @Test(expected = UnknownCraftingRecipeException.class)
    public void testNoRecipeCanBeCompleted() throws UnknownCraftingRecipeException, RecursiveCraftingRecipeException {
        newStorage(C_SHARED);

        calculate(C_PRODUCT);
    }

}

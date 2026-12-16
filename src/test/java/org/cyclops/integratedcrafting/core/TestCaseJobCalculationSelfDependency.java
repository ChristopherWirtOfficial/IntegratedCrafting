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
 * An item can be converted into a higher tier and back, and can also be made from a raw item.
 * When the item is requested, the conversion recipes must not be used to craft it,
 * as that would mean crafting the item in order to craft the item.
 */
public class TestCaseJobCalculationSelfDependency {

    private static final ComplexStack C_ITEM = new ComplexStack(ComplexStack.Group.A, 0, 1, null);
    private static final ComplexStack C_HIGHER = new ComplexStack(ComplexStack.Group.A, 1, 1, null);
    private static final ComplexStack C_RAW = new ComplexStack(ComplexStack.Group.A, 2, 1, null);

    private IRecipeDefinition recipeItemFromHigher;
    private IRecipeDefinition recipeHigherFromItem;
    private IRecipeDefinition recipeItemFromRaw;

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
        recipeItemFromHigher = RecipeHelpers.newSimpleRecipe(
                Lists.newArrayList(C_HIGHER),
                Lists.newArrayList(C_ITEM.withAmount(4))
        );
        recipeIndex.addRecipe(recipeItemFromHigher);

        recipeHigherFromItem = RecipeHelpers.newSimpleRecipe(
                Lists.newArrayList(C_ITEM.withAmount(4)),
                Lists.newArrayList(C_HIGHER)
        );
        recipeIndex.addRecipe(recipeHigherFromItem);

        recipeItemFromRaw = RecipeHelpers.newSimpleRecipe(
                Lists.newArrayList(C_RAW.withAmount(4)),
                Lists.newArrayList(C_ITEM)
        );
        recipeIndex.addRecipe(recipeItemFromRaw);
    }

    @Test
    public void testRequestedInstanceIsNotCraftedToCraftItself() throws UnknownCraftingRecipeException, RecursiveCraftingRecipeException {
        // Enough to craft the item four times, which the round trip through the higher tier would need
        newStorage(C_RAW.withAmount(16));
        parentDependencies = CraftingHelpers.newParentDependencies(IngredientComponentStubs.COMPLEX, C_ITEM, ComplexStack.Match.EXACT);

        CraftingJob jobMain = calculate(C_ITEM);

        assertThat(jobMain.getAmount(), equalTo(1));
        assertThat(jobMain.getRecipe(), equalTo(recipeItemFromRaw));
        assertThat(jobMain.getIngredientsStorage().getInstances(IngredientComponentStubs.COMPLEX), equalTo(Lists.newArrayList(
                C_RAW.withAmount(4)
        )));
        assertThat(craftingJobDependencyGraph.getCraftingJobs().size(), equalTo(0));
    }

    @Test
    public void testParentDependenciesHoldRequestedInstanceOnce() {
        Set<IPrototypedIngredient> dependencies = CraftingHelpers.newParentDependencies(IngredientComponentStubs.COMPLEX, C_ITEM.withAmount(8), ComplexStack.Match.EXACT);

        assertThat(dependencies, equalTo(Sets.<IPrototypedIngredient>newHashSet(
                new PrototypedIngredient<>(IngredientComponentStubs.COMPLEX, C_ITEM, ComplexStack.Match.EXACT)
        )));
    }

}

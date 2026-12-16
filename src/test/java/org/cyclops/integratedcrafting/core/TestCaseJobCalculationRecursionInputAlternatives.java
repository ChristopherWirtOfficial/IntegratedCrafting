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
 * A recipe input has two alternatives. Crafting the first one leads back to itself (an item and its
 * storage block that are made from each other), crafting the second one is possible.
 * The second alternative has to be used.
 */
public class TestCaseJobCalculationRecursionInputAlternatives {

    private static final ComplexStack C_PRODUCT = new ComplexStack(ComplexStack.Group.A, 0, 1, null);
    private static final ComplexStack C_LOOPING = new ComplexStack(ComplexStack.Group.A, 1, 1, null);
    private static final ComplexStack C_LOOPING_BLOCK = new ComplexStack(ComplexStack.Group.A, 2, 1, null);
    private static final ComplexStack C_CRAFTABLE = new ComplexStack(ComplexStack.Group.A, 3, 1, null);
    private static final ComplexStack C_RAW = new ComplexStack(ComplexStack.Group.A, 4, 1, null);

    private IRecipeDefinition recipeProduct;
    private IRecipeDefinition recipeLoopingFromBlock;
    private IRecipeDefinition recipeBlockFromLooping;
    private IRecipeDefinition recipeCraftable;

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

        // One input, that accepts either the looping or the craftable item (in that order)
        Map<IngredientComponent<?, ?>, List<IPrototypedIngredientAlternatives<?, ?>>> mapIn = Maps.newIdentityHashMap();
        mapIn.put(IngredientComponentStubs.COMPLEX, Lists.newArrayList(new PrototypedIngredientAlternativesList<>(Lists.newArrayList(
                new PrototypedIngredient<>(IngredientComponentStubs.COMPLEX, C_LOOPING, ComplexStack.Match.EXACT),
                new PrototypedIngredient<>(IngredientComponentStubs.COMPLEX, C_CRAFTABLE, ComplexStack.Match.EXACT)
        ))));
        Map<IngredientComponent<?, ?>, List<?>> mapOut = Maps.newIdentityHashMap();
        mapOut.put(IngredientComponentStubs.COMPLEX, Lists.newArrayList(C_PRODUCT));
        recipeProduct = new RecipeDefinition(mapIn, new MixedIngredients(mapOut));
        recipeIndex.addRecipe(recipeProduct);

        recipeLoopingFromBlock = RecipeHelpers.newSimpleRecipe(
                Lists.newArrayList(C_LOOPING_BLOCK),
                Lists.newArrayList(C_LOOPING.withAmount(9))
        );
        recipeIndex.addRecipe(recipeLoopingFromBlock);

        recipeBlockFromLooping = RecipeHelpers.newSimpleRecipe(
                Lists.newArrayList(C_LOOPING.withAmount(9)),
                Lists.newArrayList(C_LOOPING_BLOCK)
        );
        recipeIndex.addRecipe(recipeBlockFromLooping);

        recipeCraftable = RecipeHelpers.newSimpleRecipe(
                Lists.newArrayList(C_RAW),
                Lists.newArrayList(C_CRAFTABLE)
        );
        recipeIndex.addRecipe(recipeCraftable);
    }

    @Test
    public void testSecondAlternativeIsUsed() throws UnknownCraftingRecipeException, RecursiveCraftingRecipeException {
        newStorage(C_RAW);

        CraftingJob jobMain = calculate(C_PRODUCT);

        assertThat(jobMain.getAmount(), equalTo(1));
        assertThat(jobMain.getRecipe(), equalTo(recipeProduct));

        assertThat(craftingJobDependencyGraph.getCraftingJobs().size(), equalTo(2));
        assertThat(craftingJobDependencyGraph.getDependencies(jobMain).size(), equalTo(1));

        CraftingJob j0 = Iterables.getFirst(craftingJobDependencyGraph.getDependencies(jobMain), null);
        assertThat(j0.getAmount(), equalTo(1));
        assertThat(j0.getRecipe(), equalTo(recipeCraftable));
        assertThat(j0.getIngredientsStorage().getInstances(IngredientComponentStubs.COMPLEX), equalTo(Lists.newArrayList(
                C_RAW
        )));
    }

    @Test(expected = RecursiveCraftingRecipeException.class)
    public void testNoAlternativeCanBeCrafted() throws UnknownCraftingRecipeException, RecursiveCraftingRecipeException {
        // Without the raw item, neither alternative can be made, and the loop is what gets reported
        newStorage();

        calculate(C_PRODUCT);
    }

}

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
import static org.junit.Assert.fail;

/**
 * An item is made from four of a lower item. The lower item can be made back from the item (which leads
 * back to the item itself), and from a raw item (which is not available).
 * When there is not enough of the lower item, that has to be reported as missing,
 * instead of the recursion that was run into while looking for more of it.
 */
public class TestCaseJobCalculationMissingOverRecursion {

    private static final ComplexStack C_ITEM = new ComplexStack(ComplexStack.Group.A, 0, 1, null);
    private static final ComplexStack C_LOWER = new ComplexStack(ComplexStack.Group.A, 1, 1, null);
    private static final ComplexStack C_RAW = new ComplexStack(ComplexStack.Group.A, 2, 1, null);

    private IRecipeDefinition recipeItemFromLower;
    private IRecipeDefinition recipeLowerFromItem;
    private IRecipeDefinition recipeLowerFromRaw;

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

        recipeItemFromLower = RecipeHelpers.newSimpleRecipe(
                Lists.newArrayList(C_LOWER.withAmount(4)),
                Lists.newArrayList(C_ITEM)
        );
        recipeIndex.addRecipe(recipeItemFromLower);

        // Recipes are tried in the order in which they are added: the one that leads back to the item comes first
        recipeLowerFromItem = RecipeHelpers.newSimpleRecipe(
                Lists.newArrayList(C_ITEM),
                Lists.newArrayList(C_LOWER.withAmount(4))
        );
        recipeIndex.addRecipe(recipeLowerFromItem);

        recipeLowerFromRaw = RecipeHelpers.newSimpleRecipe(
                Lists.newArrayList(C_RAW),
                Lists.newArrayList(C_LOWER)
        );
        recipeIndex.addRecipe(recipeLowerFromRaw);
    }

    @Test
    public void testShortageIsReportedAsMissing() throws RecursiveCraftingRecipeException {
        // Two short of what one craft needs
        newStorage(C_LOWER.withAmount(2));

        try {
            calculate(C_ITEM);
            fail("Expected the lower item to be missing");
        } catch (UnknownCraftingRecipeException e) {
            assertThat(e.getIngredient().getPrototype(), equalTo((Object) C_ITEM));
            assertThat(e.getQuantityMissing(), equalTo(1L));
            assertThat(e.getMissingChildRecipes().size(), equalTo(1));

            UnknownCraftingRecipeException lower = e.getMissingChildRecipes().get(0);
            assertThat(((ComplexStack) lower.getIngredient().getPrototype()).withAmount(1), equalTo(C_LOWER));
            assertThat(lower.getQuantityMissing(), equalTo(2L));
            assertThat(lower.getMissingChildRecipes().size(), equalTo(1));

            UnknownCraftingRecipeException raw = lower.getMissingChildRecipes().get(0);
            assertThat(((ComplexStack) raw.getIngredient().getPrototype()).withAmount(1), equalTo(C_RAW));
            assertThat(raw.getQuantityMissing(), equalTo(2L));
        }
    }

    @Test
    public void testRecipeThatCameClosestIsReported() throws RecursiveCraftingRecipeException {
        // A second way to make the item, that is tried last, and for which nothing at all is available
        ComplexStack other = new ComplexStack(ComplexStack.Group.A, 3, 1, null);
        recipeIndex.addRecipe(RecipeHelpers.newSimpleRecipe(
                Lists.newArrayList(other),
                Lists.newArrayList(C_ITEM)
        ));
        newStorage(C_LOWER.withAmount(2));

        try {
            calculate(C_ITEM);
            fail("Expected the lower item to be missing");
        } catch (UnknownCraftingRecipeException e) {
            assertThat(e.getMissingChildRecipes().size(), equalTo(1));
            assertThat(((ComplexStack) e.getMissingChildRecipes().get(0).getIngredient().getPrototype()).withAmount(1), equalTo(C_LOWER));
            assertThat(e.getMissingChildRecipes().get(0).getQuantityMissing(), equalTo(2L));
        }
    }

    @Test
    public void testEnoughInStorageIsCrafted() throws UnknownCraftingRecipeException, RecursiveCraftingRecipeException {
        newStorage(C_LOWER.withAmount(4));

        CraftingJob jobMain = calculate(C_ITEM);

        assertThat(jobMain.getRecipe(), equalTo(recipeItemFromLower));
        assertThat(jobMain.getAmount(), equalTo(1));
    }

    @Test(expected = RecursiveCraftingRecipeException.class)
    public void testOnlyRecursiveRecipesIsStillReportedAsRecursion() throws UnknownCraftingRecipeException, RecursiveCraftingRecipeException {
        // Without the recipe from the raw item, every way to get more of the lower item leads back to the item
        recipeIndex.removeRecipe(recipeLowerFromRaw);
        newStorage(C_LOWER.withAmount(2));

        calculate(C_ITEM);
    }

}

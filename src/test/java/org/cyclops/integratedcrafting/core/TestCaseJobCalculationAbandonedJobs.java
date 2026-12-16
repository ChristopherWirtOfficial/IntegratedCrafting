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
 * An item has two recipes. For the first one, an intermediate item is planned (which has a dependency of
 * its own), before another ingredient turns out to be unavailable. The second recipe is used instead.
 * The jobs that were planned for the first recipe must not stay in the graph, as everything in it is scheduled.
 */
public class TestCaseJobCalculationAbandonedJobs {

    private static final ComplexStack C_PRODUCT = new ComplexStack(ComplexStack.Group.A, 0, 1, null);
    private static final ComplexStack C_INTERMEDIATE = new ComplexStack(ComplexStack.Group.A, 1, 1, null);
    private static final ComplexStack C_SUB_INTERMEDIATE = new ComplexStack(ComplexStack.Group.A, 2, 1, null);
    private static final ComplexStack C_RAW = new ComplexStack(ComplexStack.Group.A, 3, 1, null);
    private static final ComplexStack C_UNAVAILABLE = new ComplexStack(ComplexStack.Group.A, 4, 1, null);
    private static final ComplexStack C_OTHER = new ComplexStack(ComplexStack.Group.A, 5, 1, null);
    private static final ComplexStack C_OTHER_RAW = new ComplexStack(ComplexStack.Group.A, 6, 1, null);

    private IRecipeDefinition recipeWithUnavailable;
    private IRecipeDefinition recipeIntermediate;
    private IRecipeDefinition recipeSubIntermediate;
    private IRecipeDefinition recipeWithOther;
    private IRecipeDefinition recipeOther;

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
                Lists.newArrayList(C_INTERMEDIATE, C_UNAVAILABLE),
                Lists.newArrayList(C_PRODUCT)
        );
        recipeIndex.addRecipe(recipeWithUnavailable);

        recipeIntermediate = RecipeHelpers.newSimpleRecipe(
                Lists.newArrayList(C_SUB_INTERMEDIATE),
                Lists.newArrayList(C_INTERMEDIATE)
        );
        recipeIndex.addRecipe(recipeIntermediate);

        recipeSubIntermediate = RecipeHelpers.newSimpleRecipe(
                Lists.newArrayList(C_RAW),
                Lists.newArrayList(C_SUB_INTERMEDIATE)
        );
        recipeIndex.addRecipe(recipeSubIntermediate);

        recipeWithOther = RecipeHelpers.newSimpleRecipe(
                Lists.newArrayList(C_OTHER),
                Lists.newArrayList(C_PRODUCT)
        );
        recipeIndex.addRecipe(recipeWithOther);

        recipeOther = RecipeHelpers.newSimpleRecipe(
                Lists.newArrayList(C_OTHER_RAW),
                Lists.newArrayList(C_OTHER)
        );
        recipeIndex.addRecipe(recipeOther);
    }

    @Test
    public void testAbandonedJobsAreRemoved() throws UnknownCraftingRecipeException, RecursiveCraftingRecipeException {
        newStorage(C_RAW, C_OTHER);
        Set<Integer> jobIdsBefore = CraftingHelpers.getCraftingJobIds(craftingJobDependencyGraph);

        CraftingJob jobMain = calculate(C_PRODUCT);
        assertThat(jobMain.getRecipe(), equalTo(recipeWithOther));

        // The intermediate and sub-intermediate jobs of the first recipe are left behind by the calculation
        assertThat(craftingJobDependencyGraph.getCraftingJobs().size(), equalTo(2));

        CraftingHelpers.removeAbandonedCraftingJobs(craftingJobDependencyGraph, jobMain, jobIdsBefore);

        assertThat(craftingJobDependencyGraph.getCraftingJobs().size(), equalTo(0));
    }

    @Test
    public void testDependenciesOfTheJobAreKept() throws UnknownCraftingRecipeException, RecursiveCraftingRecipeException {
        newStorage(C_RAW, C_OTHER_RAW);
        Set<Integer> jobIdsBefore = CraftingHelpers.getCraftingJobIds(craftingJobDependencyGraph);

        CraftingJob jobMain = calculate(C_PRODUCT);
        assertThat(jobMain.getRecipe(), equalTo(recipeWithOther));
        assertThat(craftingJobDependencyGraph.getCraftingJobs().size(), equalTo(4));

        CraftingHelpers.removeAbandonedCraftingJobs(craftingJobDependencyGraph, jobMain, jobIdsBefore);

        assertThat(craftingJobDependencyGraph.getCraftingJobs().size(), equalTo(2));
        assertThat(craftingJobDependencyGraph.getCraftingJobs().contains(jobMain), equalTo(true));
        assertThat(craftingJobDependencyGraph.getDependencies(jobMain).size(), equalTo(1));
        CraftingJob j0 = Iterables.getFirst(craftingJobDependencyGraph.getDependencies(jobMain), null);
        assertThat(j0.getRecipe(), equalTo(recipeOther));
        assertThat(craftingJobDependencyGraph.getDependents(j0).size(), equalTo(1));
        assertThat(craftingJobDependencyGraph.hasDependencies(j0), equalTo(false));
    }

    @Test
    public void testJobsThatWereInTheGraphBeforeAreKept() throws UnknownCraftingRecipeException, RecursiveCraftingRecipeException {
        newStorage(C_RAW, C_OTHER);

        // A job of an earlier calculation, with a dependency
        CraftingJob earlier = new CraftingJob(100, 0, recipeOther, 1, new MixedIngredients(Maps.newIdentityHashMap()));
        CraftingJob earlierDependency = new CraftingJob(101, 0, recipeSubIntermediate, 1, new MixedIngredients(Maps.newIdentityHashMap()));
        craftingJobDependencyGraph.addDependency(earlier, earlierDependency);
        Set<Integer> jobIdsBefore = CraftingHelpers.getCraftingJobIds(craftingJobDependencyGraph);

        CraftingJob jobMain = calculate(C_PRODUCT);
        assertThat(craftingJobDependencyGraph.getCraftingJobs().size(), equalTo(4));

        CraftingHelpers.removeAbandonedCraftingJobs(craftingJobDependencyGraph, jobMain, jobIdsBefore);

        assertThat(craftingJobDependencyGraph.getCraftingJobs().size(), equalTo(2));
        assertThat(craftingJobDependencyGraph.getCraftingJobs().contains(earlier), equalTo(true));
        assertThat(craftingJobDependencyGraph.getCraftingJobs().contains(earlierDependency), equalTo(true));
        assertThat(craftingJobDependencyGraph.getDependencies(earlier).size(), equalTo(1));
    }

}

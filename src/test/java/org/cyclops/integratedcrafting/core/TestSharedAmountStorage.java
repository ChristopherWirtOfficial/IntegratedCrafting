package org.cyclops.integratedcrafting.core;

import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import com.google.common.collect.Sets;
import org.cyclops.commoncapabilities.api.capability.recipehandler.IRecipeDefinition;
import org.cyclops.commoncapabilities.api.ingredient.IngredientComponent;
import org.cyclops.commoncapabilities.api.ingredient.MixedIngredients;
import org.cyclops.commoncapabilities.api.ingredient.storage.IIngredientComponentStorage;
import org.cyclops.cyclopscore.ingredient.collection.IngredientCollectionPrototypeMap;
import org.cyclops.integratedcrafting.api.crafting.CraftingJob;
import org.cyclops.integratedcrafting.api.crafting.CraftingJobDependencyGraph;
import org.cyclops.integratedcrafting.api.crafting.RecursiveCraftingRecipeException;
import org.cyclops.integratedcrafting.api.crafting.UnknownCraftingRecipeException;
import org.cyclops.integratedcrafting.ingredient.ComplexStack;
import org.cyclops.integratedcrafting.ingredient.IngredientComponentStubs;
import org.junit.Before;
import org.junit.Test;

import javax.annotation.Nonnull;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

import static org.hamcrest.CoreMatchers.equalTo;
import static org.junit.Assert.assertThat;
import static org.junit.Assert.fail;

/**
 * A compacting drawer holds one amount, and shows it as nuggets, ingots and blocks at the same time.
 * A plan must not count that amount more than once.
 */
public class TestSharedAmountStorage {

    private static final ComplexStack NUGGET = new ComplexStack(ComplexStack.Group.A, 0, 1, null);
    private static final ComplexStack INGOT = new ComplexStack(ComplexStack.Group.A, 1, 1, null);
    private static final ComplexStack BLOCK = new ComplexStack(ComplexStack.Group.A, 2, 1, null);
    private static final ComplexStack PART = new ComplexStack(ComplexStack.Group.B, 0, 1, null);
    private static final ComplexStack RESULT = new ComplexStack(ComplexStack.Group.C, 0, 1, null);

    private static final List<ComplexStack> FORMS = Lists.newArrayList(NUGGET, INGOT, BLOCK);
    private static final long[] SIZES = {1, 9, 81};

    private RecipeIndexDefault recipeIndex;

    @Before
    public void beforeEach() {
        recipeIndex = new RecipeIndexDefault();
    }

    /** Behaves like compacting drawers in a network. */
    private static class Drawers implements IIngredientComponentStorage<ComplexStack, Integer> {
        private final int[] amounts;

        private Drawers(int... amounts) {
            this.amounts = amounts;
        }

        private List<SharedAmountStorage.SharedAmount<ComplexStack>> sharedAmounts() {
            List<SharedAmountStorage.SharedAmount<ComplexStack>> shared = Lists.newArrayList();
            for (int amount : amounts) {
                shared.add(new SharedAmountStorage.SharedAmount<>(amount, FORMS, SIZES));
            }
            return shared;
        }

        @Override
        public IngredientComponent<ComplexStack, Integer> getComponent() {
            return IngredientComponentStubs.COMPLEX;
        }

        @Override
        public Iterator<ComplexStack> iterator() {
            List<ComplexStack> instances = Lists.newArrayList();
            for (int i = 0; i < FORMS.size(); i++) {
                int sum = 0;
                for (int amount : amounts) {
                    sum += amount / (int) SIZES[i];
                }
                if (sum > 0) {
                    instances.add(FORMS.get(i).withAmount(sum));
                }
            }
            return instances.iterator();
        }

        @Override
        public Iterator<ComplexStack> iterator(@Nonnull ComplexStack prototype, Integer matchCondition) {
            return Lists.newArrayList(iterator()).stream()
                    .filter(stack -> getComponent().getMatcher().matches(prototype, stack, matchCondition)).iterator();
        }

        @Override
        public long getMaxQuantity() {
            return Integer.MAX_VALUE;
        }

        @Override
        public ComplexStack insert(@Nonnull ComplexStack ingredient, boolean simulate) {
            return ingredient;
        }

        @Override
        public ComplexStack extract(@Nonnull ComplexStack prototype, Integer matchCondition, boolean simulate) {
            for (int i = 0; i < FORMS.size(); i++) {
                if (getComponent().getMatcher().matches(prototype, FORMS.get(i),
                        matchCondition & ~ComplexStack.Match.AMOUNT)) {
                    int extracted = 0;
                    for (int d = 0; d < amounts.length; d++) {
                        int take = Math.min(prototype.getAmount() - extracted, amounts[d] / (int) SIZES[i]);
                        extracted += take;
                        if (!simulate) {
                            amounts[d] -= take * (int) SIZES[i];
                        }
                    }
                    return extracted == 0 ? getComponent().getMatcher().getEmptyInstance() : FORMS.get(i).withAmount(extracted);
                }
            }
            return getComponent().getMatcher().getEmptyInstance();
        }

        @Override
        public ComplexStack extract(long maxQuantity, boolean simulate) {
            throw new UnsupportedOperationException();
        }
    }

    private static SharedAmountStorage<ComplexStack, Integer> shared(Drawers drawers) {
        return new SharedAmountStorage<>(drawers, drawers::sharedAmounts);
    }

    private static long missing(IIngredientComponentStorage<ComplexStack, Integer> storage, IRecipeDefinition recipe) {
        return CraftingHelpers.getRecipeInputs(component -> storage, recipe, true,
                Maps.newIdentityHashMap(), Maps.newIdentityHashMap(), true, 1).getRight().values().stream()
                .flatMap(missing -> missing.getElements().stream())
                .mapToLong(element -> element.getAlternatives().get(0).getQuantityMissing()).sum();
    }

    private CraftingJob calculate(IIngredientComponentStorage<ComplexStack, Integer> storage, ComplexStack instance)
            throws UnknownCraftingRecipeException, RecursiveCraftingRecipeException {
        int[] id = {0};
        return CraftingHelpers.calculateCraftingJobs(recipeIndex, 0, component -> storage,
                IngredientComponentStubs.COMPLEX, instance, ComplexStack.Match.EXACT, true,
                Maps.newIdentityHashMap(), Maps.newIdentityHashMap(), () -> id[0]++,
                new CraftingJobDependencyGraph(), Sets.newHashSet(), true);
    }

    @Test
    public void testWithoutThisTheAmountIsCountedTwice() {
        IRecipeDefinition recipe = RecipeHelpers.newSimpleRecipe(
                Lists.newArrayList(BLOCK.withAmount(1), INGOT.withAmount(9)), Lists.newArrayList(RESULT));
        assertThat(missing(new Drawers(81), recipe), equalTo(0L));
        assertThat(missing(shared(new Drawers(81)), recipe), equalTo(9L));
    }

    @Test
    public void testBothDirections() {
        IRecipeDefinition largeFirst = RecipeHelpers.newSimpleRecipe(
                Lists.newArrayList(BLOCK.withAmount(1), INGOT.withAmount(5)), Lists.newArrayList(RESULT));
        IRecipeDefinition smallFirst = RecipeHelpers.newSimpleRecipe(
                Lists.newArrayList(INGOT.withAmount(5), BLOCK.withAmount(1)), Lists.newArrayList(RESULT));
        assertThat(missing(shared(new Drawers(81 + 45)), largeFirst), equalTo(0L));
        assertThat(missing(shared(new Drawers(81 + 45)), smallFirst), equalTo(0L));
        assertThat(missing(shared(new Drawers(81 + 44)), largeFirst), equalTo(1L));
        assertThat(missing(shared(new Drawers(81 + 44)), smallFirst), equalTo(1L));
    }

    @Test
    public void testIteratorShowsWhatIsLeft() {
        IngredientCollectionPrototypeMap<ComplexStack, Integer> reserved =
                new IngredientCollectionPrototypeMap<>(IngredientComponentStubs.COMPLEX, true);
        SharedAmountStorage<ComplexStack, Integer> storage = shared(new Drawers(200)).withReserved(reserved);
        assertThat(Lists.newArrayList(storage.iterator()),
                equalTo(Lists.newArrayList(NUGGET.withAmount(200), INGOT.withAmount(22), BLOCK.withAmount(2))));
        reserved.add(BLOCK.withAmount(2));
        // The reserved form itself is not lowered, as the planner keeps track of that
        assertThat(Lists.newArrayList(storage.iterator()),
                equalTo(Lists.newArrayList(NUGGET.withAmount(38), INGOT.withAmount(4), BLOCK.withAmount(2))));
        reserved.remove(BLOCK.withAmount(2));
        assertThat(Lists.newArrayList(storage.iterator()).get(0), equalTo(NUGGET.withAmount(200)));
    }

    @Test
    public void testSurplusDoesNotCountAsTaken() {
        IngredientCollectionPrototypeMap<ComplexStack, Integer> reserved =
                new IngredientCollectionPrototypeMap<>(IngredientComponentStubs.COMPLEX, true);
        reserved.remove(BLOCK.withAmount(2));
        SharedAmountStorage<ComplexStack, Integer> storage = shared(new Drawers(200)).withReserved(reserved);
        assertThat(storage.extract(INGOT.withAmount(22), ComplexStack.Match.EXACT, true), equalTo(INGOT.withAmount(22)));
    }

    /**
     * Blocks can also be crafted from ingots. Once all blocks are taken, the ingots that they were shown as
     * are gone as well, so no further blocks can be crafted from those.
     */
    @Test
    public void testNoBlocksFromIngotsThatWereTakenAsBlocks() throws Exception {
        recipeIndex.addRecipe(RecipeHelpers.newSimpleRecipe(Lists.newArrayList(BLOCK.withAmount(5)), Lists.newArrayList(RESULT)));
        recipeIndex.addRecipe(RecipeHelpers.newSimpleRecipe(Lists.newArrayList(INGOT.withAmount(9)), Lists.newArrayList(BLOCK)));

        // Without knowing about the shared amount, a fifth block is planned out of ingots that are not there
        assertThat(calculate(new Drawers(4 * 81 + 80), RESULT).getDependencyCraftingJobs().size(), equalTo(1));
        try {
            calculate(shared(new Drawers(4 * 81 + 80)), RESULT);
            fail("There is not enough for five blocks");
        } catch (UnknownCraftingRecipeException e) {
            // This is what should happen
        }
        assertThat(calculate(shared(new Drawers(5 * 81)), RESULT).getDependencyCraftingJobs().size(), equalTo(0));
    }

    /** The amount is also shared between the steps of a plan, not only between the inputs of one recipe. */
    @Test
    public void testAcrossSubCrafts() throws Exception {
        recipeIndex.addRecipe(RecipeHelpers.newSimpleRecipe(
                Lists.newArrayList(BLOCK.withAmount(1), PART.withAmount(2)), Lists.newArrayList(RESULT)));
        recipeIndex.addRecipe(RecipeHelpers.newSimpleRecipe(Lists.newArrayList(INGOT.withAmount(3)), Lists.newArrayList(PART)));

        assertThat(calculate(shared(new Drawers(81 + 54)), RESULT).getDependencyCraftingJobs().size(), equalTo(1));
        assertThat(calculate(new Drawers(81), RESULT).getDependencyCraftingJobs().size(), equalTo(1));
        try {
            calculate(shared(new Drawers(81 + 53)), RESULT);
            fail("There is not enough for the parts");
        } catch (UnknownCraftingRecipeException e) {
            // This is what should happen
        }
    }

    @Test
    public void testWaitingJobDoesNotTakeWhatItCanNotUse() {
        IRecipeDefinition recipe = RecipeHelpers.newSimpleRecipe(
                Lists.newArrayList(BLOCK.withAmount(1), INGOT.withAmount(9)), Lists.newArrayList(RESULT));
        CraftingJobHandler handler = new TestCraftingJobHandler.TickingCraftingJobHandler();
        CraftingJob job = new CraftingJob(1, 0, recipe, 2, new MixedIngredients(Maps.newIdentityHashMap()));
        handler.fillCraftingJobBufferFromStorage(job, component -> new Drawers(0));

        Drawers drawers = new Drawers(161);
        assertThat(CraftingHelpers.collectMissingIngredientsFromStorage(job, component -> shared(drawers)), equalTo(false));
        assertThat(drawers.amounts[0], equalTo(161));
        drawers.amounts[0] = 162 + 100;
        assertThat(CraftingHelpers.collectMissingIngredientsFromStorage(job, component -> shared(drawers)), equalTo(true));
        assertThat(drawers.amounts[0], equalTo(100));
        assertThat(CraftingHelpers.getRecipeInputs(CraftingHelpers.getCraftingJobBufferStorageGetter(job), recipe, true,
                Maps.newIdentityHashMap(), Maps.newIdentityHashMap(), true, 1).getRight().isEmpty(), equalTo(true));
    }

    /** What is planned can really be taken, and what can be taken is planned. */
    @Test
    public void testPlanAgreesWithTakingForReal() {
        Random random = new Random(42);
        int enough = 0;
        int tooMuch = 0;
        for (int run = 0; run < 20000; run++) {
            int[] amounts = random.nextBoolean() ? new int[]{random.nextInt(600)} : new int[]{random.nextInt(300), random.nextInt(300)};
            List<ComplexStack> inputs = Lists.newArrayList();
            for (int i = 0, count = 1 + random.nextInt(5); i < count; i++) {
                int form = random.nextInt(3);
                inputs.add(FORMS.get(form).withAmount(1 + random.nextInt(new int[]{200, 20, 3}[form])));
            }
            IRecipeDefinition recipe = RecipeHelpers.newSimpleRecipe(inputs, Lists.newArrayList(RESULT));
            boolean planned = missing(shared(new Drawers(amounts)), recipe) == 0;

            Drawers real = new Drawers(amounts.clone());
            boolean taken = true;
            for (ComplexStack input : inputs) {
                ComplexStack extracted = real.extract(input, ComplexStack.Match.EXACT, false);
                taken &= extracted != null && extracted.getAmount() == input.getAmount();
            }
            if (amounts.length == 1) {
                assertThat("run " + run + ": " + inputs, planned, equalTo(taken));
            } else if (planned && !taken) {
                // With several drawers the order of taking decides which remainders are left, by less than one block each
                int needed = inputs.stream().mapToInt(input -> input.getAmount() * (int) SIZES[FORMS.indexOf(input.withAmount(1))]).sum();
                assertThat("run " + run + ": " + inputs, needed > amounts[0] + amounts[1] - 2 * 81, equalTo(true));
            }
            if (taken) enough++; else tooMuch++;
        }
        assertThat(enough > 2000 && tooMuch > 2000, equalTo(true));
    }
}

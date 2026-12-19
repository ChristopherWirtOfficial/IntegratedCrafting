package org.cyclops.integratedcrafting.core;

import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import org.cyclops.commoncapabilities.api.capability.recipehandler.IPrototypedIngredientAlternatives;
import org.cyclops.commoncapabilities.api.capability.recipehandler.IRecipeDefinition;
import org.cyclops.commoncapabilities.api.capability.recipehandler.PrototypedIngredientAlternativesList;
import org.cyclops.commoncapabilities.api.capability.recipehandler.RecipeDefinition;
import org.cyclops.commoncapabilities.api.ingredient.IngredientComponent;
import org.cyclops.commoncapabilities.api.ingredient.MixedIngredients;
import org.cyclops.commoncapabilities.api.ingredient.PrototypedIngredient;
import org.cyclops.commoncapabilities.api.ingredient.storage.IIngredientComponentStorage;
import org.cyclops.cyclopscore.ingredient.collection.IngredientCollectionPrototypeMap;
import org.cyclops.cyclopscore.ingredient.storage.IngredientComponentStorageCollectionWrapper;
import org.cyclops.integratedcrafting.api.crafting.CraftingJob;
import org.cyclops.integratedcrafting.ingredient.ComplexStack;
import org.cyclops.integratedcrafting.ingredient.IngredientComponentStubs;
import org.junit.Before;
import org.junit.Test;

import java.util.List;
import java.util.Map;

import static org.hamcrest.CoreMatchers.equalTo;
import static org.junit.Assert.assertThat;

/**
 * A job that was scheduled while storage was short must be able to take the rest later.
 * The recipe takes 2 A (with any tag) and 1 B.
 */
public class TestCollectMissingIngredients {

    private static final int LOOSE = ComplexStack.Match.GROUP | ComplexStack.Match.META;

    private IIngredientComponentStorage<ComplexStack, Integer> storage;
    private CraftingJobHandler handler;

    @Before
    public void beforeEach() {
        this.storage = new IngredientComponentStorageCollectionWrapper<>(
                new IngredientCollectionPrototypeMap<>(IngredientComponentStubs.COMPLEX));
        this.handler = new TestCraftingJobHandler.TickingCraftingJobHandler();
    }

    private static ComplexStack a(int amount) {
        return new ComplexStack(ComplexStack.Group.A, 0, amount, null);
    }

    private static ComplexStack aTagged(int amount) {
        return new ComplexStack(ComplexStack.Group.A, 0, amount, ComplexStack.Tag.A);
    }

    private static ComplexStack b(int amount) {
        return new ComplexStack(ComplexStack.Group.B, 0, amount, null);
    }

    private static IRecipeDefinition recipe() {
        List<IPrototypedIngredientAlternatives<?, ?>> inputs = Lists.newArrayList();
        inputs.add(new PrototypedIngredientAlternativesList<>(Lists.newArrayList(
                new PrototypedIngredient<>(IngredientComponentStubs.COMPLEX, a(1), LOOSE))));
        inputs.add(new PrototypedIngredientAlternativesList<>(Lists.newArrayList(
                new PrototypedIngredient<>(IngredientComponentStubs.COMPLEX, a(1), LOOSE))));
        inputs.add(new PrototypedIngredientAlternativesList<>(Lists.newArrayList(
                new PrototypedIngredient<>(IngredientComponentStubs.COMPLEX, b(1), ComplexStack.Match.EXACT))));
        Map<IngredientComponent<?, ?>, List<IPrototypedIngredientAlternatives<?, ?>>> in = Maps.newIdentityHashMap();
        in.put(IngredientComponentStubs.COMPLEX, inputs);
        Map<IngredientComponent<?, ?>, List<?>> out = Maps.newIdentityHashMap();
        out.put(IngredientComponentStubs.COMPLEX, Lists.newArrayList(new ComplexStack(ComplexStack.Group.C, 0, 1, null)));
        return new RecipeDefinition(in, new MixedIngredients(out));
    }

    /** Schedules a job the way the network does: it takes what storage has at that moment. */
    private CraftingJob schedule(int amount) {
        CraftingJob job = new CraftingJob(1, 0, recipe(), amount, new MixedIngredients(Maps.newIdentityHashMap()));
        handler.fillCraftingJobBufferFromStorage(job, component -> storage);
        return job;
    }

    private boolean collect(CraftingJob job) {
        return CraftingHelpers.collectMissingIngredientsFromStorage(job, component -> storage);
    }

    private static boolean canCraft(CraftingJob job, int amount) {
        return CraftingHelpers.getRecipeInputs(CraftingHelpers.getCraftingJobBufferStorageGetter(job), job.getRecipe(), true,
                Maps.newIdentityHashMap(), Maps.newIdentityHashMap(), true, amount).getRight().isEmpty();
    }

    private long stored(ComplexStack.Group group) {
        return Lists.newArrayList(storage.iterator()).stream()
                .filter(stack -> stack.getGroup() == group).mapToLong(ComplexStack::getAmount).sum();
    }

    private static long held(CraftingJob job, ComplexStack.Group group) {
        return job.getIngredientsStorageBuffer().getInstances(IngredientComponentStubs.COMPLEX).stream()
                .filter(stack -> stack != null && stack.getGroup() == group).mapToLong(ComplexStack::getAmount).sum();
    }

    @Test
    public void testEmptyStorageThenStockArrives() {
        CraftingJob job = schedule(4);
        assertThat(collect(job), equalTo(false));
        storage.insert(a(146), false);
        storage.insert(b(10), false);
        assertThat(collect(job), equalTo(true));

        // Exactly what the whole job needs, and no more
        assertThat(canCraft(job, 4), equalTo(true));
        assertThat(held(job, ComplexStack.Group.A), equalTo(8L));
        assertThat(held(job, ComplexStack.Group.B), equalTo(4L));
        assertThat(stored(ComplexStack.Group.A), equalTo(138L));
        assertThat(stored(ComplexStack.Group.B), equalTo(6L));
        assertThat(job.getLastMissingIngredients().isEmpty(), equalTo(true));

        assertThat(collect(job), equalTo(false));
        assertThat(stored(ComplexStack.Group.A), equalTo(138L));
    }

    @Test
    public void testOnlyTakesWhatIsMissing() {
        storage.insert(a(5), false);
        CraftingJob job = schedule(4);
        assertThat(held(job, ComplexStack.Group.A), equalTo(5L));
        storage.insert(a(50), false);
        storage.insert(b(50), false);
        assertThat(collect(job), equalTo(true));
        assertThat(held(job, ComplexStack.Group.A), equalTo(8L));
        assertThat(held(job, ComplexStack.Group.B), equalTo(4L));
    }

    @Test
    public void testTakesNothingIfItCouldStillNotStart() {
        CraftingJob job = schedule(4);
        storage.insert(a(50), false);
        assertThat(collect(job), equalTo(false));
        assertThat(stored(ComplexStack.Group.A), equalTo(50L));
    }

    @Test
    public void testTakesForAPartOfTheAmount() {
        CraftingJob job = schedule(8);
        storage.insert(a(50), false);
        storage.insert(b(5), false);
        assertThat(collect(job), equalTo(true));
        assertThat(canCraft(job, 4), equalTo(true));
        assertThat(held(job, ComplexStack.Group.A), equalTo(8L));
        assertThat(held(job, ComplexStack.Group.B), equalTo(4L));
        // What is still missing for the whole job remains known
        assertThat(job.getMissingIngredientQuantity(IngredientComponentStubs.COMPLEX, b(1)), equalTo(4L));
    }

    @Test
    public void testInstancesThatDiffer() {
        CraftingJob job = schedule(1);
        storage.insert(a(1), false);
        storage.insert(aTagged(1), false);
        storage.insert(b(1), false);
        assertThat(collect(job), equalTo(true));
        assertThat(canCraft(job, 1), equalTo(true));
        assertThat(stored(ComplexStack.Group.A), equalTo(0L));
    }

    @Test
    public void testTwoJobsShareTheStock() {
        CraftingJob job1 = schedule(2);
        CraftingJob job2 = schedule(2);
        storage.insert(a(6), false);
        storage.insert(b(3), false);
        assertThat(collect(job1), equalTo(true));
        assertThat(collect(job2), equalTo(true));
        assertThat(canCraft(job1, 2), equalTo(true));
        assertThat(canCraft(job2, 1), equalTo(true));
        assertThat(stored(ComplexStack.Group.A), equalTo(0L));
        assertThat(stored(ComplexStack.Group.B), equalTo(0L));
    }
}

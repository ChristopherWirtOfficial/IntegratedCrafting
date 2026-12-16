package org.cyclops.integratedcrafting.core;

import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import org.apache.commons.lang3.tuple.Pair;
import org.cyclops.commoncapabilities.api.capability.recipehandler.IPrototypedIngredientAlternatives;
import org.cyclops.commoncapabilities.api.capability.recipehandler.IRecipeDefinition;
import org.cyclops.commoncapabilities.api.capability.recipehandler.PrototypedIngredientAlternativesList;
import org.cyclops.commoncapabilities.api.capability.recipehandler.RecipeDefinition;
import org.cyclops.commoncapabilities.api.ingredient.IngredientComponent;
import org.cyclops.commoncapabilities.api.ingredient.MixedIngredients;
import org.cyclops.commoncapabilities.api.ingredient.PrototypedIngredient;
import org.cyclops.commoncapabilities.api.ingredient.storage.IIngredientComponentStorage;
import org.cyclops.cyclopscore.ingredient.collection.IngredientCollectionPrototypeMap;
import org.cyclops.cyclopscore.ingredient.collection.IngredientHashSet;
import org.cyclops.cyclopscore.ingredient.collection.IngredientList;
import org.cyclops.cyclopscore.ingredient.storage.IngredientComponentStorageCollectionWrapper;
import org.cyclops.cyclopscore.ingredient.storage.IngredientComponentStorageSlottedCollectionWrapper;
import org.cyclops.integratedcrafting.ingredient.ComplexStack;
import org.cyclops.integratedcrafting.ingredient.IngredientComponentStubs;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.hamcrest.CoreMatchers.equalTo;
import static org.junit.Assert.assertThat;

/**
 * A recipe takes the same ingredient in several of its inputs, and matches it loosely (here: without its tag).
 * What is available are instances that all match, but differ from each other (here: in their tag).
 * Looking whether the inputs are available must give the same answer as taking them.
 */
public class TestCraftingHelpersMixedInstances {

    private static final int LOOSE = ComplexStack.Match.GROUP | ComplexStack.Match.META;

    private static ComplexStack plain(int amount) {
        return new ComplexStack(ComplexStack.Group.A, 0, amount, null);
    }

    private static ComplexStack written(int amount) {
        return new ComplexStack(ComplexStack.Group.A, 0, amount, ComplexStack.Tag.A);
    }

    private static ComplexStack other(int amount) {
        return new ComplexStack(ComplexStack.Group.B, 0, amount, null);
    }

    /**
     * A recipe with the given number of inputs that each take one loosely matched instance, and one other input.
     */
    private static IRecipeDefinition recipe(int looseInputs) {
        List<IPrototypedIngredientAlternatives<?, ?>> inputs = Lists.newArrayList();
        for (int i = 0; i < looseInputs; i++) {
            inputs.add(new PrototypedIngredientAlternativesList<>(Lists.newArrayList(
                    new PrototypedIngredient<>(IngredientComponentStubs.COMPLEX, plain(1), LOOSE))));
            if (i == 0) {
                inputs.add(new PrototypedIngredientAlternativesList<>(Lists.newArrayList(
                        new PrototypedIngredient<>(IngredientComponentStubs.COMPLEX, other(1), ComplexStack.Match.EXACT))));
            }
        }
        Map<IngredientComponent<?, ?>, List<IPrototypedIngredientAlternatives<?, ?>>> in = Maps.newIdentityHashMap();
        in.put(IngredientComponentStubs.COMPLEX, inputs);
        Map<IngredientComponent<?, ?>, List<?>> out = Maps.newIdentityHashMap();
        out.put(IngredientComponentStubs.COMPLEX, Lists.newArrayList(new ComplexStack(ComplexStack.Group.C, 0, 1, null)));
        return new RecipeDefinition(in, new MixedIngredients(out));
    }

    /**
     * A storage as a network offers it.
     */
    private static IIngredientComponentStorage<ComplexStack, Integer> storage(ComplexStack... stock) {
        IngredientComponentStorageCollectionWrapper<ComplexStack, Integer> storage = new IngredientComponentStorageCollectionWrapper<>(
                new IngredientCollectionPrototypeMap<>(IngredientComponentStubs.COMPLEX));
        for (ComplexStack stack : stock) {
            storage.insert(stack, false);
        }
        return storage;
    }

    /**
     * A storage as the buffer of a crafting job is offered, see CraftingHelpers#getCraftingJobBufferStorageGetter.
     */
    private static IIngredientComponentStorage<ComplexStack, Integer> buffer(ComplexStack... stock) {
        return new IngredientComponentStorageSlottedCollectionWrapper<>(
                new IngredientList<>(IngredientComponentStubs.COMPLEX, Lists.newArrayList(Arrays.asList(stock))),
                Integer.MAX_VALUE, Integer.MAX_VALUE);
    }

    private static long missing(IIngredientComponentStorage<ComplexStack, Integer> storage, IRecipeDefinition recipe,
                                boolean simulate, long recipeOutputQuantity) {
        Pair<List<ComplexStack>, MissingIngredients<ComplexStack, Integer>> inputs = CraftingHelpers.getIngredientRecipeInputs(
                storage, IngredientComponentStubs.COMPLEX, recipe, simulate,
                new IngredientCollectionPrototypeMap<>(IngredientComponentStubs.COMPLEX, true),
                new IngredientHashSet<>(IngredientComponentStubs.COMPLEX), true, recipeOutputQuantity);
        return inputs.getRight().getElements().stream()
                .mapToLong(element -> element.getAlternatives().get(0).getQuantityMissing())
                .sum();
    }

    @Test
    public void testBufferWithTwoDifferentInstances() {
        // What a job holds once the instance that it had to wait for has arrived
        assertThat(missing(buffer(written(1), other(1), plain(1)), recipe(2), true, 1), equalTo(0L));
        assertThat(missing(buffer(written(1), other(1), plain(1)), recipe(2), false, 1), equalTo(0L));
    }

    @Test
    public void testStorageWithTwoDifferentInstances() {
        assertThat(missing(storage(written(1), other(1), plain(1)), recipe(2), true, 1), equalTo(0L));
        assertThat(missing(storage(written(1), other(1), plain(1)), recipe(2), false, 1), equalTo(0L));
    }

    @Test
    public void testThreeInputsOverTwoInstances() {
        assertThat(missing(buffer(written(1), other(1), plain(2)), recipe(3), true, 1), equalTo(0L));
        assertThat(missing(buffer(plain(2), other(1), written(1)), recipe(3), true, 1), equalTo(0L));
        assertThat(missing(storage(written(2), other(1), plain(1)), recipe(3), true, 1), equalTo(0L));
    }

    @Test
    public void testWhatIsNotThereIsStillMissing() {
        assertThat(missing(buffer(written(1), other(1)), recipe(2), true, 1), equalTo(1L));
        assertThat(missing(buffer(written(1), other(1), plain(1)), recipe(3), true, 1), equalTo(1L));
        assertThat(missing(storage(written(1), other(1), plain(1)), recipe(3), true, 1), equalTo(1L));
        assertThat(missing(buffer(other(1)), recipe(2), true, 1), equalTo(2L));
        assertThat(missing(buffer(written(1), plain(1)), recipe(2), true, 1), equalTo(1L));
    }

    @Test
    public void testSameInstancesAreUnaffected() {
        assertThat(missing(buffer(plain(2), other(1)), recipe(2), true, 1), equalTo(0L));
        assertThat(missing(storage(plain(2), other(1)), recipe(2), true, 1), equalTo(0L));
        assertThat(missing(storage(plain(1), other(1)), recipe(2), true, 1), equalTo(1L));
    }

    @Test
    public void testLookingAgreesWithTaking() {
        // For several crafts at once, each input takes its whole quantity from one instance.
        // Whatever that comes to, looking must not promise more than taking gives.
        ComplexStack[][] stocks = {
                {written(1), other(2), plain(3)},
                {plain(3), other(2), written(1)},
                {written(2), other(2), plain(2)},
                {written(4), other(2)},
                {written(1), other(2), plain(1)},
                {written(3), other(2), plain(1)},
        };
        for (ComplexStack[] stock : stocks) {
            for (int inputs = 2; inputs <= 3; inputs++) {
                long looking = missing(buffer(stock.clone()), recipe(inputs), true, 2);
                long taking = missing(buffer(stock.clone()), recipe(inputs), false, 2);
                assertThat(Arrays.toString(stock) + " with " + inputs + " inputs", looking >= taking, equalTo(true));
            }
        }
    }
}

package org.cyclops.integratedcrafting.core;

import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import org.cyclops.commoncapabilities.api.ingredient.IngredientComponent;
import org.cyclops.commoncapabilities.api.ingredient.MixedIngredients;
import org.cyclops.commoncapabilities.api.ingredient.PrototypedIngredient;
import org.cyclops.integratedcrafting.api.crafting.CraftingJob;
import org.cyclops.integratedcrafting.ingredient.ComplexStack;
import org.cyclops.integratedcrafting.ingredient.IngredientComponentStubs;
import org.junit.Test;

import java.util.List;
import java.util.Map;

import static org.hamcrest.CoreMatchers.equalTo;
import static org.junit.Assert.assertThat;

/**
 * A job's last missing ingredients are working state: they say what still has to be delivered to its buffer,
 * and the job takes out of them whatever arrives, in place.
 * So they can not be the missing ingredients that a crafting handler found in its start check and still loops
 * over: handing those to a job broke that loop, and with it the server tick, for a job that misses a reusable
 * input which is then found in storage.
 */
public class TestCraftingJobLastMissingIngredients {

    private static final ComplexStack TOOL = new ComplexStack(ComplexStack.Group.A, 0, 1, null);
    private static final ComplexStack OTHER = new ComplexStack(ComplexStack.Group.B, 0, 1, null);
    private static final ComplexStack THIRD = new ComplexStack(ComplexStack.Group.C, 0, 1, null);

    private static MissingIngredients.Element<ComplexStack, Integer> element(ComplexStack stack, long quantity, boolean reusable) {
        return new MissingIngredients.Element<>(Lists.newArrayList(new MissingIngredients.PrototypedWithRequested<>(
                new PrototypedIngredient<>(IngredientComponentStubs.COMPLEX, stack, ComplexStack.Match.EXACT), quantity)), reusable);
    }

    private static Map<IngredientComponent<?, ?>, MissingIngredients<?, ?>> missing() {
        Map<IngredientComponent<?, ?>, MissingIngredients<?, ?>> missing = Maps.newIdentityHashMap();
        missing.put(IngredientComponentStubs.COMPLEX, new MissingIngredients<>(Lists.newArrayList(
                element(TOOL, 1, true), element(OTHER, 2, false), element(THIRD, 3, false))));
        return missing;
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    public void testArrivingInstanceIsTakenOutInPlace() {
        Map<IngredientComponent<?, ?>, MissingIngredients<?, ?>> missing = missing();
        CraftingJob job = new CraftingJob(1, 0, null, 1, new MixedIngredients(Maps.newIdentityHashMap()));
        job.setLastMissingIngredients(missing);

        assertThat(job.getMissingIngredientQuantity(IngredientComponentStubs.COMPLEX, TOOL), equalTo(1L));
        job.addToIngredientsStorageBuffer((IngredientComponent) IngredientComponentStubs.COMPLEX, TOOL);

        assertThat(job.getMissingIngredientQuantity(IngredientComponentStubs.COMPLEX, TOOL), equalTo(0L));
        // The very list that was handed to the job has changed
        List<? extends MissingIngredients.Element<?, ?>> elements = missing.get(IngredientComponentStubs.COMPLEX).getElements();
        assertThat(elements.size(), equalTo(2));
    }

    @Test(expected = java.util.ConcurrentModificationException.class)
    @SuppressWarnings({"rawtypes", "unchecked"})
    public void testSharedWithALoopOverThemTheLoopBreaks() {
        // What the handler's start check did while it shared its missing ingredients with the job
        Map<IngredientComponent<?, ?>, MissingIngredients<?, ?>> found = missing();
        CraftingJob job = new CraftingJob(1, 0, null, 1, new MixedIngredients(Maps.newIdentityHashMap()));
        job.setLastMissingIngredients(found);

        for (MissingIngredients.Element<?, ?> element : found.get(IngredientComponentStubs.COMPLEX).getElements()) {
            if (element.isInputReusable()) {
                // The reusable input was found in storage, and goes into the job's buffer
                job.addToIngredientsStorageBuffer((IngredientComponent) IngredientComponentStubs.COMPLEX, TOOL);
            }
        }
    }
}

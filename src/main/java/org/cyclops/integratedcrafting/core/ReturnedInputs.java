package org.cyclops.integratedcrafting.core;

import net.minecraft.world.item.ItemStack;
import org.cyclops.commoncapabilities.api.capability.recipehandler.IPrototypedIngredientAlternatives;
import org.cyclops.commoncapabilities.api.ingredient.IPrototypedIngredient;

import java.util.Collection;
import java.util.List;

/**
 * Tells which recipe inputs are handed back by the craft, so that they do not count as used up.
 */
public final class ReturnedInputs {

    private ReturnedInputs() {
    }

    /**
     * @param inputs The inputs of a recipe for one ingredient component.
     * @param inputIndex The index of an input.
     * @return If every item that can go in that input leaves itself behind when crafted with.
     */
    public static boolean comesBack(List<? extends IPrototypedIngredientAlternatives<?, ?>> inputs, int inputIndex) {
        if (inputIndex < 0 || inputIndex >= inputs.size()) {
            return false;
        }
        Collection<? extends IPrototypedIngredient<?, ?>> alternatives = inputs.get(inputIndex).getAlternatives();
        if (alternatives.isEmpty()) {
            return false;
        }
        for (IPrototypedIngredient<?, ?> alternative : alternatives) {
            if (!(alternative.getPrototype() instanceof ItemStack) || !comesBack((ItemStack) alternative.getPrototype())) {
                return false;
            }
        }
        return true;
    }

    /**
     * @param stack An item.
     * @return If crafting with this item leaves the same kind of item behind.
     */
    public static boolean comesBack(ItemStack stack) {
        if (stack.isEmpty() || !stack.hasCraftingRemainingItem()) {
            return false;
        }
        ItemStack remainder = stack.getCraftingRemainingItem();
        return !remainder.isEmpty() && remainder.getItem() == stack.getItem();
    }
}

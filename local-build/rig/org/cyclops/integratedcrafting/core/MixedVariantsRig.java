package org.cyclops.integratedcrafting.core;

import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.apache.commons.lang3.tuple.Pair;
import org.cyclops.commoncapabilities.api.capability.itemhandler.ItemMatch;
import org.cyclops.commoncapabilities.api.capability.recipehandler.IPrototypedIngredientAlternatives;
import org.cyclops.commoncapabilities.api.capability.recipehandler.IRecipeDefinition;
import org.cyclops.commoncapabilities.api.capability.recipehandler.PrototypedIngredientAlternativesList;
import org.cyclops.commoncapabilities.api.capability.recipehandler.RecipeDefinition;
import org.cyclops.commoncapabilities.api.ingredient.IngredientComponent;
import org.cyclops.commoncapabilities.api.ingredient.MixedIngredients;
import org.cyclops.commoncapabilities.api.ingredient.PrototypedIngredient;
import org.cyclops.commoncapabilities.api.ingredient.storage.IIngredientComponentStorage;
import org.cyclops.cyclopscore.ingredient.collection.IngredientCollectionPrototypeMap;
import org.cyclops.cyclopscore.ingredient.collection.IngredientList;
import org.cyclops.cyclopscore.ingredient.storage.IngredientComponentStorageCollectionWrapper;
import org.cyclops.cyclopscore.ingredient.storage.IngredientComponentStorageSlottedCollectionWrapper;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * A recipe that takes the same item in two of its inputs, matched on the item alone as recipes read from a
 * crafting table are, while what is available are two stacks of that item with different data (here: a named
 * sheet of paper and a plain one; in the game: a written variable card and a blank one).
 * Checks, on real item stacks outside the game, whether the inputs are found when only looking (as is done
 * before a job is started) and when taking them for real.
 * Whichever planner classes are first on the classpath are the ones tested.
 */
public class MixedVariantsRig {

    static IngredientComponent<ItemStack, Integer> ITEMS;

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void main(String[] args) throws Exception {
        Field uf = Unsafe.class.getDeclaredField("theUnsafe");
        uf.setAccessible(true);
        Unsafe u = (Unsafe) uf.get(null);
        Class<?> modListClass = Class.forName("net.neoforged.fml.loading.LoadingModList");
        Object modList = u.allocateInstance(modListClass);
        for (Field f : modListClass.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) {
                if (f.getType() == modListClass) u.putObject(u.staticFieldBase(f), u.staticFieldOffset(f), modList);
            } else if (f.getType() == List.class) {
                u.putObject(modList, u.objectFieldOffset(f), new ArrayList<>());
            } else if (f.getType() == Map.class) {
                u.putObject(modList, u.objectFieldOffset(f), new HashMap<>());
            }
        }
        net.minecraft.SharedConstants.tryDetectVersion();

        try {
            net.minecraft.server.Bootstrap.bootStrap();
        } catch (Throwable t) {
            // Outside the game the language file is missing, which fails a late self-check; the registries are ready by then.
        }

        // Add a variable card the way a mod's item is added: open the item registry again, register, and close it
        net.minecraft.core.MappedRegistry<net.minecraft.world.item.Item> items = (net.minecraft.core.MappedRegistry<net.minecraft.world.item.Item>) BuiltInRegistries.ITEM;
        boolean reopened = false;
        for (Class<?> c = items.getClass(); c != null && !reopened; c = c.getSuperclass()) {
            for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
                if (m.getName().equals("unfreeze") && m.getParameterCount() <= 1) {
                    m.setAccessible(true);
                    if (m.getParameterCount() == 0) {
                        m.invoke(items);
                    } else {
                        m.invoke(items, true);
                    }
                    reopened = true;
                    break;
                }
            }
        }
        if (!reopened) throw new IllegalStateException("could not reopen the item registry");
        net.minecraft.world.item.Item variable = new org.cyclops.integrateddynamics.item.ItemVariable(new net.minecraft.world.item.Item.Properties());
        Registry.register(BuiltInRegistries.ITEM, ResourceLocation.parse("rig:variable"), variable);
        items.freeze();

        // In the game, Common Capabilities sets these up when it loads
        net.minecraft.core.MappedRegistry<IngredientComponent<?, ?>> registry = new net.minecraft.core.MappedRegistry<>(
                net.minecraft.resources.ResourceKey.createRegistryKey(ResourceLocation.parse("commoncapabilities:ingredientcomponents")),
                com.mojang.serialization.Lifecycle.stable());
        IngredientComponent.REGISTRY = registry;
        IngredientComponent.ITEMSTACK = org.cyclops.commoncapabilities.IngredientComponents.ITEMSTACK;
        Registry.register(registry, ResourceLocation.parse("minecraft:itemstack"), IngredientComponent.ITEMSTACK);
        ItemMatch.DATA_COMPARATOR = new org.cyclops.commoncapabilities.ingredient.DataComparator(new HashSet<>());
        // ... and Cyclops Core offers its helpers through its mod instance
        org.cyclops.cyclopscore.helper.IBaseHelpers baseHelpers = new org.cyclops.cyclopscore.helper.BaseHelpersCommon();
        org.cyclops.cyclopscore.helper.IItemStackHelpers itemStackHelpers = new org.cyclops.cyclopscore.helper.ItemStackHelpersNeoForge();
        Object modHelpers = java.lang.reflect.Proxy.newProxyInstance(MixedVariantsRig.class.getClassLoader(),
                new Class<?>[]{org.cyclops.cyclopscore.helper.IModHelpers.class}, (proxy, method, a) -> {
                    if (method.getName().equals("getBaseHelpers")) return baseHelpers;
                    if (method.getName().equals("getItemStackHelpers")) return itemStackHelpers;
                    throw new UnsupportedOperationException(method.getName());
                });
        org.cyclops.cyclopscore.helper.CyclopsCoreInstance.MOD = (org.cyclops.cyclopscore.init.IModBase) java.lang.reflect.Proxy.newProxyInstance(
                MixedVariantsRig.class.getClassLoader(), new Class<?>[]{org.cyclops.cyclopscore.init.IModBase.class}, (proxy, method, a) -> {
                    if (method.getName().equals("getModHelpers")) return modHelpers;
                    throw new UnsupportedOperationException(method.getName());
                });
        ITEMS = IngredientComponent.ITEMSTACK;

        ItemStack named = new ItemStack(Items.PAPER);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("written"));

        List<IPrototypedIngredientAlternatives<?, ?>> slots = new ArrayList<>();
        for (ItemStack input : new ItemStack[]{new ItemStack(Items.PAPER), new ItemStack(Items.STICK), new ItemStack(Items.PAPER)}) {
            slots.add(new PrototypedIngredientAlternativesList<>(Lists.newArrayList(new PrototypedIngredient<>(ITEMS, input, ItemMatch.ITEM))));
        }
        Map<IngredientComponent<?, ?>, List<IPrototypedIngredientAlternatives<?, ?>>> in = Maps.newIdentityHashMap();
        in.put(ITEMS, slots);
        Map<IngredientComponent<?, ?>, List<?>> out = Maps.newIdentityHashMap();
        out.put(ITEMS, Lists.newArrayList(new ItemStack(Items.BOOK)));
        IRecipeDefinition recipe = new RecipeDefinition(in, new MixedIngredients(out));
        System.out.println("recipe: paper + stick + paper, each matched on the item alone");
        System.out.println();

        boolean ok = true;
        ok &= check("a job's buffer with two plain sheets", true, recipe, true, new ItemStack(Items.PAPER, 2), new ItemStack(Items.STICK));
        ok &= check("a job's buffer with a named sheet and a plain sheet", true, recipe, true, named.copy(), new ItemStack(Items.STICK), new ItemStack(Items.PAPER));
        ok &= check("a job's buffer with a named sheet and a plain sheet", true, recipe, false, named.copy(), new ItemStack(Items.STICK), new ItemStack(Items.PAPER));
        ok &= check("a storage with a named sheet and a plain sheet", false, recipe, true, named.copy(), new ItemStack(Items.STICK), new ItemStack(Items.PAPER));
        ok &= check("a storage with a named sheet and two plain sheets", false, recipe, true, named.copy(), new ItemStack(Items.STICK), new ItemStack(Items.PAPER, 2));
        ok &= !check("a job's buffer with only a named sheet (must miss one)", true, recipe, true, named.copy(), new ItemStack(Items.STICK));
        System.out.println(ok ? "DIFFERENT COPIES: OK" : "DIFFERENT COPIES: PROBLEM");
        System.out.println();

        // The same recipe with variable cards. A card that something was written to is not an ingredient.
        // (Outside the game a name stands in for what is written to a card: both are data on the stack.)
        ItemStack written = new ItemStack(variable);
        written.set(DataComponents.CUSTOM_NAME, Component.literal("written"));
        List<IPrototypedIngredientAlternatives<?, ?>> cardSlots = new ArrayList<>();
        for (ItemStack input : new ItemStack[]{new ItemStack(variable), new ItemStack(Items.STICK), new ItemStack(variable)}) {
            cardSlots.add(new PrototypedIngredientAlternativesList<>(Lists.newArrayList(new PrototypedIngredient<>(ITEMS, input, ItemMatch.ITEM))));
        }
        Map<IngredientComponent<?, ?>, List<IPrototypedIngredientAlternatives<?, ?>>> cardIn = Maps.newIdentityHashMap();
        cardIn.put(ITEMS, cardSlots);
        IRecipeDefinition cards = new RecipeDefinition(cardIn, new MixedIngredients(out));
        System.out.println("recipe: variable card + stick + variable card, each matched on the item alone");
        System.out.println();
        boolean protectedCards = true;
        protectedCards &= check("two blank cards", false, cards, true, new ItemStack(variable, 2), new ItemStack(Items.STICK));
        protectedCards &= !check("a written card and a blank card (must miss one)", false, cards, true, written.copy(), new ItemStack(Items.STICK), new ItemStack(variable));
        protectedCards &= !check("a written card and a blank card (must miss one)", true, cards, false, written.copy(), new ItemStack(Items.STICK), new ItemStack(variable));
        protectedCards &= !check("two written cards (must miss two)", false, cards, true, written.copyWithCount(2), new ItemStack(Items.STICK));
        protectedCards &= check("a written card and two blank cards", false, cards, false, written.copy(), new ItemStack(Items.STICK), new ItemStack(variable, 2));
        System.out.println("    the written card is still in storage after taking: " + LEFT.stream().anyMatch(stack -> stack.has(DataComponents.CUSTOM_NAME)));
        protectedCards &= LEFT.stream().anyMatch(stack -> stack.has(DataComponents.CUSTOM_NAME));
        System.out.println(protectedCards ? "WRITTEN CARDS: OK" : "WRITTEN CARDS: PROBLEM");
        System.out.println(ok && protectedCards ? "RIG OK" : "RIG FOUND A PROBLEM");
    }

    // What was left in the storage of the last check
    static final List<ItemStack> LEFT = new ArrayList<>();

    @SuppressWarnings({"rawtypes", "unchecked"})
    static boolean check(String title, boolean jobBuffer, IRecipeDefinition recipe, boolean onlyLook, ItemStack... stock) {
        IIngredientComponentStorage storage;
        if (jobBuffer) {
            // As CraftingHelpers.getCraftingJobBufferStorageGetter does
            storage = new IngredientComponentStorageSlottedCollectionWrapper<>(new IngredientList(ITEMS, Lists.newArrayList(stock)), Integer.MAX_VALUE, Integer.MAX_VALUE);
        } else {
            IngredientComponentStorageCollectionWrapper<ItemStack, Integer> wrapper =
                    new IngredientComponentStorageCollectionWrapper<>(new IngredientCollectionPrototypeMap<>(ITEMS));
            for (ItemStack stack : stock) {
                wrapper.insert(stack, false);
            }
            storage = wrapper;
        }
        Function<IngredientComponent<?, ?>, IIngredientComponentStorage> storageGetter = c -> storage;
        Pair<Map<IngredientComponent<?, ?>, List<?>>, Map<IngredientComponent<?, ?>, MissingIngredients<?, ?>>> found =
                CraftingHelpers.getRecipeInputs(storageGetter, recipe, onlyLook, Maps.newIdentityHashMap(), Maps.newIdentityHashMap(), true, 1);
        boolean complete = found.getRight().isEmpty();
        LEFT.clear();
        storage.iterator().forEachRemaining(stack -> LEFT.add((ItemStack) stack));
        System.out.println(String.format("%-58s %-14s %s", title + ":", onlyLook ? "only looking" : "taking", complete ? "all inputs found" : "REPORTED MISSING"));
        return complete;
    }
}

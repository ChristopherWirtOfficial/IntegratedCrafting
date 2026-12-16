package org.cyclops.integratedcrafting.core;

import com.blakebr0.cucumber.item.BaseReusableItem;
import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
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
import org.cyclops.cyclopscore.ingredient.storage.IngredientComponentStorageCollectionWrapper;
import org.cyclops.integratedcrafting.api.crafting.CraftingJob;
import org.cyclops.integratedcrafting.api.crafting.CraftingJobDependencyGraph;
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
 * Runs the crafting planner outside the game on real item stacks, with a crystal made from the same class
 * that the pack's infusion crystals are based on (Cucumber's BaseReusableItem): it wears down, and it is
 * handed back by a craft. The recipe is like the pack's essence tier-up, read the way an attuned crafting
 * interface reads it: nothing is marked as reusable, and inputs must match their item and data exactly.
 * Whichever planner classes are first on the classpath are the ones tested.
 */
public class WornCrystalRig {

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

        // Add the crystal the way a mod's item is added: open the item registry again, register, and close it
        net.minecraft.core.MappedRegistry<Item> items = (net.minecraft.core.MappedRegistry<Item>) BuiltInRegistries.ITEM;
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
        Item crystal = new BaseReusableItem(10);
        Registry.register(BuiltInRegistries.ITEM, ResourceLocation.parse("rig:crystal"), crystal);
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
        Object modHelpers = java.lang.reflect.Proxy.newProxyInstance(WornCrystalRig.class.getClassLoader(),
                new Class<?>[]{org.cyclops.cyclopscore.helper.IModHelpers.class}, (proxy, method, a) -> {
                    if (method.getName().equals("getBaseHelpers")) return baseHelpers;
                    if (method.getName().equals("getItemStackHelpers")) return itemStackHelpers;
                    throw new UnsupportedOperationException(method.getName());
                });
        org.cyclops.cyclopscore.helper.CyclopsCoreInstance.MOD = (org.cyclops.cyclopscore.init.IModBase) java.lang.reflect.Proxy.newProxyInstance(
                WornCrystalRig.class.getClassLoader(), new Class<?>[]{org.cyclops.cyclopscore.init.IModBase.class}, (proxy, method, a) -> {
                    if (method.getName().equals("getModHelpers")) return modHelpers;
                    throw new UnsupportedOperationException(method.getName());
                });
        ITEMS = IngredientComponent.ITEMSTACK;

        System.out.println("planner under test: " + (hasMethod(CraftingHelpers.class, "isInputReusable") ? "handed-back inputs count as reusable" : "official handling of reusable inputs")
                + "; " + (hasMethod(Class.forName("org.cyclops.integratedcrafting.core.CraftingHelpers"), "isInputReusable") && hasMethodNamed("org.cyclops.integratedcrafting.core.ReturnedInputs", "ignoringWear") ? "worn ones accepted" : "worn ones not accepted"));

        ItemStack pristine = new ItemStack(crystal);
        ItemStack worn = new ItemStack(crystal);
        worn.setDamageValue(3);
        System.out.println("crystal: wears down " + pristine.isDamageableItem() + ", handed back by a craft " + pristine.hasCraftingRemainingItem()
                + ", comes back as " + pristine.getCraftingRemainingItem() + " with " + pristine.getCraftingRemainingItem().getDamageValue() + " wear");
        if (hasMethodNamed("org.cyclops.integratedcrafting.core.ReturnedInputs", "comesBack")) {
            System.out.println("counts as coming back: crystal " + ReturnedInputs.comesBack(pristine) + ", iron ingot " + ReturnedInputs.comesBack(new ItemStack(Items.IRON_INGOT))
                    + ", iron pickaxe " + ReturnedInputs.comesBack(new ItemStack(Items.IRON_PICKAXE)) + ", water bucket " + ReturnedInputs.comesBack(new ItemStack(Items.WATER_BUCKET)));
        }
        System.out.println();

        // "higher essence" = wheat, "lower essence" = wheat seeds
        int exact = ItemMatch.ITEM | ItemMatch.DATA;
        List<IPrototypedIngredientAlternatives<?, ?>> slots = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            slots.add(new PrototypedIngredientAlternativesList<>(Lists.newArrayList(new PrototypedIngredient<>(ITEMS, new ItemStack(Items.WHEAT_SEEDS), exact))));
        }
        slots.add(new PrototypedIngredientAlternativesList<>(Lists.newArrayList(new PrototypedIngredient<>(ITEMS, pristine.copy(), exact))));
        Map<IngredientComponent<?, ?>, List<IPrototypedIngredientAlternatives<?, ?>>> in = Maps.newIdentityHashMap();
        in.put(ITEMS, slots);
        Map<IngredientComponent<?, ?>, List<?>> out = Maps.newIdentityHashMap();
        out.put(ITEMS, Lists.newArrayList(new ItemStack(Items.WHEAT)));
        IRecipeDefinition recipe = new RecipeDefinition(in, new MixedIngredients(out));

        plan("one unused crystal, 4 crafts", recipe, 4, new ItemStack(Items.WHEAT_SEEDS, 16), pristine.copy());
        plan("one WORN crystal, 4 crafts", recipe, 4, new ItemStack(Items.WHEAT_SEEDS, 16), worn.copy());
        plan("one worn crystal, 1 craft", recipe, 1, new ItemStack(Items.WHEAT_SEEDS, 16), worn.copy());
        plan("no crystal at all (must fail)", recipe, 1, new ItemStack(Items.WHEAT_SEEDS, 16));
        plan("worn crystal but too few seeds (must fail)", recipe, 4, new ItemStack(Items.WHEAT_SEEDS, 15), worn.copy());

        // What a running job does for each single craft: take the inputs out of storage for real
        IngredientComponentStorageCollectionWrapper<ItemStack, Integer> storage = storage(new ItemStack(Items.WHEAT_SEEDS, 16), worn.copy());
        Function<IngredientComponent<?, ?>, IIngredientComponentStorage> storageGetter = c -> storage;
        Pair<Map<IngredientComponent<?, ?>, List<?>>, Map<IngredientComponent<?, ?>, MissingIngredients<?, ?>>> taken =
                CraftingHelpers.getRecipeInputs(storageGetter, recipe, false, Maps.newIdentityHashMap(), Maps.newIdentityHashMap(), true, 1);
        System.out.println("taking the inputs for one craft out of storage that holds 16 seeds and one worn crystal:");
        System.out.println("    taken: " + describe((List<ItemStack>) (List) taken.getLeft().get(ITEMS)) + "   missing: " + (taken.getRight().isEmpty() ? "nothing" : taken.getRight().values()));
        List<ItemStack> left = new ArrayList<>();
        storage.iterator().forEachRemaining(left::add);
        System.out.println("    left in storage: " + describe(left));
    }

    static boolean hasMethod(Class<?> c, String name) {
        for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
            if (m.getName().equals(name)) return true;
        }
        return false;
    }

    static boolean hasMethodNamed(String className, String name) {
        try {
            return hasMethod(Class.forName(className), name);
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    static IngredientComponentStorageCollectionWrapper<ItemStack, Integer> storage(ItemStack... stock) {
        IngredientComponentStorageCollectionWrapper<ItemStack, Integer> storage =
                new IngredientComponentStorageCollectionWrapper<>(new IngredientCollectionPrototypeMap<>(ITEMS));
        for (ItemStack stack : stock) {
            storage.insert(stack, false);
        }
        return storage;
    }

    static String describe(List<ItemStack> stacks) {
        StringBuilder text = new StringBuilder();
        for (ItemStack stack : stacks) {
            if (stack == null || stack.isEmpty()) continue;
            text.append(text.length() == 0 ? "" : ", ").append(stack.getCount()).append(" ").append(BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath());
            if (stack.isDamageableItem()) text.append(" (wear ").append(stack.getDamageValue()).append(")");
        }
        return text.length() == 0 ? "nothing" : text.toString();
    }

    static void plan(String title, IRecipeDefinition recipe, int amount, ItemStack... stock) {
        IngredientComponentStorageCollectionWrapper<ItemStack, Integer> storage = storage(stock);
        Function<IngredientComponent<?, ?>, IIngredientComponentStorage> storageGetter = c -> storage;
        RecipeIndexDefault index = new RecipeIndexDefault();
        index.addRecipe(recipe);
        int[] id = {0};
        System.out.println(title + "; in storage: " + describe(Lists.newArrayList(stock)));
        try {
            CraftingJob job = CraftingHelpers.calculateCraftingJobs(index, 0, storageGetter, ITEMS, new ItemStack(Items.WHEAT, amount),
                    ItemMatch.ITEM | ItemMatch.DATA, true, Maps.newIdentityHashMap(), Maps.newIdentityHashMap(),
                    () -> id[0]++, new CraftingJobDependencyGraph(), new HashSet<>(), true);
            System.out.println("    PLAN FOUND: " + job.getAmount() + " crafts, takes from storage: " + describe(job.getIngredientsStorage().getInstances(ITEMS)));
        } catch (Throwable t) {
            System.out.println("    NO PLAN: " + t.getClass().getSimpleName());
        }
    }
}

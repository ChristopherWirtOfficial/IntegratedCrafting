package org.cyclops.integratedcrafting.core;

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
import org.cyclops.cyclopscore.ingredient.collection.IngredientCollectionPrototypeMap;
import org.cyclops.cyclopscore.ingredient.storage.IngredientComponentStorageCollectionWrapper;
import org.cyclops.integratedcrafting.api.crafting.CraftingJob;
import org.cyclops.integratedcrafting.api.crafting.CraftingJobDependencyGraph;
import org.cyclops.integratedcrafting.ingredient.ComplexStack;
import org.cyclops.integratedcrafting.ingredient.IngredientComponentStubs;

import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Runs the crafting planner outside the game on a stand-in for Mystical Agriculture's essence chain:
 * five essence tiers, a tier-up recipe (4 of the tier below plus a crystal that comes back), a tier-down
 * recipe, and block and unblock recipes. Whichever CraftingHelpers is first on the classpath is the one
 * tested, so run it once with the official jar and once with the patched classes.
 */
public class EssenceChainRig {

    static final String[] TIER = {"", "inferium", "prudentium", "tertium", "imperium", "supremium"};
    static final Map<ComplexStack, String> NAMES = new LinkedHashMap<>();
    static final Map<IRecipeDefinition, String> RECIPES = new IdentityHashMap<>();

    static ComplexStack essence(int tier) { return named(tier, TIER[tier] + " essence"); }
    static ComplexStack block(int tier) { return named(10 + tier, TIER[tier] + " block"); }
    static ComplexStack crystal(int tier) { return named(20 + tier, TIER[tier] + " crystal"); }

    static ComplexStack named(int meta, String name) {
        ComplexStack stack = new ComplexStack(ComplexStack.Group.A, meta, 1, null);
        NAMES.putIfAbsent(stack, name);
        return stack;
    }

    static String show(ComplexStack stack) {
        return stack.getAmount() + " " + NAMES.get(stack.withAmount(1));
    }

    static IPrototypedIngredientAlternatives<?, ?> slot(ComplexStack... alternatives) {
        List<IPrototypedIngredient<ComplexStack, Integer>> list = new ArrayList<>();
        for (ComplexStack alternative : alternatives) {
            list.add(new PrototypedIngredient<>(IngredientComponentStubs.COMPLEX, alternative, ComplexStack.Match.EXACT));
        }
        return new PrototypedIngredientAlternativesList<>(list);
    }

    static IRecipeDefinition recipe(String name, List<IPrototypedIngredientAlternatives<?, ?>> slots, List<Boolean> reusable, ComplexStack output) {
        Map<IngredientComponent<?, ?>, List<IPrototypedIngredientAlternatives<?, ?>>> in = Maps.newIdentityHashMap();
        in.put(IngredientComponentStubs.COMPLEX, slots);
        Map<IngredientComponent<?, ?>, List<?>> out = Maps.newIdentityHashMap();
        out.put(IngredientComponentStubs.COMPLEX, Lists.newArrayList(output));
        IRecipeDefinition definition;
        if (reusable == null) {
            definition = new RecipeDefinition(in, new MixedIngredients(out));
        } else {
            Map<IngredientComponent<?, ?>, List<Boolean>> flags = Maps.newIdentityHashMap();
            flags.put(IngredientComponentStubs.COMPLEX, reusable);
            definition = new RecipeDefinition(in, flags, new MixedIngredients(out));
        }
        RECIPES.put(definition, name);
        return definition;
    }

    /**
     * @param crystalMarkedReusable whether the tier-up recipes say that their crystal comes back
     * @param loopsFirst whether the tier-down and unblock recipes are listed before the tier-up ones
     */
    static RecipeIndexDefault recipes(boolean crystalMarkedReusable, boolean loopsFirst) {
        List<IRecipeDefinition> up = new ArrayList<>();
        List<IRecipeDefinition> loops = new ArrayList<>();
        for (int tier = 2; tier <= 5; tier++) {
            // Like the pack's recipe: four separate slots of the tier below, and a crystal of that tier or better.
            List<IPrototypedIngredientAlternatives<?, ?>> slots = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                slots.add(slot(essence(tier - 1)));
            }
            ComplexStack[] crystals = new ComplexStack[5 - (tier - 1) + 1];
            for (int c = tier - 1; c <= 5; c++) {
                crystals[c - (tier - 1)] = crystal(c);
            }
            slots.add(slot(crystals));
            up.add(recipe(TIER[tier] + " essence from 4 " + TIER[tier - 1] + " + crystal", slots,
                    crystalMarkedReusable ? Lists.newArrayList(false, false, false, false, true) : null, essence(tier)));
        }
        for (int tier = 1; tier <= 5; tier++) {
            loops.add(recipe(TIER[tier] + " essence from a block", Lists.newArrayList(slot(block(tier))), null, essence(tier).withAmount(9)));
            loops.add(recipe(TIER[tier] + " block from 9 essence", Lists.newArrayList(slot(essence(tier).withAmount(9))), null, block(tier)));
            if (tier < 5) {
                loops.add(recipe(TIER[tier] + " essence from 1 " + TIER[tier + 1], Lists.newArrayList(slot(essence(tier + 1))), null, essence(tier).withAmount(4)));
            }
            // Like the pack's bee and casting recipes: another way to get the essence, from something that is not in stock
            loops.add(recipe(TIER[tier] + " essence from honeycomb", Lists.newArrayList(slot(named(30 + tier, TIER[tier] + " honeycomb"))), null, essence(tier)));
        }
        RecipeIndexDefault index = new RecipeIndexDefault();
        for (IRecipeDefinition definition : loopsFirst ? loops : up) {
            index.addRecipe(definition);
        }
        for (IRecipeDefinition definition : loopsFirst ? up : loops) {
            index.addRecipe(definition);
        }
        return index;
    }

    static void run(String title, RecipeIndexDefault index, ComplexStack wanted, ComplexStack... stock) {
        IngredientComponentStorageCollectionWrapper<ComplexStack, Integer> storage =
                new IngredientComponentStorageCollectionWrapper<>(new IngredientCollectionPrototypeMap<>(IngredientComponentStubs.COMPLEX));
        StringBuilder have = new StringBuilder();
        for (ComplexStack stack : stock) {
            storage.insert(stack, false);
            have.append(have.length() == 0 ? "" : ", ").append(show(stack));
        }
        Function<IngredientComponent<?, ?>, IIngredientComponentStorage> storageGetter = c -> storage;
        int[] id = {0};
        CraftingJobDependencyGraph graph = new CraftingJobDependencyGraph();
        System.out.println(title);
        System.out.println("    want " + show(wanted) + "; have " + have);
        try {
            // The game enters the planner through a method that needs a network. Do what that method does around
            // the calculation: the patched one starts with the requested item as a pending dependency and removes
            // abandoned jobs afterwards; the official one has neither step.
            java.util.Set parents = Sets.newHashSet();
            java.lang.reflect.Method seed = method("newParentDependencies");
            if (seed != null && !Boolean.getBoolean("rig.noSelfGuard")) {
                parents = (java.util.Set) seed.invoke(null, IngredientComponentStubs.COMPLEX, wanted, ComplexStack.Match.EXACT);
            }
            CraftingJob root = CraftingHelpers.calculateCraftingJobs(index, 0, storageGetter, IngredientComponentStubs.COMPLEX,
                    wanted, ComplexStack.Match.EXACT, true, Maps.newIdentityHashMap(), Maps.newIdentityHashMap(),
                    () -> id[0]++, graph, parents, true);
            int before = graph.getCraftingJobs().size();
            java.lang.reflect.Method cleanup = method("removeAbandonedCraftingJobs");
            if (cleanup != null) {
                cleanup.invoke(null, graph, root, new java.util.HashSet<Integer>());
            }
            cleanedUp = cleanup == null ? -1 : before - graph.getCraftingJobs().size();
            graph.addCraftingJobId(root);
            System.out.println("    PLAN FOUND:");
            List<CraftingJob> reachable = new ArrayList<>();
            collect(graph, root, reachable);
            for (CraftingJob job : reachable) {
                System.out.println("      " + job.getAmount() + " x " + RECIPES.get(job.getRecipe()) + "   takes from stock: " + taken(job));
            }
            Collection<CraftingJob> all = graph.getCraftingJobs();
            int stray = 0;
            for (CraftingJob job : all) {
                if (!reachable.contains(job)) {
                    stray++;
                    System.out.println("      STRAY JOB (not part of the plan, would still be started): "
                            + job.getAmount() + " x " + RECIPES.get(job.getRecipe()) + "   takes from stock: " + taken(job));
                }
            }
            System.out.println("    jobs in plan: " + reachable.size() + "   stray jobs left: " + stray
                    + (cleanedUp < 0 ? "   (this planner has no cleanup step)" : "   abandoned jobs removed by the cleanup: " + cleanedUp));
        } catch (Throwable t) {
            if (t instanceof java.lang.reflect.InvocationTargetException) {
                t = t.getCause();
            }
            System.out.println("    NO PLAN: " + (t instanceof org.cyclops.integratedcrafting.api.crafting.RecursiveCraftingRecipeException
                    ? "\"recursive recipe\", pointing at " + show((ComplexStack) ((org.cyclops.integratedcrafting.api.crafting.RecursiveCraftingRecipeException) t).getPrototypedIngredient().getPrototype())
                    : t.getClass().getSimpleName()));
            if (t instanceof org.cyclops.integratedcrafting.api.crafting.UnknownCraftingRecipeException) {
                missing((org.cyclops.integratedcrafting.api.crafting.UnknownCraftingRecipeException) t, "      ");
            }
        }
        System.out.println();
    }

    static void missing(org.cyclops.integratedcrafting.api.crafting.UnknownCraftingRecipeException e, String indent) {
        System.out.println(indent + "missing " + e.getQuantityMissing() + " x " + NAMES.get(((ComplexStack) e.getIngredient().getPrototype()).withAmount(1)));
        for (org.cyclops.integratedcrafting.api.crafting.UnknownCraftingRecipeException child : e.getMissingChildRecipes()) {
            missing(child, indent + "  ");
        }
    }

    static int cleanedUp;

    static java.lang.reflect.Method method(String name) {
        for (java.lang.reflect.Method m : CraftingHelpers.class.getDeclaredMethods()) {
            if (m.getName().equals(name)) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    static void collect(CraftingJobDependencyGraph graph, CraftingJob job, List<CraftingJob> into) {
        if (into.contains(job)) {
            return;
        }
        into.add(job);
        for (CraftingJob dependency : graph.getDependencies(job)) {
            collect(graph, dependency, into);
        }
    }

    static String taken(CraftingJob job) {
        StringBuilder text = new StringBuilder();
        for (ComplexStack stack : job.getIngredientsStorage().getInstances(IngredientComponentStubs.COMPLEX)) {
            if (stack != null && stack.getAmount() > 0) {
                text.append(text.length() == 0 ? "" : ", ").append(show(stack));
            }
        }
        return text.length() == 0 ? "nothing" : text.toString();
    }

    public static void main(String[] args) {
        System.out.println("planner under test: " + CraftingHelpers.class.getProtectionDomain().getCodeSource().getLocation());
        System.out.println();
        for (boolean marked : new boolean[]{false, true}) {
            for (boolean loopsFirst : new boolean[]{false, true}) {
                String setup = "[crystal " + (marked ? "marked as coming back" : "not marked") + "; "
                        + (loopsFirst ? "tier-down and block recipes listed first" : "tier-up recipes listed first") + "]";
                run("A " + setup + " one of each crystal, essence only at the bottom", recipes(marked, loopsFirst),
                        essence(4), essence(1).withAmount(200), crystal(1), crystal(2), crystal(3));
                run("B " + setup + " only the best crystal", recipes(marked, loopsFirst),
                        essence(4), essence(1).withAmount(200), crystal(5));
                run("C " + setup + " some of every tier in stock, asking for 3", recipes(marked, loopsFirst),
                        essence(4).withAmount(3), essence(1).withAmount(200), essence(2).withAmount(5), essence(3).withAmount(6),
                        crystal(1), crystal(2), crystal(3));
                run("D " + setup + " not enough essence anywhere (must fail)", recipes(marked, loopsFirst),
                        essence(4), essence(1).withAmount(40), crystal(1), crystal(2), crystal(3));
            }
        }
    }
}

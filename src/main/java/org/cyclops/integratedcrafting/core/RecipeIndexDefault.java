package org.cyclops.integratedcrafting.core;

import com.google.common.collect.Iterators;
import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import com.google.common.collect.Sets;
import it.unimi.dsi.fastutil.objects.Reference2IntMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import org.cyclops.commoncapabilities.api.capability.recipehandler.IRecipeDefinition;
import org.cyclops.commoncapabilities.api.ingredient.IngredientComponent;
import org.cyclops.cyclopscore.datastructure.DistinctIterator;
import org.cyclops.cyclopscore.datastructure.MultitransformIterator;
import org.cyclops.cyclopscore.ingredient.collection.IIngredientMapMutable;
import org.cyclops.cyclopscore.ingredient.collection.IngredientHashMap;
import org.cyclops.cyclopscore.ingredient.collection.IngredientMapSingleClassified;
import org.cyclops.integratedcrafting.api.recipe.IRecipeIndex;
import org.cyclops.integratedcrafting.api.recipe.IRecipeIndexModifiable;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;

/**
 * A default implementation of {@link IRecipeIndex} and {@link IRecipeIndexModifiable}.
 * @author rubensworks
 */
public class RecipeIndexDefault implements IRecipeIndexModifiable {

    private final Map<IngredientComponent<?, ?>, IIngredientMapMutable<?, ?, Set<IRecipeDefinition>>> recipeComponentIndexes;
    private final Set<IRecipeDefinition> recipes;

    @Nullable
    private final ToIntFunction<IRecipeDefinition> recipePriority;

    public RecipeIndexDefault() {
        this(null);
    }

    /**
     * @param recipePriority The priority of a recipe, recipes with a higher one are returned first.
     *                       Recipes with equal priorities keep the order in which they were added.
     *                       Null if no recipe has a priority.
     */
    public RecipeIndexDefault(@Nullable ToIntFunction<IRecipeDefinition> recipePriority) {
        this.recipePriority = recipePriority;
        this.recipeComponentIndexes = Maps.newIdentityHashMap();
        this.recipes = Sets.newHashSet();
    }

    @Override
    public Set<IRecipeDefinition> getRecipes() {
        return Collections.unmodifiableSet(recipes);
    }

    @Override
    public <T, M> Iterator<IRecipeDefinition> getRecipes(IngredientComponent<T, M> outputType, T output, M matchCondition) {
        IIngredientMapMutable<?, ?, Set<IRecipeDefinition>> index = recipeComponentIndexes.get(outputType);
        if (index == null) {
            return Iterators.forArray();
        }
        Iterator<IRecipeDefinition> recipes = new DistinctIterator<>(MultitransformIterator.flattenIterableIterator(
                Iterators.transform(((IIngredientMapMutable<T, M, Set<IRecipeDefinition>>) index)
                        .iterator(output, matchCondition), (entry) -> entry.getValue())), true);
        return this.recipePriority == null ? recipes : sortByPriority(recipes, this.recipePriority);
    }

    protected static Iterator<IRecipeDefinition> sortByPriority(Iterator<IRecipeDefinition> recipes,
                                                                ToIntFunction<IRecipeDefinition> recipePriority) {
        List<IRecipeDefinition> sorted = Lists.newArrayList(recipes);
        if (sorted.size() > 1) {
            // Determine each priority only once, as looking one up can be expensive
            Reference2IntMap<IRecipeDefinition> priorities = new Reference2IntOpenHashMap<>(sorted.size());
            for (IRecipeDefinition recipe : sorted) {
                priorities.put(recipe, recipePriority.applyAsInt(recipe));
            }
            // This sort is stable, so recipes with equal priorities keep their order
            sorted.sort((a, b) -> Integer.compare(priorities.getInt(b), priorities.getInt(a)));
        }
        return sorted.iterator();
    }

    @Nullable
    protected <T, M> IIngredientMapMutable<T, M, Set<IRecipeDefinition>> initializeIndex(IngredientComponent<T, M> recipeComponent) {
        // TODO: Consider moving/copying this logic to IngredientCollectionHelpers in next/major
        if (recipeComponent.getCategoryTypes().size() == 1) {
            return new IngredientHashMap<>(recipeComponent);
        }
        return new IngredientMapSingleClassified<>(recipeComponent, () -> new IngredientHashMap<>(recipeComponent), recipeComponent.getCategoryTypes().get(0));
    }

    @Override
    public void addRecipe(IRecipeDefinition prioritizedRecipe) {
        recipes.add(prioritizedRecipe);
        for (IngredientComponent<?, ?> recipeComponent : prioritizedRecipe.getOutput().getComponents()) {
            IIngredientMapMutable<?, ?, Set<IRecipeDefinition>> index = recipeComponentIndexes.computeIfAbsent(recipeComponent, this::initializeIndex);
            if (index != null) {
                addRecipeForComponent(index, prioritizedRecipe);
            }
        }
    }

    protected <T, M> void addRecipeForComponent(IIngredientMapMutable<T, M, Set<IRecipeDefinition>> index,
                                                IRecipeDefinition prioritizedRecipe) {
        for (T instance : prioritizedRecipe.getOutput().getInstances(index.getComponent())) {
            Set<IRecipeDefinition> set = index.get(instance);
            if (set == null) {
                set = Sets.newLinkedHashSet(); // Keeps insertion priority
                index.put(instance, set);
            }
            set.add(prioritizedRecipe);
        }
    }

    @Override
    public void removeRecipe(IRecipeDefinition prioritizedRecipe) {
        recipes.remove(prioritizedRecipe);
        for (IngredientComponent<?, ?> recipeComponent : prioritizedRecipe.getOutput().getComponents()) {
            IIngredientMapMutable<?, ?, Set<IRecipeDefinition>> index = recipeComponentIndexes.get(recipeComponent);
            if (index != null) {
                removeRecipeForComponent(index, prioritizedRecipe);
            }
        }
    }

    protected <T, M> void removeRecipeForComponent(IIngredientMapMutable<T, M, Set<IRecipeDefinition>> index,
                                                   IRecipeDefinition prioritizedRecipe) {
        for (T instance : prioritizedRecipe.getOutput().getInstances(index.getComponent())) {
            Set<IRecipeDefinition> set = index.get(instance);
            if (set != null) {
                if (set.remove(prioritizedRecipe)) {
                    if (set.isEmpty()) {
                        index.remove(instance);
                    }
                }
            }
        }
    }

}

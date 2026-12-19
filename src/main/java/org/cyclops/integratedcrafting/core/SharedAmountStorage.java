package org.cyclops.integratedcrafting.core;

import com.google.common.collect.Lists;
import org.cyclops.commoncapabilities.api.ingredient.IIngredientMatcher;
import org.cyclops.commoncapabilities.api.ingredient.IngredientComponent;
import org.cyclops.commoncapabilities.api.ingredient.storage.IIngredientComponentStorage;
import org.cyclops.cyclopscore.ingredient.collection.IngredientCollectionPrototypeMap;
import org.cyclops.integrateddynamics.core.network.IngredientChannelAdapter;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Iterator;
import java.util.List;
import java.util.function.Supplier;

/**
 * A view on a storage for planning, that knows which instances are the same amount shown in several forms.
 *
 * A compacting drawer holds one amount, and shows it as nuggets, as ingots and as blocks at the same time.
 * Each of those can be taken, but taking one lowers the others too. A simulated extraction does not show that,
 * so a plan that uses several forms would count the same amount more than once.
 *
 * This storage shows what is left of each form after what the plan has already reserved of the other forms.
 * What is reserved of the form itself is not subtracted, as the planner already accounts for that.
 * Reservations are assumed to come out of the shared amounts first, in the order in which the amounts are given.
 *
 * Only simulated extractions and iteration are different, everything else goes straight to the storage behind it.
 *
 * @param <T> The instance type.
 * @param <M> The matching condition parameter.
 */
public class SharedAmountStorage<T, M> implements IIngredientComponentStorage<T, M> {

    private final IIngredientComponentStorage<T, M> storage;
    private final Supplier<List<SharedAmount<T>>> sharedAmounts;
    @Nullable
    private final IngredientCollectionPrototypeMap<T, M> reserved;

    /**
     * @param storage The actual storage.
     * @param sharedAmounts The shared amounts in that storage. Only called once something has been reserved.
     */
    public SharedAmountStorage(IIngredientComponentStorage<T, M> storage, Supplier<List<SharedAmount<T>>> sharedAmounts) {
        this(storage, sharedAmounts, null);
    }

    private SharedAmountStorage(IIngredientComponentStorage<T, M> storage, Supplier<List<SharedAmount<T>>> sharedAmounts,
                                @Nullable IngredientCollectionPrototypeMap<T, M> reserved) {
        this.storage = storage;
        this.sharedAmounts = sharedAmounts;
        this.reserved = reserved;
    }

    /**
     * @param reserved What a plan has reserved. Later changes to it are taken into account.
     * @return This storage, as it looks to that plan.
     */
    public SharedAmountStorage<T, M> withReserved(IngredientCollectionPrototypeMap<T, M> reserved) {
        return new SharedAmountStorage<>(this.storage, this.sharedAmounts, reserved);
    }

    /**
     * @param storage Any storage.
     * @param reserved What a plan has reserved.
     * @param <T> The instance type.
     * @param <M> The matching condition parameter.
     * @return The storage as it looks to that plan, if it is a storage that knows about shared amounts.
     */
    public static <T, M> IIngredientComponentStorage<T, M> withReserved(IIngredientComponentStorage<T, M> storage,
                                                                        @Nullable IngredientCollectionPrototypeMap<T, M> reserved) {
        return reserved != null && storage instanceof SharedAmountStorage
                ? ((SharedAmountStorage<T, M>) storage).withReserved(reserved) : storage;
    }

    public IIngredientComponentStorage<T, M> getStorage() {
        return storage;
    }

    /**
     * @param instance An instance.
     * @return How much less there is of this instance because of what was reserved of the other forms it is shown in.
     */
    protected long getTakenByOtherForms(T instance) {
        if (this.reserved == null || this.reserved.isEmpty()) {
            return 0;
        }
        List<SharedAmount<T>> amounts = this.sharedAmounts.get();
        IIngredientMatcher<T, M> matcher = getComponent().getMatcher();
        M condition = matcher.getExactMatchNoQuantityCondition();

        // Find the other forms that this instance shares an amount with. There are hardly ever more than two.
        List<T> otherForms = null;
        for (SharedAmount<T> amount : amounts) {
            if (amount.indexOf(instance, matcher, condition) >= 0) {
                for (T form : amount.forms()) {
                    if (!matcher.matches(form, instance, condition)) {
                        if (otherForms == null) {
                            otherForms = Lists.newArrayList();
                        }
                        if (otherForms.stream().noneMatch(other -> matcher.matches(form, other, condition))) {
                            otherForms.add(form);
                        }
                    }
                }
            }
        }
        if (otherForms == null) {
            return 0;
        }

        // Take what was reserved of the other forms out of the amounts
        long[] used = null;
        for (T form : otherForms) {
            long quantity = this.reserved.getQuantity(form);
            for (int i = 0; i < amounts.size() && quantity > 0; i++) {
                SharedAmount<T> amount = amounts.get(i);
                int index = amount.indexOf(form, matcher, condition);
                if (index >= 0) {
                    if (used == null) {
                        used = new long[amounts.size()];
                    }
                    long taken = Math.min(quantity, (amount.amount() - used[i]) / amount.sizes()[index]);
                    used[i] += taken * amount.sizes()[index];
                    quantity -= taken;
                }
            }
        }
        if (used == null) {
            return 0;
        }

        long less = 0;
        for (int i = 0; i < used.length; i++) {
            if (used[i] > 0) {
                SharedAmount<T> amount = amounts.get(i);
                int index = amount.indexOf(instance, matcher, condition);
                if (index >= 0) {
                    long size = amount.sizes()[index];
                    less += amount.amount() / size - (amount.amount() - used[i]) / size;
                }
            }
        }
        return less;
    }

    @Override
    public IngredientComponent<T, M> getComponent() {
        return this.storage.getComponent();
    }

    @Override
    public Iterator<T> iterator() {
        return withoutTaken(this.storage.iterator());
    }

    @Override
    public Iterator<T> iterator(@Nonnull T prototype, M matchCondition) {
        return withoutTaken(this.storage.iterator(prototype, matchCondition));
    }

    private Iterator<T> withoutTaken(Iterator<T> it) {
        if (this.reserved == null || this.reserved.isEmpty()) {
            return it;
        }
        IIngredientMatcher<T, M> matcher = getComponent().getMatcher();
        List<T> instances = Lists.newArrayList();
        while (it.hasNext()) {
            T instance = it.next();
            long less = getTakenByOtherForms(instance);
            if (less <= 0) {
                instances.add(instance);
            } else if (matcher.getQuantity(instance) > less) {
                instances.add(matcher.withQuantity(instance, matcher.getQuantity(instance) - less));
            }
        }
        return instances.iterator();
    }

    @Override
    public long getMaxQuantity() {
        return this.storage.getMaxQuantity();
    }

    @Override
    public T insert(@Nonnull T ingredient, boolean simulate) {
        return this.storage.insert(ingredient, simulate);
    }

    @Override
    public T extract(@Nonnull T prototype, M matchCondition, boolean simulate) {
        // The planner looks past the rate limit of the network
        if (this.storage instanceof IngredientChannelAdapter)
            ((IngredientChannelAdapter<?, ?>) this.storage).disableLimits();
        try {
            T extracted = this.storage.extract(prototype, matchCondition, simulate);
            IIngredientMatcher<T, M> matcher = getComponent().getMatcher();
            if (!simulate || matcher.isEmpty(extracted)) {
                return extracted;
            }
            long less = getTakenByOtherForms(extracted);
            if (less <= 0) {
                return extracted;
            }

            // Ask for what was taken on top of what is requested, to see how much of the request is left
            long requested = matcher.getQuantity(prototype);
            long total = matcher.getQuantity(this.storage.extract(matcher.withQuantity(extracted, requested + less),
                    matcher.getExactMatchNoQuantityCondition(), true));
            long left = Math.min(requested, total - less);
            if (left <= 0 || left < requested
                    && matcher.hasCondition(matchCondition, getComponent().getPrimaryQuantifier().getMatchCondition())) {
                return matcher.getEmptyInstance();
            }
            return matcher.withQuantity(extracted, left);
        } finally {
            if (this.storage instanceof IngredientChannelAdapter)
                ((IngredientChannelAdapter<?, ?>) this.storage).enableLimits();
        }
    }

    @Override
    public T extract(long maxQuantity, boolean simulate) {
        return this.storage.extract(maxQuantity, simulate);
    }

    /**
     * One amount that a storage shows in several forms.
     * @param amount The amount, counted in the smallest unit.
     * @param forms The forms it is shown in.
     * @param sizes For each form, how many of the smallest unit one of it is.
     * @param <T> The instance type.
     */
    public record SharedAmount<T>(long amount, List<T> forms, long[] sizes) {
        <M> int indexOf(T instance, IIngredientMatcher<T, M> matcher, M condition) {
            for (int i = 0; i < this.forms.size(); i++) {
                if (matcher.matches(this.forms.get(i), instance, condition)) {
                    return i;
                }
            }
            return -1;
        }
    }
}

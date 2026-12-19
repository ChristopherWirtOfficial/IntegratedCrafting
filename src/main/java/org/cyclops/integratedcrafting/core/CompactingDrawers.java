package org.cyclops.integratedcrafting.core;

import com.google.common.collect.Lists;
import com.google.common.collect.Sets;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.cyclops.integratedcrafting.IntegratedCrafting;
import org.cyclops.integrateddynamics.api.network.IPositionedAddonsNetworkIngredients;
import org.cyclops.integrateddynamics.api.part.PartPos;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Finds the compacting drawers of Functional Storage in a network, directly or behind a drawer controller.
 * Uses reflection, so that Functional Storage is not needed to build or run this mod.
 */
public final class CompactingDrawers {

    private static final String PACKAGE = "com.buuz135.functionalstorage.";
    private static final long SERVER_WAIT_SECONDS = 10;

    @Nullable
    private static final Access ACCESS = Access.create();

    private CompactingDrawers() {
    }

    /**
     * Find the compacting drawers in a network. Can be called from any thread.
     * The drawers are read on the server thread, all at once: elsewhere, every look at a block waits for the server.
     * @param network An item network.
     * @param channel A channel.
     * @return The amounts in this channel that are shown in more than one form,
     *         in the order in which the network looks at its storages.
     */
    public static List<SharedAmountStorage.SharedAmount<ItemStack>> find(IPositionedAddonsNetworkIngredients<ItemStack, ?> network, int channel) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (ACCESS == null || server == null) {
            return Lists.newArrayList();
        }
        if (server.isSameThread()) {
            return findOnServerThread(network, channel);
        }
        try {
            return server.submit(() -> findOnServerThread(network, channel)).get(SERVER_WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            IntegratedCrafting.clog(org.apache.logging.log4j.Level.WARN, "Could not look up compacting drawers, "
                    + "this crafting plan can count their contents more than once: " + e);
        }
        return Lists.newArrayList();
    }

    private static List<SharedAmountStorage.SharedAmount<ItemStack>> findOnServerThread(IPositionedAddonsNetworkIngredients<ItemStack, ?> network, int channel) {
        List<SharedAmountStorage.SharedAmount<ItemStack>> amounts = Lists.newArrayList();
        Set<Object> seen = Sets.newIdentityHashSet();
        for (PartPos partPos : network.getPositions(channel)) {
            if (partPos.getPos().isLoaded()) {
                Level level = partPos.getPos().getLevel(true);
                if (level != null) {
                    addFrom(level.getCapability(Capabilities.ItemHandler.BLOCK, partPos.getPos().getBlockPos(), partPos.getSide()), seen, amounts);
                }
            }
        }
        return amounts;
    }

    static void addFrom(@Nullable IItemHandler handler, Set<Object> seen, List<SharedAmountStorage.SharedAmount<ItemStack>> amounts) {
        if (ACCESS == null || handler == null) {
            return;
        }
        try {
            if (ACCESS.controller.isInstance(handler)) {
                for (Object drawer : (Collection<?>) ACCESS.getItemHandlers.invoke(ACCESS.getDrawers.invoke(handler))) {
                    if (!ACCESS.controller.isInstance(drawer)) {
                        addFrom((IItemHandler) drawer, seen, amounts);
                    }
                }
            } else if (ACCESS.compacting.isInstance(handler) && seen.add(handler) && !(boolean) ACCESS.isCreative.invoke(handler)) {
                List<ItemStack> forms = Lists.newArrayList();
                List<Integer> sizes = Lists.newArrayList();
                for (Object result : (Collection<?>) ACCESS.getResultList.invoke(handler)) {
                    ItemStack form = (ItemStack) ACCESS.getResult.invoke(result);
                    int size = (int) ACCESS.getNeeded.invoke(result);
                    if (!form.isEmpty() && size > 0) {
                        forms.add(form.copyWithCount(1));
                        sizes.add(size);
                    }
                }
                int amount = (int) ACCESS.getAmount.invoke(handler);
                if (forms.size() > 1 && amount > 0) {
                    amounts.add(new SharedAmountStorage.SharedAmount<>(amount, forms, sizes.stream().mapToLong(Integer::longValue).toArray()));
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not read a drawer of Functional Storage", e);
        }
    }

    private record Access(Class<?> compacting, Method getAmount, Method getResultList, Method isCreative,
                          Method getResult, Method getNeeded,
                          Class<?> controller, Method getDrawers, Method getItemHandlers) {
        @Nullable
        static Access create() {
            Class<?> compacting;
            try {
                compacting = Class.forName(PACKAGE + "inventory.CompactingInventoryHandler");
            } catch (ClassNotFoundException e) {
                return null; // Functional Storage is not installed
            }
            try {
                Class<?> result = Class.forName(PACKAGE + "util.CompactingUtil$Result");
                Class<?> controller = Class.forName(PACKAGE + "inventory.ControllerInventoryHandler");
                return new Access(compacting, compacting.getMethod("getAmount"), compacting.getMethod("getResultList"),
                        compacting.getMethod("isCreative"), result.getMethod("getResult"), result.getMethod("getNeeded"),
                        controller, controller.getMethod("getDrawers"),
                        Class.forName(PACKAGE + "util.ConnectedDrawers").getMethod("getItemHandlers"));
            } catch (ReflectiveOperationException e) {
                IntegratedCrafting.clog(org.apache.logging.log4j.Level.WARN, "This version of Functional Storage is not supported, "
                        + "crafting plans can count the contents of its compacting drawers more than once: " + e);
                return null;
            }
        }
    }
}

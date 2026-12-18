package org.cyclops.integratedcrafting.core;

import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.cyclops.integratedcrafting.api.crafting.CraftingCalculationLimitException;

import java.util.function.LongSupplier;

/**
 * Limits how long one calculation of crafting jobs may take.
 *
 * A calculation that runs on the server thread holds up the whole game, so it gets a short limit.
 * One that runs elsewhere, such as the crafting plans of the storage terminal, only keeps the player
 * waiting, so it gets a long one.
 *
 * The limit is kept per thread. Calculations started from within a calculation share the limit of the
 * outermost one.
 */
public final class CraftingCalculationLimit {

    public static final long SERVER_THREAD_MILLIS = 500;
    public static final long OTHER_THREAD_MILLIS = 20_000;

    private static final ThreadLocal<CraftingCalculationLimit> CURRENT = new ThreadLocal<>();

    private final LongSupplier clock;
    private final long limitMillis;
    private final long deadlineNanos;
    private int depth;

    CraftingCalculationLimit(LongSupplier clock, long limitMillis) {
        this.clock = clock;
        this.limitMillis = limitMillis;
        this.deadlineNanos = clock.getAsLong() + limitMillis * 1_000_000L;
    }

    /**
     * Start a calculation on this thread, or a nested one within the calculation that is running.
     * Must be followed by {@link #exit()}, in a finally block.
     */
    public static void enter() {
        enter(System::nanoTime, isServerThread() ? SERVER_THREAD_MILLIS : OTHER_THREAD_MILLIS);
    }

    static void enter(LongSupplier clock, long limitMillis) {
        CraftingCalculationLimit current = CURRENT.get();
        if (current == null) {
            current = new CraftingCalculationLimit(clock, limitMillis);
            CURRENT.set(current);
        }
        current.depth++;
    }

    /**
     * End what {@link #enter()} started.
     */
    public static void exit() {
        CraftingCalculationLimit current = CURRENT.get();
        if (current != null && --current.depth <= 0) {
            CURRENT.remove();
        }
    }

    /**
     * Called for every recipe the calculation looks at.
     * @throws CraftingCalculationLimitException If the running calculation has taken too long.
     */
    public static void check() throws CraftingCalculationLimitException {
        CraftingCalculationLimit current = CURRENT.get();
        if (current != null && current.clock.getAsLong() - current.deadlineNanos > 0) {
            throw new CraftingCalculationLimitException(current.limitMillis);
        }
    }

    private static boolean isServerThread() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server != null && server.isSameThread();
    }
}

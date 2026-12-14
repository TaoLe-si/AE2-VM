package com.ae2vm.addon.v8;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import appeng.api.config.Actionable;
import appeng.api.config.CraftingMode;
import java.util.function.ToLongFunction;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingCallback;
import appeng.api.networking.crafting.ICraftingJob;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;
import appeng.crafting.CraftBranchFailure;
import appeng.crafting.MECraftingInventory;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import com.ae2vm.shim.api.crafting.IPatternDetails;
import com.ae2vm.shim.api.networking.crafting.ICraftingPlan;
import com.ae2vm.shim.api.storage.data.MixedStackList;

/** A completed VM calculation submitted through the GTNH CPU's native transaction. */
public final class VMCraftingJob implements ICraftingJob<IAEItemStack> {
    private final IAEItemStack output;
    private final long bytes;
    private final boolean simulation;
    private final List<IAEItemStack> used;
    private final List<IAEItemStack> emitted;
    private final List<IAEItemStack> missing;
    private final Map<ICraftingPatternDetails, Long> patterns;
    private final MECraftingInventory initial;
    private ICraftingCallback callback;

    VMCraftingJob(IAEItemStack output, long bytes, boolean simulation, List<IAEItemStack> used,
            List<IAEItemStack> emitted, List<IAEItemStack> missing, Map<ICraftingPatternDetails, Long> patterns,
            MECraftingInventory initial, ICraftingCallback callback) {
        this.output = output;
        this.bytes = bytes;
        this.simulation = simulation || !missing.isEmpty();
        this.used = used;
        this.emitted = emitted;
        this.missing = missing;
        this.patterns = patterns;
        this.initial = initial;
        this.callback = callback;
    }

    public static VMCraftingJob fromPlan(ICraftingPlan plan, ToLongFunction<IAEItemStack> stored, ICraftingCallback callback) {
        if (!(plan.finalOutput() instanceof IAEItemStack)) {
            throw new UnsupportedOperationException("Expected an item output");
        }
        Map<ICraftingPatternDetails, Long> patterns = new LinkedHashMap<>();
        for (Map.Entry<IPatternDetails, Long> entry : plan.patternTimes().entrySet()) {
            if (entry.getValue() == null || entry.getValue() <= 0) continue;
            ICraftingPatternDetails pattern = V8PatternDetails.unwrap(entry.getKey());
            if (pattern == null) throw new UnsupportedOperationException("No native pattern for VM step");
            if (plan.simulation() && pattern.canSubstitute()) {
                // The native resolver has a world and the original slot indices.
                throw new UnsupportedOperationException("Check GTNH slot substitutions");
            }
            patterns.merge(pattern, entry.getValue(), Math::addExact);
        }
        List<IAEItemStack> used = items(plan.usedItems());
        List<IAEItemStack> missing = items(plan.missingItems());
        // ContainerCraftConfirm reads this once per displayed row. Keep one
        // snapshot containing only planned ingredients, including partial stock.
        MECraftingInventory initial = new MECraftingInventory();
        snapshot(initial, stored, used);
        snapshot(initial, stored, missing);
        return new VMCraftingJob(((IAEItemStack) plan.finalOutput()).copy(), plan.bytes(),
                plan.simulation(), used, items(plan.emittedItems()), missing, patterns, initial, callback);
    }

    static void snapshot(MECraftingInventory target, ToLongFunction<IAEItemStack> stored, List<IAEItemStack> required) {
        for (IAEItemStack key : required) {
            if (target.findPrecise(key) != null) continue;
            long available = stored.applyAsLong(key);
            if (available > 0) {
                target.injectItems(key.copy().setStackSize(available), Actionable.MODULATE);
            }
        }
    }

    private static List<IAEItemStack> items(MixedStackList stacks) {
        List<IAEItemStack> result = new ArrayList<>();
        if (stacks != null) {
            for (IAEStack<?> stack : stacks) {
                if (stack == null || stack.getStackSize() <= 0) continue;
                if (!(stack instanceof IAEItemStack)) throw new UnsupportedOperationException("Non-item VM input");
                result.add(((IAEItemStack) stack).copy());
            }
        }
        return result;
    }

    @Override public boolean isSimulation() { return simulation; }
    @Override public long getByteTotal() { return bytes; }
    @Override public IAEItemStack getOutput() { return output; }
    @Override public CraftingMode getCraftingMode() { return CraftingMode.STANDARD; }
    @Override public MECraftingInventory getStorageAtBeginning() { return initial; }
    @Override public boolean supportsCPUCluster(ICraftingCPU cluster) {
        return !simulation && cluster instanceof CraftingCPUCluster;
    }

    @Override
    public void populatePlan(IItemList<IAEStack<?>> plan) {
        for (IAEItemStack item : used) plan.add(item.copy());
        for (IAEItemStack item : missing) plan.add(item.copy());
        for (IAEItemStack item : emitted) {
            plan.addRequestable(item.copy().reset().setCountRequestable(item.getStackSize()));
        }
        for (Map.Entry<ICraftingPatternDetails, Long> entry : patterns.entrySet()) {
            long crafts = entry.getValue();
            for (IAEStack<?> stack : entry.getKey().getCondensedAEOutputs()) {
                if (stack == null || stack.getStackSize() <= 0) continue;
                long total = stack.getStackSize() > Long.MAX_VALUE / crafts
                        ? Long.MAX_VALUE : stack.getStackSize() * crafts;
                plan.addRequestable(stack.copy().reset().setCountRequestable(total).setCountRequestableCrafts(crafts));
            }
        }
    }

    @Override
    public void startCrafting(MECraftingInventory storage, ICraftingCPU cpu, BaseActionSource source) {
        if (!supportsCPUCluster(cpu)) throw new CraftBranchFailure(output, output.getStackSize());
        CraftingCPUCluster cluster = (CraftingCPUCluster) cpu;
        // 'storage' is the CPU transaction's private inventory. The native
        // submit/merge path owns commit, rollback, job links and diagnostics.
        List<IAEItemStack> extracted = new ArrayList<>(used.size());
        for (IAEItemStack item : used) {
            IAEItemStack taken = storage.extractItems(item.copy(), Actionable.MODULATE);
            long found = taken == null ? 0 : taken.getStackSize();
            if (found != item.getStackSize()) {
                throw new CraftBranchFailure(item, item.getStackSize() - found);
            }
            extracted.add(taken);
        }
        for (IAEItemStack item : extracted) cluster.addStorage(item);
        for (IAEItemStack item : emitted) cluster.addEmitable(item.copy());
        patterns.forEach(cluster::addCrafting);
    }

    @Override
    public CompletableFuture<ICraftingJob<IAEItemStack>> schedule() {
        return CompletableFuture.completedFuture(this);
    }

    @Override
    public synchronized boolean simulateFor(int millis) {
        ICraftingCallback done = callback;
        callback = null;
        if (done != null) done.calculationComplete(this);
        return false;
    }
}

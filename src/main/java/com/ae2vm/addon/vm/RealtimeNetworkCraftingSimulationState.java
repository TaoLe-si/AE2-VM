package com.ae2vm.addon.vm;

import java.util.Collection;

import appeng.api.config.Actionable;
import appeng.api.config.FuzzyMode;
import appeng.api.networking.security.BaseActionSource;
import com.ae2vm.shim.api.networking.storage.IStorageService;
import appeng.api.storage.IMEMonitor;
import com.ae2vm.shim.api.storage.StorageChannels;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import com.ae2vm.shim.api.storage.data.MixedStackList;
import com.ae2vm.shim.crafting.inv.CraftingSimulationState;

/**
 * A {@link CraftingSimulationState} that ALWAYS snapshots the LIVE network
 * inventory, regardless of who the requester is.
 * <p>
 * AE2's own {@code NetworkCraftingSimulationState} falls back to
 * {@code getCachedInventory()} for non-player requesters. That cached snapshot
 * can be stale, which makes the plan's {@code usedItems} exceed what the CPU
 * can actually extract at submit time — AE2 then refuses the job with
 * {@code CraftErrorMissingIngredient} ("无法从网络中取出某些材料").
 * <p>
 * We always read the live inventory so the plan matches exactly what the crafting
 * CPU can extract at submit time.
 * <p>
 * AE2 v8 (1.16.5): the network inventory is channel-based
 * ({@code IStorageGrid.getItemInventory()} → {@code IMEMonitor}); the item
 * channel covers everything the VM models (the mod is item-only).
 */
public class RealtimeNetworkCraftingSimulationState extends CraftingSimulationState {
    private final MixedStackList list = new MixedStackList();
    // Keep original quantities for the confirmation screen without copying the network twice.
    private final java.util.Map<IAEStack, Long> beforeExtraction = new java.util.HashMap<>();

    public long initialAmount(IAEItemStack key) {
        Long before = beforeExtraction.get(key);
        if (before != null) return before;
        IAEStack current = list.findPrecise(key);
        return current == null ? 0 : current.getStackSize();
    }

    public RealtimeNetworkCraftingSimulationState(IStorageService storage) {
        this(storage, null);
    }

    public RealtimeNetworkCraftingSimulationState(IStorageService storage, BaseActionSource src) {
        IMEMonitor<IAEItemStack> monitor = storage == null ? null : storage.getInventory(StorageChannels.items());
        if (monitor == null) {
            return;
        }
        for (IAEItemStack stack : monitor.getStorageList()) {
            if (stack == null || !stack.isMeaningful()) {
                continue;
            }
            if (src == null) {
                // ⚠️ AE2 v8 (1.16.5): NetworkInventoryHandler#extractItems dereferences the
                // action source unconditionally (it calls src.player() in testPermission),
                // so a null src throws NullPointerException and the whole VM calculation
                // dies before the first plan is produced. The storage list already reports
                // the amounts that can be extracted, so take it directly instead.
                this.list.addStorage(stack.copy());
            } else {
                IAEItemStack extracted = monitor.extractItems(stack, Actionable.SIMULATE, src);
                if (extracted != null && extracted.isMeaningful()) {
                    this.list.addStorage(extracted);
                }
            }
        }
    }

    @Override
    protected IAEStack simulateExtractParent(IAEStack input) {
        return this.simulateExtractParent(input, Actionable.SIMULATE);
    }

    @Override
    protected IAEStack simulateExtractParent(IAEStack input, Actionable mode) {
        IAEStack precise = this.list.findPrecise(input);
        if (precise == null) {
            return null;
        }
        long take = Math.min(input.getStackSize(), precise.getStackSize());
        if (take <= 0L) {
            return null;
        }
        if (mode == Actionable.MODULATE) {
            beforeExtraction.putIfAbsent(precise, precise.getStackSize());
            precise.decStackSize(take);
        }
        IAEStack copy = input.copy();
        copy.setStackSize(take);
        return copy;
    }

    @Override
    protected Collection<IAEStack> findFuzzyParent(IAEStack input) {
        return this.list.findFuzzy(input, FuzzyMode.IGNORE_ALL);
    }

    /** Live stock of an item key (0 when absent) — used by the VM's realtime stock checks. */
    public long stockOf(com.ae2vm.shim.api.stacks.AEItemKey key) {
        if (key == null) {
            return 0;
        }
        IAEStack precise = this.list.findPrecise(key.toStack(1));
        return precise == null ? 0 : precise.getStackSize();
    }
}

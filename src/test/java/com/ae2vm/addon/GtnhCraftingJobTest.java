package com.ae2vm.addon;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.TimeUnit;
import com.google.common.collect.ImmutableList;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import appeng.api.config.Actionable;
import appeng.api.config.CraftingMode;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingGrid;
import appeng.api.networking.crafting.CraftingItemList;
import appeng.api.networking.crafting.ICraftingJob;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;
import appeng.crafting.CraftBranchFailure;
import appeng.crafting.MECraftingInventory;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import com.ae2vm.addon.v8.V8PatternDetails;
import com.ae2vm.addon.api.AE2VMCrafting;
import com.ae2vm.shim.api.stacks.AEItemKey;
import com.ae2vm.addon.v8.VMCraftingJob;
import com.ae2vm.shim.api.storage.data.MixedStackList;
import com.ae2vm.shim.crafting.CraftingPlan;

/** Native AE2 transaction inventory and CPU, with in-memory item stacks and pattern. */
class GtnhCraftingJobTest {
    private final IAEItemStack glass = TestAeStacks.stack("glass", 0, 6);
    private final IAEItemStack panes = TestAeStacks.stack("panes", 0, 16);

    private ICraftingPatternDetails pattern(IAEStack<?>[] inputs) {
        return (ICraftingPatternDetails) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] { ICraftingPatternDetails.class }, (p, m, args) -> {
                    switch (m.getName()) {
                        case "getCondensedAEInputs": return inputs;
                        case "getCondensedAEOutputs": return new IAEStack<?>[]{panes};
                        case "getCondensedInputs":
                        case "getCondensedOutputs": throw new AssertionError("Legacy item projection used");
                        case "equals": return p == args[0];
                        case "hashCode": return System.identityHashCode(p);
                        default: return TestAeStacks.defaultValue(m.getReturnType());
                    }
                });
    }

    private VMCraftingJob job(long available, AtomicInteger callbacks) {
        MixedStackList used = new MixedStackList();
        MixedStackList missing = new MixedStackList();
        used.addStorage(glass.copy().setStackSize(Math.min(available, 6)));
        if (available < 6) missing.addStorage(glass.copy().setStackSize(6 - available));
        V8PatternDetails recipe = new V8PatternDetails(pattern(new IAEStack<?>[]{glass}));
        CraftingPlan plan = new CraftingPlan(panes, 9, available < 6, false, used,
                new MixedStackList(), missing, Collections.singletonMap(recipe, 1L));
        return VMCraftingJob.fromPlan(plan, key -> available, done -> callbacks.incrementAndGet());
    }

    @Test void calculateAndDispatchTheSameOrderTwice() throws Exception {
        IGrid storage = (IGrid) TestAeStacks.benchGrid(Collections.singletonMap("glass:0", 64L));
        ICraftingPatternDetails recipe = pattern(new IAEStack<?>[]{glass});
        ICraftingGrid crafting = (ICraftingGrid) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{ICraftingGrid.class}, (proxy, method, args) -> {
                    if ("getCraftingFor".equals(method.getName())) {
                        return panes.equals(args[0]) ? ImmutableList.of(recipe) : ImmutableList.of();
                    }
                    return TestAeStacks.defaultValue(method.getReturnType());
                });
        IGrid grid = (IGrid) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{IGrid.class}, (proxy, method, args) -> {
                    if ("getCache".equals(method.getName()) && args[0] == ICraftingGrid.class) return crafting;
                    if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
                    if ("equals".equals(method.getName())) return proxy == args[0];
                    return method.invoke(storage, args);
                });
        for (int i = 0; i < 2; i++) {
            VMCraftingJob job = AE2VMCrafting.calculateJob(grid, AEItemKey.wrap(panes), 16, null)
                    .get(10, TimeUnit.SECONDS);
            assertFalse(job.isSimulation());
            assertEquals(16, job.getOutput().getStackSize());
            assertEquals(64, job.getStorageAtBeginning().findPrecise(glass).getStackSize());
            MECraftingInventory staging = new MECraftingInventory();
            staging.injectItems(glass.copy().setStackSize(64), Actionable.MODULATE);
            CraftingCPUCluster cpu = new CraftingCPUCluster(null, null);
            job.startCrafting(staging, cpu, null);
            assertEquals(58, staging.findPrecise(glass).getStackSize());
            assertEquals(6, cpu.getStackAmount(glass, CraftingItemList.STORAGE));
            assertEquals(16, cpu.getStackAmount(panes, CraftingItemList.PENDING));
        }
    }

    @Test void nativeCpuAcceptsItemJobAndStagesExactlySixItems() throws Exception {
        AtomicInteger callbacks = new AtomicInteger();
        ICraftingJob<IAEItemStack> job = job(64, callbacks);
        assertEquals(CraftingMode.STANDARD, job.getCraftingMode());
        assertSame(job, job.schedule().get());
        assertFalse(job.simulateFor(1));
        assertFalse(job.simulateFor(1));
        assertEquals(1, callbacks.get());
        assertEquals(64, job.getStorageAtBeginning().findPrecise(glass).getStackSize());
        CraftingCPUCluster cpu = new CraftingCPUCluster(null, null);
        assertTrue(job.supportsCPUCluster(cpu));
        MECraftingInventory staging = new MECraftingInventory();
        staging.injectItems(glass.copy().setStackSize(64), Actionable.MODULATE);
        job.startCrafting(staging, cpu, null);
        assertEquals(58, staging.findPrecise(glass).getStackSize());
        assertEquals(6, cpu.getStackAmount(glass, CraftingItemList.STORAGE));
        assertEquals(16, cpu.getStackAmount(panes, CraftingItemList.PENDING));
        assertEquals(64, job.getStorageAtBeginning().findPrecise(glass).getStackSize());
    }

    @Test void drainedAfterPreviewDoesNotLeavePartialCpuTasks() {
        VMCraftingJob job = job(64, new AtomicInteger());
        CraftingCPUCluster cpu = new CraftingCPUCluster(null, null);
        MECraftingInventory staging = new MECraftingInventory();
        staging.injectItems(glass.copy().setStackSize(4), Actionable.MODULATE);
        CraftBranchFailure e = assertThrows(CraftBranchFailure.class, () -> job.startCrafting(staging, cpu, null));
        assertEquals(2, e.getMissing().getStackSize());
        assertEquals(0, cpu.getStackAmount(glass, CraftingItemList.STORAGE));
        assertEquals(0, cpu.getStackAmount(panes, CraftingItemList.PENDING));
    }

    @Test @SuppressWarnings("unchecked")
    void previewShowsPartialStockAndDoesNotDoubleCountOutputs() {
        VMCraftingJob job = job(4, new AtomicInteger());
        assertTrue(job.isSimulation());
        assertFalse(job.supportsCPUCluster(new CraftingCPUCluster(null, null)));
        assertEquals(4, job.getStorageAtBeginning().findPrecise(glass).getStackSize());
        List<IAEStack<?>> rows = new ArrayList<>();
        IItemList<IAEStack<?>> list = (IItemList<IAEStack<?>>) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{IItemList.class}, (p, m, args) -> {
                    if (m.getName().startsWith("add")) rows.add((IAEStack<?>) args[0]);
                    return null;
                });
        job.populatePlan(list);
        assertEquals(6, rows.stream().mapToLong(IAEStack::getStackSize).sum());
        assertEquals(16, rows.stream().mapToLong(IAEStack::getCountRequestable).sum());
    }

    @Test void nonItemIngredientsMustNotDisappearFromARecipe() {
        IAEStack<?> fluid = (IAEStack<?>) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] { appeng.api.storage.data.IAEFluidStack.class },
                (p, m, args) -> TestAeStacks.defaultValue(m.getReturnType()));
        assertThrows(UnsupportedOperationException.class,
                () -> new V8PatternDetails(pattern(new IAEStack<?>[] {glass, fluid})));
    }

    @Test void packagedTargetIsExact() {
        String[] support = AE2VMAddon.readSupportTarget();
        assertNotNull(support);
        assertEquals("2.9.3".equals(support[0]) ? "rv3-beta-1104-GTNH" : "rv3-beta-1108-GTNH", support[1]);
        assertEquals(appeng.core.AEConfig.VERSION, support[1]);
        assertTrue(AE2VMAddon.VERSION.endsWith("+" + support[0] + "_ae2-" + support[1]));
        assertTrue(AE2VMAddon.matchesTarget(support[1], support[1]));
        assertFalse(AE2VMAddon.matchesTarget(support[1], "rv3-beta-695-GTNH"));
        assertFalse(AE2VMAddon.matchesTarget(support[1], support[1] + "-other"));
        assertFalse(AE2VMAddon.matchesTarget(support[1], null));
    }
}

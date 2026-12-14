package com.ae2vm.addon.bench;

import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.crafting.execution.CraftingCpuHelper;
import appeng.crafting.inv.ListCraftingInventory;
import com.ae2vm.addon.compiler.PatternCompiler;
import com.ae2vm.addon.vm.CraftingVM;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.ae2vm.addon.bench.BenchPatternDetails.InputSpec.fuzzy;
import static com.ae2vm.addon.bench.BenchPatternDetails.InputSpec.of;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CraftingCpuSubstitutionTest {
    private static final BenchAEKey SAND = key("sand");
    private static final BenchAEKey GLASS = key("glass");
    private static final BenchAEKey RED_GLASS = key("red_glass");
    private static final BenchAEKey COMPATIBLE_GLASS = key("compatible_glass");
    private static final BenchAEKey PANE = key("pane");
    private static final BenchAEKey OTHER_OUTPUT = key("other_output");

    @Test
    void cpuCanCraftPanesEvenIfAnotherPatternAcceptsRedGlass() {
        var stock = new HashMap<>(Map.of(SAND, 6L, RED_GLASS, 64L));
        var grid = new FakeBenchGrid(stock);
        var glass = new BenchPatternDetails(GLASS, 1, List.of(of(SAND, 1)));
        var panes = new BenchPatternDetails(PANE, 16, List.of(fuzzy(GLASS, 6, COMPATIBLE_GLASS)));
        ICraftingPlan plan = craftPanes(grid, stock, Map.of(GLASS, glass, PANE, panes));

        assertFalse(plan.simulation());
        var cpu = new ListCraftingInventory(key -> {});
        assertNull(CraftingCpuHelper.tryExtractInitialItems(plan, grid, cpu, IActionSource.empty()));
        for (long i = 0; i < plan.patternTimes().getOrDefault(glass, 0L); i++) {
            runOperation(glass, cpu);
        }
        runOperation(panes, cpu);

        assertEquals(6, plan.patternTimes().getOrDefault(glass, 0L).longValue());
        assertEquals(1, plan.patternTimes().getOrDefault(panes, 0L).longValue());
        assertEquals(0, plan.usedItems().get(RED_GLASS));
        assertEquals(64, stock.get(RED_GLASS).longValue());
        assertEquals(16, cpu.list.get(PANE));
    }

    @Test
    void cpuCanUseGlassAcceptedByPanePattern() {
        var stock = new HashMap<>(Map.of(COMPATIBLE_GLASS, 6L, RED_GLASS, 64L));
        var grid = new FakeBenchGrid(stock);
        var glass = new BenchPatternDetails(GLASS, 1, List.of(of(SAND, 1)));
        var panes = new BenchPatternDetails(PANE, 16, List.of(fuzzy(GLASS, 6, COMPATIBLE_GLASS)));
        ICraftingPlan plan = craftPanes(grid, stock, Map.of(GLASS, glass, PANE, panes));

        assertFalse(plan.simulation());
        var cpu = new ListCraftingInventory(key -> {});
        assertNull(CraftingCpuHelper.tryExtractInitialItems(plan, grid, cpu, IActionSource.empty()));
        runOperation(panes, cpu);

        assertEquals(0, plan.patternTimes().getOrDefault(glass, 0L).longValue());
        assertEquals(6, plan.usedItems().get(COMPATIBLE_GLASS));
        assertEquals(0, plan.usedItems().get(RED_GLASS));
        assertEquals(64, stock.get(RED_GLASS).longValue());
        assertEquals(16, cpu.list.get(PANE));
    }

    @Test
    void incompatibleRedGlassDoesNotMaskMissingLeaf() {
        var stock = new HashMap<>(Map.of(RED_GLASS, 64L));
        var grid = new FakeBenchGrid(stock);
        var panes = new BenchPatternDetails(PANE, 16, List.of(fuzzy(GLASS, 6, COMPATIBLE_GLASS)));
        ICraftingPlan plan = craftPanes(grid, stock, Map.of(PANE, panes));

        assertTrue(plan.simulation());
        assertEquals(6, plan.missingItems().get(GLASS));
        assertEquals(0, plan.usedItems().get(RED_GLASS));
    }

    private static ICraftingPlan craftPanes(FakeBenchGrid grid, Map<BenchAEKey, Long> stock,
            Map<AEKey, IPatternDetails> recipes) {
        // The unrelated sample is available on this grid and has its own substitutions.
        var unrelated = new BenchPatternDetails(OTHER_OUTPUT, 1, List.of(fuzzy(GLASS, 6, RED_GLASS)));
        PatternCompiler.compileIfAbsent(grid, unrelated);
        var vm = new CraftingVM(grid, recipes::get);
        var request = PatternCompiler.compileRequest(grid, recipes.get(PANE), 16);
        return vm.execute(request, new BenchSimulationState(stock));
    }

    private static void runOperation(IPatternDetails pattern, ListCraftingInventory cpu) {
        var outputs = new KeyCounter();
        var remainders = new KeyCounter();
        assertNotNull(CraftingCpuHelper.extractPatternInputs(pattern, cpu, null, outputs, remainders),
                () -> "CPU cannot dispatch " + pattern.getPrimaryOutput()
                        + " with clear=" + cpu.list.get(GLASS)
                        + ", compatible=" + cpu.list.get(COMPATIBLE_GLASS)
                        + ", red=" + cpu.list.get(RED_GLASS));
        for (var output : outputs) {
            cpu.insert(output.getKey(), output.getLongValue(), Actionable.MODULATE);
        }
        for (var remainder : remainders) {
            cpu.insert(remainder.getKey(), remainder.getLongValue(), Actionable.MODULATE);
        }
    }

    private static BenchAEKey key(String id) {
        return BenchAEKey.of("slot_isolation_" + id);
    }
}

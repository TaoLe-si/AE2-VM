package com.ae2vm.addon.bench;

import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.crafting.execution.CraftingCpuHelper;
import appeng.crafting.inv.ChildCraftingSimulationState;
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

class SharedSubstituteStockRegressionTest {
    @Test
    void reservesOneStackAcrossExactAndSubstitutableGlassInputs() {
        var output = BenchAEKey.of("shared_substitute_upgrades");
        var clearGlass = BenchAEKey.of("shared_substitute_clear_glass");
        var blueGlass = BenchAEKey.of("shared_substitute_blue_glass");
        var redGlass = BenchAEKey.of("shared_substitute_red_glass");
        var glassRaw = BenchAEKey.of("shared_substitute_glass_raw");
        var dye = BenchAEKey.of("shared_substitute_red_dye");
        var upgradePattern = new BenchPatternDetails(output, 1,
                List.of(of(redGlass, 1), fuzzy(clearGlass, 1, redGlass), fuzzy(blueGlass, 1, redGlass)));
        var clearGlassPattern = new BenchPatternDetails(clearGlass, 1, List.of(of(glassRaw, 1)));
        var blueGlassPattern = new BenchPatternDetails(blueGlass, 1, List.of(of(glassRaw, 1)));
        var redGlassPattern = new BenchPatternDetails(redGlass, 1, List.of(of(dye, 1)));
        Map<AEKey, IPatternDetails> patterns = Map.of(
                output, upgradePattern, clearGlass, clearGlassPattern, blueGlass, blueGlassPattern,
                redGlass, redGlassPattern);
        Map<BenchAEKey, Long> stock = new HashMap<>(Map.of(
                redGlass, 64L, glassRaw, 128L, dye, 128L));
        var grid = new FakeBenchGrid(stock);
        var vm = new CraftingVM(grid, patterns::get);
        PatternCompiler.compileIfAbsent(grid, upgradePattern);
        var request = PatternCompiler.compileRequest(grid, upgradePattern, 64);

        for (long redInStorage : new long[] { 64, 0, 128, 64 }) {
            stock.put(redGlass, redInStorage);
            stock.put(dye, redInStorage < 64 ? 128L : 0L);
            var inventory = new ChildCraftingSimulationState(new BenchSimulationState(stock));
            inventory.ignore(output);
            ICraftingPlan plan = vm.execute(request, inventory);

            long reservedRedGlass = plan.usedItems().get(redGlass);
            var cpuInventory = new ListCraftingInventory(key -> {});
            var extractionFailure = CraftingCpuHelper.tryExtractInitialItems(plan,
                    new FakeBenchGrid(new HashMap<>(stock)), cpuInventory, IActionSource.empty());
            assertTrue(reservedRedGlass <= redInStorage,
                    () -> "Requested " + reservedRedGlass + " red glass from a stock of " + redInStorage
                            + ", CPU extraction failure: " + extractionFailure);
            assertNull(extractionFailure, "The CPU must be able to extract the reserved ingredients");
            assertEquals(reservedRedGlass, cpuInventory.list.get(redGlass));
            assertFalse(plan.simulation(), () -> "A feasible order was marked incomplete with "
                    + redInStorage + " red glass in storage");
            assertEquals(64L, plan.patternTimes().getOrDefault(upgradePattern, 0L));

            if (redInStorage == 64) {
                var repeated = vm.execute(request, new BenchSimulationState(stock));
                assertEquals(64L, repeated.usedItems().get(redGlass));
                stock.put(blueGlass, 1L);
                var changed = vm.execute(request, new BenchSimulationState(stock));
                assertEquals(1L, changed.usedItems().get(blueGlass));
                stock.remove(blueGlass);
            }

            long redAvailable = reservedRedGlass + plan.patternTimes().getOrDefault(redGlassPattern, 0L);
            long clearAvailable = plan.usedItems().get(clearGlass)
                    + plan.patternTimes().getOrDefault(clearGlassPattern, 0L);
            long blueAvailable = plan.usedItems().get(blueGlass)
                    + plan.patternTimes().getOrDefault(blueGlassPattern, 0L);
            assertTrue(redAvailable >= 64,
                    () -> "The exact input requires 64 red glass but the plan provides " + redAvailable);
            assertTrue(redAvailable >= 64 + Math.max(0, 64 - clearAvailable) + Math.max(0, 64 - blueAvailable),
                    () -> "Glass inputs cannot be filled with red=" + redAvailable
                            + ", clear=" + clearAvailable + ", blue=" + blueAvailable);
            for (var producer : List.of(clearGlassPattern, blueGlassPattern, redGlassPattern)) {
                runOperations(producer, plan.patternTimes().getOrDefault(producer, 0L), cpuInventory);
            }
            runOperations(upgradePattern, 64, cpuInventory);
            assertEquals(64, cpuInventory.list.get(output));
        }
    }

    @Test
    void returnedGlassStillRequiresAnAvailableSeedOnCacheHit() {
        var glass = BenchAEKey.of("reusable_glass");
        var component = BenchAEKey.of("wrapped_component");
        var target = BenchAEKey.of("recycle_target");
        var wrap = new BenchPatternDetails(component, 1, List.of(of(glass, 1)));
        var unwrap = new BenchPatternDetails(target, 1, List.of(of(component, 2)),
                List.of(BenchPatternDetails.OutputSpec.of(glass, 2)), null);
        Map<AEKey, List<IPatternDetails>> recipes = Map.of(
                glass, List.of(unwrap), component, List.of(wrap), target, List.of(unwrap));
        var vm = new CraftingVM("glass-recycle", key -> recipes.get(key).get(0));
        vm.setAllPatternsResolver(recipes::get);
        var request = PatternCompiler.compileRequest(unwrap, 64);
        var full = Map.of(glass, 128L);
        var first = vm.execute(request, new BenchSimulationState(full));
        assertEquals(128, first.usedItems().get(glass));
        assertFalse(first.simulation());
        var warm = vm.execute(request, new BenchSimulationState(full));
        assertEquals(128, warm.usedItems().get(glass));
        assertEquals(0, warm.emittedItems().get(glass));
        var depleted = vm.execute(request, new BenchSimulationState(Map.of()));
        assertEquals(0, depleted.usedItems().get(glass));
        assertTrue(depleted.simulation());
    }

    private static void runOperations(IPatternDetails pattern, long times, ListCraftingInventory inventory) {
        for (long i = 0; i < times; i++) {
            var outputs = new KeyCounter();
            var remainders = new KeyCounter();
            assertNotNull(CraftingCpuHelper.extractPatternInputs(pattern, inventory, null, outputs, remainders),
                    () -> "Could not dispatch " + pattern.getPrimaryOutput() + " with " + inventory.list);
            for (var output : outputs) inventory.insert(output.getKey(), output.getLongValue(), Actionable.MODULATE);
            for (var remainder : remainders) {
                inventory.insert(remainder.getKey(), remainder.getLongValue(), Actionable.MODULATE);
            }
        }
    }
}

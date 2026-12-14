package com.ae2vm.addon.bench;

import com.ae2vm.addon.compiler.PatternCompiler;
import com.ae2vm.addon.vm.CraftingBytecode;
import com.ae2vm.addon.vm.CraftingVM;
import com.ae2vm.shim.api.crafting.IPatternDetails;
import com.ae2vm.shim.api.networking.crafting.ICraftingPlan;
import com.ae2vm.shim.api.stacks.AEKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import static com.ae2vm.addon.bench.BenchPatternDetails.InputSpec.fuzzy;
import static com.ae2vm.addon.bench.BenchPatternDetails.InputSpec.of;
import static org.junit.jupiter.api.Assertions.*;

public class GlassReservationTest {
    private final AEKey clear = BenchAEKey.of("clear_glass");
    private final AEKey red = BenchAEKey.of("red_glass");
    private final AEKey blue = BenchAEKey.of("blue_glass");
    private final AEKey sand = BenchAEKey.of("sand");
    private final AEKey dye = BenchAEKey.of("red_dye");
    private final AEKey output = BenchAEKey.of("glass_output");
    private final Map<AEKey, IPatternDetails> recipes = new HashMap<>();
    private final Map<AEKey, Long> stock = new HashMap<>();

    @BeforeEach
    public void reset() {
        PatternCompiler.clearCache();
        PatternCompiler.clearFuzzyGroups();
    }

    private IPatternDetails register(AEKey key, long n, BenchPatternDetails.InputSpec... inputs) {
        IPatternDetails pattern = new BenchPatternDetails(key, n, Arrays.asList(inputs));
        recipes.put(key, pattern);
        PatternCompiler.compileIfAbsent(pattern);
        return pattern;
    }

    private ICraftingPlan run(CraftingVM vm, CraftingBytecode request) {
        ICraftingPlan plan = vm.execute(request, new BenchSimulationState(stock));
        for (AEKey key : stock.keySet()) {
            assertTrue(BenchCompat.usedOf(plan, key) <= stock.get(key),
                    () -> "Overbooked " + BenchAEKey.id(key) + " requested="
                            + BenchCompat.usedOf(plan, key) + " stock=" + stock.get(key));
        }
        return plan;
    }

    @Test
    public void sharedStackReservedOnlyOnce() {
        IPatternDetails order = register(output, 1, of(red, 1), fuzzy(clear, 1, red), fuzzy(blue, 1, red));
        IPatternDetails clearRecipe = register(clear, 1, of(sand, 1));
        IPatternDetails blueRecipe = register(blue, 1, of(sand, 1));
        IPatternDetails redRecipe = register(red, 1, of(dye, 1));
        CraftingVM vm = new CraftingVM(new FakeBenchGrid(stock), recipes::get);
        CraftingBytecode request = PatternCompiler.compileRequest(order, 64);
        stock.put(sand, 128L);
        for (long inventory : new long[]{64, 0, 128, 64}) {
            stock.put(red, inventory);
            stock.put(dye, inventory < 64 ? 64L : 0L);
            ICraftingPlan plan = run(vm, request);
            assertFalse(plan.simulation());
            assertEquals(64L, plan.patternTimes().get(order).longValue());
            if (inventory == 64) {
                java.util.function.Function<AEKey, Long> read = k -> stock.getOrDefault(k, 0L);
                assertNotNull(vm.tryCachedPlan(request, read));
                stock.put(red, 63L);
                assertNull(vm.tryCachedPlan(request, read));
                stock.put(red, 65L);
                assertNull(vm.tryCachedPlan(request, read));
                stock.put(red, inventory);
                stock.put(blue, 1L);
                assertNull(vm.tryCachedPlan(request, read));
                stock.remove(blue);
                assertNotNull(vm.tryCachedPlan(request, read));
            }
            long clearCrafted = plan.patternTimes().getOrDefault(clearRecipe, 0L);
            long blueCrafted = plan.patternTimes().getOrDefault(blueRecipe, 0L);
            long redProvided = plan.patternTimes().getOrDefault(redRecipe, 0L) + BenchCompat.usedOf(plan, red);
            assertTrue(redProvided >= 64);
            assertEquals(192L, clearCrafted + blueCrafted + redProvided);
            assertEquals(clearCrafted + blueCrafted, BenchCompat.usedOf(plan, sand));
        }
    }

    private void checkPane(boolean producer, boolean compatible) {
        register(BenchAEKey.of("other"), 1, fuzzy(clear, 6, red));
        IPatternDetails pane = register(output, 16, fuzzy(clear, 6, blue));
        IPatternDetails glass = producer ? register(clear, 1, of(sand, 1)) : null;
        stock.put(red, 64L);
        stock.put(blue, compatible ? 6L : 0L);
        stock.put(sand, compatible ? 0L : 6L);
        CraftingVM vm = new CraftingVM(new FakeBenchGrid(stock), recipes::get);
        CraftingBytecode request = PatternCompiler.compileRequest(pane, 16);
        ICraftingPlan plan = run(vm, request);
        assertEquals(0L, BenchCompat.usedOf(plan, red));
        assertEquals(compatible ? 6L : 0L, BenchCompat.usedOf(plan, blue));
        assertEquals(!producer && !compatible, plan.simulation());
        if (producer) {
            assertEquals(compatible ? 0L : 6L, plan.patternTimes().getOrDefault(glass, 0L).longValue());
        } else {
            assertEquals(6L, BenchCompat.missingOf(plan, clear));
            stock.put(blue, 6L);
            ICraftingPlan filled = run(vm, request);
            assertFalse(filled.simulation());
            assertEquals(6L, BenchCompat.usedOf(filled, blue));
        }
    }

    @Test public void incompatibleStockRequiresProduction() { checkPane(true, false); }
    @Test public void compatibleAlternativeCanBeUsed() { checkPane(true, true); }
    @Test public void missingLeafIsRecheckedOnRefill() { checkPane(false, false); }
}

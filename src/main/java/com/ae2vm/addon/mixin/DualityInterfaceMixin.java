package com.ae2vm.addon.mixin;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.helpers.DualityInterface;

import com.ae2vm.addon.compiler.PatternCompiler;
import com.ae2vm.addon.config.AE2VMConfig;
import com.ae2vm.addon.v8.V8PatternDetails;

/** Precompile item patterns when a GTNH interface changes. */
@Mixin(value = DualityInterface.class, remap = false)
public abstract class DualityInterfaceMixin {

    @Shadow
    public List<ICraftingPatternDetails> craftingList;

    @Inject(method = "updateCraftingList", at = @At("TAIL"))
    private void vmUpdateCraftingList(CallbackInfo ci) {
        PatternCompiler.bumpPatternVersion();

        if (!AE2VMConfig.isProxyEnabled()) {
            return;
        }
        if (this.craftingList == null || this.craftingList.isEmpty()) {
            return;
        }

        int compiledCount = 0;
        for (ICraftingPatternDetails p : this.craftingList) {
            if (p == null) {
                continue;
            }
            // 概率样板不进 VM 字节码（合成时 AE2VMCrafting.craftingFor 会整单让回 AE2 原生）。
            // 这里只能 continue 不能抛：本方法注入在 updateCraftingList 的 TAIL，
            // 抛出去会直接炸掉 AE2 的合成接口。
            if (V8PatternDetails.isProbabilityPattern(p)) {
                continue;
            }
            V8PatternDetails wrapped;
            try {
                wrapped = new V8PatternDetails(p);
            } catch (UnsupportedOperationException nativePattern) {
                continue;
            }
            if (PatternCompiler.getCompiled(wrapped) == null) {
                PatternCompiler.compileIfAbsent(wrapped);
                compiledCount++;
            }
        }
        if (compiledCount > 0 && com.ae2vm.addon.config.AE2VMConfig.isDebugLogging()) {
            com.ae2vm.addon.AE2VMAddon.LOGGER.info("[AE2-VM] compiled " + compiledCount + " pattern(s) on GTNH interface refresh");
        }
    }
}

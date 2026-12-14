package com.ae2vm.addon.mixin;

import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Future;

import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.ae2vm.addon.compiler.PatternCompiler;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import appeng.api.config.CraftingMode;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingCallback;
import appeng.api.networking.crafting.ICraftingJob;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.hooks.TickHandler;
import appeng.me.cache.CraftingGridCache;
import com.ae2vm.addon.AE2VMAddon;
import com.ae2vm.addon.api.AE2VMCrafting;
import com.ae2vm.addon.config.AE2VMConfig;
import com.ae2vm.addon.v8.VMCraftingJob;
import com.ae2vm.addon.vm.VmMixinState;
import com.ae2vm.shim.api.stacks.AEItemKey;

/** Both five-argument entry points delegate to this method on GTNH 1104 and 1108. */
@Mixin(value = CraftingGridCache.class, remap = false)
public abstract class CraftingGridCacheMixin {
    // Other providers (including GT machines) also rebuild the grid's pattern list.
    @Inject(method = "setPatternsFromCraftingMethods()V", at = @At("TAIL"), require = 0)
    private void vmRecipesRebuilt(CallbackInfo ci) {
        if (AE2VMConfig.isProxyEnabled()) PatternCompiler.bumpPatternVersion();
    }

    @Inject(method = "beginCraftingJob(Lnet/minecraft/world/World;Lappeng/api/networking/IGrid;Lappeng/api/networking/security/BaseActionSource;Lappeng/api/storage/data/IAEStack;Lappeng/api/config/CraftingMode;ZLappeng/api/networking/crafting/ICraftingCallback;)Ljava/util/concurrent/Future;",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void vmBeginCraftingJob(World world, IGrid grid, BaseActionSource source, IAEStack<?> stack,
            CraftingMode mode, boolean liteMode, ICraftingCallback callback,
            CallbackInfoReturnable<Future<ICraftingJob>> cir) {
        if (!AE2VMConfig.isProxyEnabled() || VmMixinState.isVmFallback()
                || world == null || grid == null || source == null || mode != CraftingMode.STANDARD
                || liteMode || !(stack instanceof IAEItemStack) || stack.getStackSize() <= 0) return;

        try {
            AEItemKey key = AEItemKey.wrap((IAEItemStack) stack);
            if (key == null) return;
            CompletableFuture<VMCraftingJob> future =
                    AE2VMCrafting.calculateJob(grid, key, stack.getStackSize(), callback);
            if (future.isCompletedExceptionally() && !future.isCancelled()) return;
            CompletableFuture<ICraftingJob> job = future.thenApply(result -> {
                if (callback != null) TickHandler.INSTANCE.registerCraftingSimulation(world, result);
                return (ICraftingJob) result;
            }).handle((result, error) -> {
                if (error == null) return result;
                Throwable cause = error;
                while (cause instanceof CompletionException && cause.getCause() != null) cause = cause.getCause();
                if (cause instanceof CancellationException) throw (CancellationException) cause;
                if (AE2VMConfig.isDebugLogging()) AE2VMAddon.LOGGER.debug("[AE2-VM] Native fallback", cause);
                VmMixinState.setVmFallback(true);
                try {
                    return ((CraftingGridCache) (Object) this)
                            .beginCraftingJob(world, grid, source, stack, mode, liteMode, callback).get();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new CancellationException("Interrupted while switching to AE2");
                } catch (java.util.concurrent.ExecutionException failed) {
                    throw new CompletionException(failed.getCause());
                } finally {
                    VmMixinState.clearVmFallback();
                }
            });
            cir.setReturnValue(job);
        } catch (RuntimeException error) {
            // A top-level pattern can opt out before an asynchronous job exists.
            if (AE2VMConfig.isDebugLogging()) AE2VMAddon.LOGGER.debug("[AE2-VM] Native request", error);
        }
    }
}

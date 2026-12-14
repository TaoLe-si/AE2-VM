package com.ae2vm.addon.v8;

import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

import com.ae2vm.shim.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;

/** Adapts item-only GTNH patterns to the VM's input slot model. */
public final class V8PatternDetails implements IPatternDetails {

    private final ICraftingPatternDetails delegate;
    private final IInput[] inputs;
    private final IAEStack[] outputs;

    public V8PatternDetails(ICraftingPatternDetails delegate) {
        this.delegate = delegate;

        if (delegate.isInputOnly()) throw new UnsupportedOperationException("Input-only pattern");
        // The legacy getCondensedInputs() can hide fluid inputs on modern GTNH.
        // Preserve the complete pattern or delegate the entire request to AE2.
        IAEStack<?>[] rawInputs = delegate.getCondensedAEInputs();
        IAEStack<?>[] rawOutputs = delegate.getCondensedAEOutputs();
        if (rawInputs == null || rawOutputs == null || rawOutputs.length == 0) {
            throw new UnsupportedOperationException("Incomplete pattern");
        }
        this.inputs = new IInput[rawInputs.length];
        for (int i = 0; i < rawInputs.length; i++) {
            if (!(rawInputs[i] instanceof IAEItemStack)
                    || ((IAEItemStack) rawInputs[i]).getItem() instanceof appeng.items.misc.ItemTunnelPattern) {
                throw new UnsupportedOperationException("Native input type or tunnel pattern");
            }
            this.inputs[i] = new V8Input(delegate, (IAEItemStack) rawInputs[i]);
        }
        for (IAEStack<?> output : rawOutputs) {
            if (!(output instanceof IAEItemStack)) throw new UnsupportedOperationException("Native output type");
        }
        this.outputs = rawOutputs.clone();
    }

    /** The wrapped v8 pattern — needed when handing craft counts to the v8 crafting CPU. */
    public ICraftingPatternDetails getDelegate() {
        return this.delegate;
    }

    /** Unwraps the v8 delegate of {@code p}, or {@code null} if {@code p} is not v8-backed. */
    public static ICraftingPatternDetails unwrap(IPatternDetails p) {
        return p instanceof V8PatternDetails ? ((V8PatternDetails) p).delegate : null;
    }

    /** 探测结果按**类**缓存：一次合成要问上百个样板，反射查方法表不能重复付。 */
    private static final java.util.Map<Class<?>, Boolean> PROBABILITY_PATTERN =
            new java.util.concurrent.ConcurrentHashMap<Class<?>, Boolean>();

    /**
     * {@code p} 是不是**概率样板**（整合包里 statpatterns 那类第三方 {@code ICraftingPatternDetails}）。
     *
     * <p>WHY 必须让路而不是"降级支持"：这类样板每次运行的产出是概率性的，跑几次由它自己的
     * {@code plannedAttempts(requiredSuccesses)} 决定 —— statpatterns 是 mixin 进 AE2 **v2 计算器**
     * （{@code CraftableItemResolver$CraftFromPatternTask}，GTNH 的标准计算路径）把那里的
     * {@code Platform.ceilDiv} 换成放大次数的。我们的 VM 只会按 {@code ceil(请求/单次产出)} 算
     * {@code times}，接手就等于把放大那一层**静默丢掉**：p=0.8 要 10 个货它只排 13→10 次运行，
     * 机器少跑、货出不够，还被我们记成"缺料"。所以命中就整单交回 AE2 原生（那条路径上它的 mixin 生效）。
     *
     * <p>判据用它自带的公开标记方法 {@code isProbabilityPattern()}，不按类名匹配 ——
     * 我们不编译它的依赖（不能 {@code instanceof}），而类名字符串会在它改名/改包时静默失效。
     */
    public static boolean isProbabilityPattern(ICraftingPatternDetails p) {
        if (p == null) {
            return false;
        }
        final Class<?> c = p.getClass();
        final Boolean known = PROBABILITY_PATTERN.get(c);
        if (known != null) {
            return known.booleanValue();
        }
        boolean probability = false;
        try {
            final java.lang.reflect.Method m = c.getMethod("isProbabilityPattern");
            if (m.getParameterTypes().length == 0 && m.getReturnType() == boolean.class) {
                m.setAccessible(true);
                probability = Boolean.TRUE.equals(m.invoke(p));
            }
        } catch (Throwable ignored) {
            // 没有这个标记方法（AE2 自家样板都是）= 不是概率样板
        }
        PROBABILITY_PATTERN.put(c, Boolean.valueOf(probability));
        return probability;
    }

    @Override
    public ItemStack copyDefinition() {
        ItemStack pattern = this.delegate.getPattern();
        // rv4 的 ItemStack 没有 EMPTY（1.12 才加），空栈就是 null。
        return pattern == null ? null : pattern.copy();
    }

    @Override
    public IInput[] getInputs() {
        return this.inputs;
    }

    @Override
    public IAEStack[] getOutputs() {
        return this.outputs;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof V8PatternDetails)) {
            return false;
        }
        return this.delegate.equals(((V8PatternDetails) obj).delegate);
    }

    @Override
    public int hashCode() {
        return this.delegate.hashCode();
    }

    @Override
    public String toString() {
        return "V8PatternDetails[" + this.delegate + "]";
    }

    private static final class V8Input implements IInput {

        private final ICraftingPatternDetails delegate;
        private final IAEItemStack template;

        V8Input(ICraftingPatternDetails delegate, IAEItemStack template) {
            this.delegate = delegate;
            this.template = template;
        }

        @Override
        public IAEStack[] getPossibleInputs() {
            // GTNH validates substitutes against a world and a slot index. Use
            // only the exact template here. Unresolved substitutions go to AE2.
            IAEItemStack copy = template.copy();
            copy.setStackSize(1L);
            return new IAEStack[]{copy};
        }

        @Override
        public long getMultiplier() {
            return this.template.getStackSize();
        }

        @Override
        public boolean isValid(IAEStack input, World level) {
            if (!(input instanceof IAEItemStack)) {
                return false;
            }
            IAEItemStack is = (IAEItemStack) input;
            if (this.template.equals(is)) {
                return true;
            }
            if (this.delegate.canSubstitute()) {
                for (IAEStack candidate : getPossibleInputs()) {
                    if (candidate != null && candidate.equals(input)) {
                        return true;
                    }
                }
            }
            return false;
        }

        @Override
        public IAEStack getContainerItem(IAEStack template) {
            if (!(template instanceof IAEItemStack)) {
                return null;
            }
            // rv4 的 IAEItemStack 没有那个拿 ItemStack 的方法，要栈本身取；
            // 且 1.10.2 的 ItemStack 既没有 EMPTY 也没有 isEmpty() —— 空栈就是 null。
            ItemStack stack = ((IAEItemStack) template).getItemStack();
            if (stack == null) {
                return null;
            }
            // 1.10.2 的容器在 Item 上，且带参的 hasContainerItem(ItemStack)/getContainerItem(ItemStack)
            // 两个重载在 stable_29 里确实存在（javap 实测），直接用。
            ItemStack container = stack.getItem().hasContainerItem(stack)
                    ? stack.getItem().getContainerItem(stack) : null;
            if (container == null) {
                return null;
            }
            IAEItemStack key = appeng.util.item.AEItemStack.create(container);
            if (key == null) {
                return null;
            }
            key.setStackSize(1);
            return key;
        }
    }
}

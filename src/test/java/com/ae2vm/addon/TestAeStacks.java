package com.ae2vm.addon;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import appeng.api.config.FuzzyMode;
import appeng.api.networking.IGrid;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;

/**
 * GTNH 的离线物品和网络夹具。物品身份由物品实例和 damage 决定，数量独立记账。
 * 原生 CPU 测试使用 AE2 自己的合成事务和栈类型注册表。
 */
public final class TestAeStacks {
    // Native AE2 stack types initialize test stacks from Blocks.fire and
    // Items.water_bucket. Populate those vanilla registries before first use.
    static {
        net.minecraft.block.Block.registerBlocks();
        net.minecraft.item.Item.registerItems();
    }

    /** 假栈的 identity 记账（Proxy 带不了字段）。 */
    private static final Map<Object, String> IDS =
            Collections.synchronizedMap(new java.util.IdentityHashMap<Object, String>());

    private TestAeStacks() {
    }

    /** {@code id} 是物品名（同时决定 {@code getItem()} 返回哪个 Item），damage 是 meta。 */
    public static IAEItemStack stack(String id, int damage, long size) {
        return new BenchItemStack(id + ':' + damage, item(id), damage, size);
    }

    /** 该栈的 identity（{@code 物品:damage}），非本类造的栈返回 null。 */
    public static String identity(Object stackOrNull) {
        if (stackOrNull instanceof BenchItemStack) {
            return ((BenchItemStack) stackOrNull).identity();
        }
        return stackOrNull == null ? null : IDS.get(stackOrNull);
    }

    public static String idOf(IAEStack s) {
        String k = identity(s);
        return k == null ? "?" : k.substring(0, k.indexOf(':'));
    }

    public static int damageOf(IAEStack s) {
        String k = identity(s);
        return k == null ? -1 : Integer.parseInt(k.substring(k.indexOf(':') + 1));
    }

    /** 与 {@code appeng.util.item.ItemList} 同语义的最小实现（只支持 item 通道）。 */
    public static IItemList<IAEItemStack> newItemList() {
        return new BenchItemList();
    }

    private static final class BenchItemList implements IItemList<IAEItemStack> {
        @Override public appeng.api.storage.data.IAEStackType<IAEItemStack> getStackType() {
            return appeng.util.item.AEItemStackType.ITEM_STACK_TYPE;
        }
        private final Map<String, IAEItemStack> byIdentity = new LinkedHashMap<String, IAEItemStack>();

        private IAEItemStack recordFor(IAEItemStack in) {
            String k = identity(in);
            if (k == null) {
                throw new IllegalArgumentException("栈不是 TestAeStacks 造的: " + in);
            }
            IAEItemStack cur = byIdentity.get(k);
            if (cur == null) {
                cur = in.empty();
                byIdentity.put(k, cur);
            }
            return cur;
        }

        @Override
        public void add(IAEItemStack stack) {
            if (stack != null) recordFor(stack).add(stack);
        }

        @Override
        public void addStorage(IAEItemStack stack) {
            if (stack != null) {
                recordFor(stack).incStackSize(stack.getStackSize());
            }
        }

        @Override
        public void addCrafting(IAEItemStack stack) {
            if (stack != null) {
                recordFor(stack).setCraftable(true);
            }
        }

        @Override
        public void addRequestable(IAEItemStack stack) {
            if (stack != null) {
                IAEItemStack entry = recordFor(stack);
                entry.incCountRequestable(stack.getCountRequestable());
                entry.setCountRequestableCrafts(entry.getCountRequestableCrafts() + stack.getCountRequestableCrafts());
            }
        }

        @Override
        public IAEItemStack findPrecise(IAEItemStack stack) {
            String k = identity(stack);
            return k == null ? null : byIdentity.get(k);
        }

        @Override
        public Collection<IAEItemStack> findFuzzy(IAEItemStack input, FuzzyMode fuzzy) {
            String k = identity(input);
            List<IAEItemStack> out = new ArrayList<IAEItemStack>();
            if (k == null) {
                return out;
            }
            String item = k.substring(0, k.indexOf(':'));
            for (Map.Entry<String, IAEItemStack> e : byIdentity.entrySet()) {
                if (e.getKey().substring(0, e.getKey().indexOf(':')).equals(item)) {
                    out.add(e.getValue());
                }
            }
            return out;
        }

        @Override
        public boolean isEmpty() {
            return byIdentity.isEmpty();
        }

        @Override
        public int size() {
            return byIdentity.size();
        }

        @Override
        public void resetStatus() {
            // 本替身不记 status
        }

        @Override
        public Iterator<IAEItemStack> iterator() {
            return new ArrayList<IAEItemStack>(byIdentity.values()).iterator();
        }

        @Override
        public IAEItemStack getFirstItem() {
            Iterator<IAEItemStack> it = byIdentity.values().iterator();
            return it.hasNext() ? it.next() : null;
        }
    }

    // ------------------------------------------------------------------
    // Item / ItemStack
    // ------------------------------------------------------------------

    /**
     * 网络键替身：{@code CraftingVM.ensureRealStockSnapshot()} 走的是
     * {@code IGrid.getCache(IStorageGrid) → getItemInventory().getStorageList()}。
     * 不接上这条，{@code realStockOf()} 恒为 0，"库存感知的子合成"那段
     * （{@code CraftingVM} 的 primaryStock/substituteStock 分支）就与生产行为不同 ——
     * 那等于测的是另一个程序。
     */
    public static Object benchGrid(final Map<String, Long> amounts) {
        Object monitor = Proxy.newProxyInstance(IMEMonitor.class.getClassLoader(),
                new Class<?>[]{IMEMonitor.class}, new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method m, Object[] args) {
                        if ("getStorageList".equals(m.getName())) {
                            // 每次现取：第 2 轮补进原料后，realStockOf 必须看得到新库存
                            IItemList<IAEItemStack> snap = newItemList();
                            for (Map.Entry<String, Long> e : amounts.entrySet()) {
                                if (e.getValue().longValue() > 0L) {
                                    snap.addStorage(fromIdentity(e.getKey(), e.getValue().longValue()));
                                }
                            }
                            return snap;
                        }
                        return defaultValue(m.getReturnType());
                    }
                });
        Object storageGrid = Proxy.newProxyInstance(
                appeng.api.networking.storage.IStorageGrid.class.getClassLoader(),
                new Class<?>[]{appeng.api.networking.storage.IStorageGrid.class},
                new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method m, Object[] args) {
                        // v8(uel) is getInventory(channel); rv4 IStorageGrid extends
                        // IStorageMonitorable, so the item inventory method is getItemInventory().
                        // Missing this branch made the proxy answer via fallback (null) and the
                        // VM then saw an empty network: every stock-borne unit got re-planned as craft.
                        if ("getInventory".equals(m.getName())
                                || "getItemInventory".equals(m.getName())) {
                            return monitor;
                        }
                        return defaultValue(m.getReturnType());
                    }
                });
        return Proxy.newProxyInstance(IGrid.class.getClassLoader(), new Class<?>[]{IGrid.class},
                new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method m, Object[] args) {
                        if ("getCache".equals(m.getName())) {
                            Class<?> c = (Class<?>) args[0];
                            return c != null && c.isInstance(storageGrid) ? storageGrid : null;
                        }
                        return defaultValue(m.getReturnType());
                    }
                });
    }

    /** {@code 物品:damage} → 假栈（与 {@link #identity} 互逆）。 */
    public static IAEItemStack fromIdentity(String identity, long size) {
        int i = identity.lastIndexOf(':');
        return stack(identity.substring(0, i), Integer.parseInt(identity.substring(i + 1)), size);
    }

    private static final Map<String, net.minecraft.item.Item> ITEMS =
            new LinkedHashMap<String, net.minecraft.item.Item>();

    static synchronized net.minecraft.item.Item item(String id) {
        net.minecraft.item.Item it = ITEMS.get(id);
        if (it == null) {
            it = new net.minecraft.item.Item().setUnlocalizedName("tile.ae2vm:" + id);
            ITEMS.put(id, it);
        }
        return it;
    }

    /** 生成与测试物品和 metadata 对应的原版 ItemStack。 */
    static net.minecraft.item.ItemStack mcStack(String id, int damage, long size) {
        try {
            return new net.minecraft.item.ItemStack(item(id), (int) Math.min(size, 64L), damage);
        } catch (Throwable t) {
            return null;
        }
    }

    static Object defaultValue(Class<?> t) {
        if (!t.isPrimitive()) {
            return null;
        }
        if (t == boolean.class) {
            return Boolean.FALSE;
        }
        if (t == long.class) {
            return Long.valueOf(0L);
        }
        if (t == int.class) {
            return Integer.valueOf(0);
        }
        return null;
    }
}

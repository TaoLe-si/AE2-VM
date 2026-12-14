package appeng.core;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

import appeng.api.IAppEngApi;
import appeng.api.definitions.IDefinitions;
import appeng.api.definitions.IItemDefinition;
import appeng.api.definitions.IItems;
import appeng.api.storage.IStorageHelper;
import com.google.common.base.Optional;

/**
 * ⚠ **只存在于 test 源码集的替身**（不是产品代码，也不进产物 jar）。
 *
 * <p>{@code appeng.api.AEApi} 的静态初始化会 {@code Class.forName("appeng.core.Api")}
 * 再取它的 {@code INSTANCE} 字段；真身 {@code Api.INSTANCE = MainAppEng.getInstance()}
 * 需要完整 mod 引导（AEConfig/Loader/Registry），在没有 MC 引导的单测 JVM 里必炸
 * （实测 {@code ExceptionInInitializerError}）。
 *
 * <p>GTNH 的 AEStack 初始化时会查找用于显示的样板图标。离线测试中物品未注册，图标为空。
 * 物品表适配测试物品，混合栈表和流体表使用原生实现。CPU 和合成事务由 AE2 本身处理。
 */
public final class Api {

    public static final IAppEngApi INSTANCE = (IAppEngApi) Proxy.newProxyInstance(
            IAppEngApi.class.getClassLoader(), new Class<?>[]{IAppEngApi.class},
            new Handler());

    private Api() {
    }

    private static <T> T definition(Class<T> type, String method, Object result) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, m, args) -> method.equals(m.getName()) ? result : defaultValue(m.getReturnType())));
    }

    private static final IDefinitions DEFINITIONS = definition(IDefinitions.class, "items",
            definition(IItems.class, "encodedPattern",
                    definition(IItemDefinition.class, "maybeStack", Optional.absent())));

    private static final class Handler implements InvocationHandler {
        @Override
        public Object invoke(Object proxy, Method m, Object[] args) {
            if ("storage".equals(m.getName())) {
                return STORAGE;
            }
            if ("definitions".equals(m.getName())) {
                return DEFINITIONS;
            }
            return defaultValue(m.getReturnType());
        }
    }

    private static final IStorageHelper STORAGE = (IStorageHelper) Proxy.newProxyInstance(
            IStorageHelper.class.getClassLoader(), new Class<?>[]{IStorageHelper.class},
            new InvocationHandler() {
                @Override
                public Object invoke(Object proxy, Method m, Object[] args) {
                    switch (m.getName()) {
                        case "createItemList":
                        case "createPrimitiveItemList":
                        case "createSortedItemList":
                            return com.ae2vm.addon.TestAeStacks.newItemList();
                        case "createAEStackList":
                            return new appeng.util.item.IAEStackList();
                        case "createFluidList":
                            return new appeng.util.item.FluidList();
                    }
                    return defaultValue(m.getReturnType());
                }
            });

    private static Object defaultValue(Class<?> t) {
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

package com.ae2vm.addon;

import com.ae2vm.addon.config.AE2VMConfig;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.ModContainer;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * AE2 VM Crafting Accelerator - Main Mod Class
 *
 * Replaces AE2's recursive crafting calculation with a stack-based virtual machine.
 *
 * PERFORMANCE IMPROVEMENTS:
 * 1. Patterns are compiled ONCE to flat bytecode (no per-request recursion)
 * 2. Execution is simple linear bytecode interpretation (O(n) not O(recursion depth))
 * 3. No stack overflow for deep crafting trees (37+ patterns deep)
 * 4. No repeated pattern lookups during calculation
 * 5. VM instances are cached and reused
 *
 * Architecture:
 * - PatternCompiler: traverses pattern tree ONCE, inlines all sub-patterns
 * - CraftingBytecode: flat, serializable instruction list
 * - CraftingVM: stack-based interpreter, executes bytecode in tight loop
 * - Mixin: hooks into CraftingGridCache.beginCraftingJob / CraftingCPUCluster.submitJob
 *           / DualityInterface.updateCraftingList
 *
 * <p>本 fork 的代码基座是 1.10.2 fork（v9 API shim + rv4 后端桥），FML 生命周期用 1.7.10 那一代
 * 的 API：{@code IEventBus} / {@code FMLJavaModLoadingContext} / {@code ModList} /
 * {@code ForgeConfigSpec} / {@code forgespi.language.IModInfo} 全不存在（都是 1.13+ 的），
 * 所以这里走 {@code @Mod(modid=...)} + {@code @Mod.EventHandler} + {@code Loader} +
 * {@code Configuration}，包名是 {@code cpw.mods.fml}。
 *
 * <p>mixin 的引导由整合包里的 UniMixins 提供：gtnhgradle 在 manifest 里写了
 * {@code TweakClass: org.spongepowered.asm.launch.MixinTweaker} +
 * {@code MixinConfigs: mixins.ae2vm.json}，所以既不需要 1.10.2 那份自带 coremod
 * （{@code AE2VMCoreMod} 在本 fork 已删），也不能在 mod 构造期再注册一次同一份配置。
 */
@Mod(modid = AE2VMAddon.MOD_ID, name = AE2VMAddon.MOD_NAME, version = AE2VMAddon.VERSION,
        acceptedMinecraftVersions = "[1.7.10]",
        dependencies = "required-after:appliedenergistics2")
public class AE2VMAddon {
    public static final String MOD_ID = "ae2vm";
    public static final String MOD_NAME = "AE2 VM";
    public static final String VERSION = "1.14.1";

    // ⚠️ Logger 选型（MIGRATION-PATTERNS §6，每个 MC 版本都不同）：
    //   1.20.x  → com.mojang.logging.LogUtils.getLogger()      （launcher 自带 com.mojang:logging）
    //   1.18.x  → org.slf4j.LoggerFactory.getLogger(...)         （launcher 自带 slf4j-api + log4j-slf4j18-impl）
    //   1.16.x / 1.12.2 → org.apache.logging.log4j.LogManager.getLogger(...)  ← 本 fork
    // 1.12.2 的启动器只有 log4j 1.2 / log4j-core，既没有 slf4j-api 也没有 mojang-logging。
    public static final Logger LOGGER = LogManager.getLogger(MOD_NAME);

    /**
     * Mods by this author (fish1145 / fish_dan — DataEnergistics family) that are NOT
     * allowed to run together with AE2VMAddon. When any of these is loaded, AE2VMAddon
     * deliberately crashes the game at startup. Remove any of these to continue.
     * Note: mekenergistics (通用数据 / Mek Energistics) and soulplied_energistics
     * (Soulplied Energistics, by Buuz135) are no longer blocked — they are compatible.
     */
    private static final Set<String> BLOCKED_MOD_IDS = new HashSet<>(Arrays.asList(
        "data_energistics"       // DataEnergistics — authors: fish_dan, QiuYe, TedXenon (confirmed)
    ));

    /** 运行模式: 'crash'(默认) → 检测到该作者 mod 游戏闪退；'warn' → 只警告不闪退。 */
    private final String blockedMode = readBlockedMode();

    /**
     * 本 jar 的**支持范围**由构建期写进产物的 {@code ae2vm/support.txt} 给出，不在这里写常量
     * —— 那样会有第二个真相源。这个文件是 Gradle 按 GTNH 整合包清单（elytra-conventions，
     * {@code elytra.manifest.version}）展开出来的：清单说 2.8.4 带
     * {@code rv3-beta-695-GTNH}，支持范围就是它。
     *
     * <p>为什么必须钉到具体一版：GTNH 的 AE2 是自家分支、发版极密（rv3-beta-695 是 2025-12-07，
     * 2026-09-20 已经 rv3-beta-1070），而且中间做过**不兼容重构** —— {@code ICraftingJob} 在
     * 701~708 之间被泛型化成 {@code ICraftingJob<StackType extends IAEStack<StackType>>}
     * （700 还是裸接口、708 已带类型参数），我们整层 shim/桥接是按"非泛型 IAEItemStack"写的；
     * 同时 695→1070 期间三个挂载点各自都有几十次提交（CraftingGridCache 16 /
     * CraftingCPUCluster 30 / DualityInterface 31），带 {@code CraftingMode} 的那个
     * {@code beginCraftingJob} 重载到 1070 已经从 6 参变成 7 参（多一个 {@code boolean liteMode}）。
     */
    private static final String SUPPORT_TARGET_RESOURCE = "/ae2vm/support.txt";

    public AE2VMAddon() {
        checkBlockedMods(); // crash（或 warn）if a blocked author mod is loaded
        // 启动横幅日志已移除（v1.10.8）——仅保留计算耗时日志，见 CraftingCPUClusterMixin / CraftingVM。
        // AE2 支持范围的检查**不在这里**做：构造期 mod 列表还没填完（同 checkBlockedMods 的
        // "re-check once the mod list is fully populated"），问不到 AE2 版本就会被判成"不支持"
        // 而永久关掉 VM。放到 preInit。
    }

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        // 1.12.2 的配置读写发生在预初始化：config/AE2VM.cfg（Forge 原生 Configuration，
        // 对应 1.16+ 各 fork 的 config/ae2vm-common.toml）。
        AE2VMConfig.load(event.getSuggestedConfigurationFile());
        checkBlockedMods(); // re-check once the mod list is fully populated
        enforceAe2SupportRange(); // 版本不在实测区间 → VM 让路给 AE2 原生（不闪退）
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        if (AE2VMConfig.isDebugLogging()) {
            LOGGER.info("[AE2-VM] Config loaded from config/AE2VM.cfg (proxy.enabled={})",
                    AE2VMConfig.isProxyEnabled());
        }
        // AdvancedAE 兼容确认（只打印一次）：AdvancedAE 只接管 submitJob 的 CPU 分配层，
        // 我们的规划层仍由 VM 计算 —— 装了 AdvancedAE 也走我们的算法。
        // 这里直接同步调用：logCompatibilityIfPresent() 只读 isLoaded() + 打一条日志，
        // 不碰游戏状态、没有线程亲和性要求。
        com.ae2vm.addon.compat.advancedae.AdvancedAECompat.logCompatibilityIfPresent();
    }

    private void checkBlockedMods() {
        String foundId = null;
        String foundName = null;
        try {
            List<ModContainer> active = Loader.instance().getActiveModList();
            if (active != null) {
                for (ModContainer container : active) {
                    String id = container == null ? null : container.getModId();
                    if (id != null && BLOCKED_MOD_IDS.contains(id)) {
                        foundId = id;
                        foundName = container.getName();
                        break;
                    }
                }
            }
        } catch (Throwable t) {
            LOGGER.warn("[AE2-VM] Could not scan mod list: {}", t.toString());
        }
        if (foundId != null) {
            if ("warn".equalsIgnoreCase(blockedMode)) {
                // 无针对检测版：只警告，不闪退
                LOGGER.warn("[AE2-VM] 检测到该作者的 mod '{}' ({}) —— 无针对检测版：仅警告，不闪退", foundId, foundName);
                LOGGER.warn("[AE2-VM] Detected blocked author mod '{}' ({}) — warn mode: NOT crashing.", foundId, foundName);
                return;
            }
            LOGGER.error("[AE2-VM] 检测到该作者的 mod '{}' ({}) —— 游戏闪退", foundId, foundName);
            LOGGER.error("[AE2-VM] Detected blocked author mod '{}' ({}) — crashing on purpose.", foundId, foundName);
            throw new RuntimeException(
                "AE2VMAddon refuses to run with mod '" + foundId + "' (" + foundName
                + ") — mods by this author (fish1145/fish_dan) are incompatible. Remove the mod and restart.");
        }
    }

    /**
     * 实际加载的 AE2 与本 jar 的构建目标（{@value #SUPPORT_TARGET_RESOURCE}）不一致时，
     * 把 VM 代理整个关掉：合成退回 AE2 原生递归计算，功能完好、只是没有加速。
     *
     * <p>为什么不用 {@code @Mod(dependencies="required-after:appliedenergistics2@[rv3-beta-695-GTNH]")}
     * 让 FML 拦：AE2 的版本串不是数字版本，FML 1.7.10 的 {@code VersionRange} 对它只能按字符串比，
     * {@code rv3-beta-1070} 会被判成小于 {@code rv3-beta-695} —— 一旦写错就是"版本明明对却装不上"，
     * 而这个坑本地起不了游戏、验证不了。所以范围自己读、自己执行。
     *
     * <p>为什么是"让路"而不是像 {@link #BLOCKED_MOD_IDS} 那样闪退：版本漂移是整合包升级的常态，
     * 把一个纯加速器降级成"不加速"是无损的，闪退则是把整个整合包锁死。
     */
    private void enforceAe2SupportRange() {
        String found = null;
        try {
            List<ModContainer> active = Loader.instance().getActiveModList();
            if (active != null) {
                for (ModContainer container : active) {
                    if (container != null && "appliedenergistics2".equals(container.getModId())) {
                        found = container.getVersion();
                        break;
                    }
                }
            }
        } catch (Throwable t) {
            LOGGER.warn("[AE2-VM] 读取 AE2 版本失败，按不支持处理: {}", t.toString());
        }
        String[] target = readSupportTarget();
        String gtnh = target == null ? "未知" : target[0];
        String want = target == null ? null : target[1];
        int wantBeta = ae2BetaNumber(want);
        if (wantBeta >= 0 && wantBeta == ae2BetaNumber(found)) {
            LOGGER.info("[AE2-VM] AE2 {} 与本 jar 的构建目标一致 (GTNH {})", found, gtnh);
            return;
        }
        AE2VMConfig.setAe2OutOfRange(true);
        LOGGER.error("[AE2-VM] 本 jar 是为 GTNH " + gtnh + " / AE2 " + want + " 构建的，"
                + "实际加载的 AE2 是 " + found + " —— 不在支持范围内。"
                + "GTNH 的 AE2 分支改动很大（rv3-beta-701~708 之间把 ICraftingJob 泛型化了），"
                + "VM 加速已自动关闭，合成走 AE2 原生计算，功能不受影响。"
                + "要恢复加速，请换与本整合包同版本的 AE2 VM 构建。");
    }

    /**
     * 读 {@value #SUPPORT_TARGET_RESOURCE} → {@code {gtnh, ae2}}；读不到或没有 {@code ae2=} 行返回 null。
     *
     * <p>没展开时 {@code ae2} 会是字面量 {@code ${ae2Version}}，{@link #ae2BetaNumber} 取不到数字
     * → 判为不支持。宁可关掉加速，也不能拿没验证过的版本跑。
     */
    static String[] readSupportTarget() {
        try (InputStream in = AE2VMAddon.class.getResourceAsStream(SUPPORT_TARGET_RESOURCE)) {
            if (in == null) {
                return null;
            }
            String gtnh = null;
            String ae2 = null;
            for (String line : readAll(in, StandardCharsets.UTF_8).split("\\R")) {
                final String s = line.trim();
                if (s.startsWith("gtnh=")) {
                    gtnh = s.substring(5).trim();
                } else if (s.startsWith("ae2=")) {
                    ae2 = s.substring(4).trim();
                }
            }
            return ae2 == null || ae2.isEmpty() ? null : new String[]{gtnh, ae2};
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * 从 AE2 版本串里取 {@code ...-beta-<n>...} 的那个 {@code n}；取不到返回 -1（= 不支持）。
     *
     * <p>⚠ 必须锚在 {@code "beta-"} 上再取数字，**不能取第一段连续数字** ——
     * {@code "rv3-beta-695-GTNH"} 的第一段数字是 {@code rv3} 的那个 {@code 3}。
     * 锚定后可同时兼容 {@code -GTNH}/{@code -pre}/{@code -1.7.10} 这类后缀。
     */
    static int ae2BetaNumber(String version) {
        if (version == null) {
            return -1;
        }
        final int mark = version.indexOf("beta-");
        if (mark < 0) {
            return -1;
        }
        int start = mark + "beta-".length();
        int end = start;
        while (end < version.length() && Character.isDigit(version.charAt(end))) {
            end++;
        }
        if (end == start) {
            return -1;
        }
        try {
            return Integer.parseInt(version.substring(start, end));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * 从打包进 jar 的 /ae2vm/blockedmode.txt 读取运行模式（crash/warn），
     * 由构建时 -PblockedMode=... 决定，默认 crash。故意闪退的是游戏运行时，不是编译器。
     */
    private static String readBlockedMode() {
        try (InputStream in = AE2VMAddon.class.getResourceAsStream("/ae2vm/blockedmode.txt")) {
            if (in != null) {
                // (Java 8) InputStream#readAllBytes 是 Java 9+，必须自己读。
                String mode = readAll(in, StandardCharsets.UTF_8).trim();
                if ("crash".equalsIgnoreCase(mode) || "warn".equalsIgnoreCase(mode)) {
                    return mode.toLowerCase();
                }
            }
        } catch (Exception e) {
            LOGGER.warn("[AE2-VM] Could not read blockedmode.txt, defaulting to crash: {}", e.toString());
        }
        return "crash";
    }

    /** (Java 8) {@code InputStream#readAllBytes} 的等价实现。 */
    private static String readAll(InputStream in, java.nio.charset.Charset cs) throws java.io.IOException {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int r;
        while ((r = in.read(buf)) > 0) {
            bos.write(buf, 0, r);
        }
        return new String(bos.toByteArray(), cs);
    }
}

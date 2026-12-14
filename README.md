# AE2 VM · Minecraft 1.7.10 · GTNH · AE2 1104 / 1108

**简体中文** · [English](README_en.md)　|　`1.7.10-gtnh-latest`　|　[LGPL-3.0](LICENSE)

AE2 VM 缩短从 AE2 终端下单到看到材料清单的等待时间。它把样板编译成指令，用栈式虚拟机计算多层配方，并在库存和样板仍然匹配时复用计划。机器加工、物品传输和合成 CPU 的执行速度仍由原有设备决定。

## 选择安装包

| 插件版本 | Minecraft | 加载器 | AE2 构建目标 | Java 字节码 |
|---|---|---|---|---|
| 1.14.2 | 1.7.10 | Forge 10.13.4.1614 | rv3-beta-1104-GTNH / rv3-beta-1108-GTNH | 8 |

| 现有环境 | 对应插件 |
|---|---|
| GTNH 2.9.3 · 1104 | `ae2vm-nodetect-1.14.2_forge_1.7.10_gtnh+2.9.3_ae2-rv3-beta-1104-GTNH.jar` |
| AE2 1108 | `ae2vm-nodetect-1.14.2_forge_1.7.10_gtnh+standalone_ae2-rv3-beta-1108-GTNH.jar` |

GTNH 2.9.3 原配 AE2 为 1104。只有已单独升级到 1108 的实例才选 standalone 包。两版都依赖整合包的 UniMixins。启动时插件会核对完整 AE2 版本号，版本不符时关闭 VM。

标准纯物品订单由 VM 规划，扣料和任务合并交给原生 CPU。混合流体、隧道、概率样板、轻量模式和忽略缺料模式走 AE2。VM 订单显示材料清单，暂不提供 V2 合成树。

[整合包清单](https://raw.githubusercontent.com/GTNewHorizons/DreamAssemblerXXL/master/releases/manifests/2.9.3.json) · [AE2 1104](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/releases/tag/rv3-beta-1104-GTNH) · [AE2 1108](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/releases/tag/rv3-beta-1108-GTNH)

## 安装与启用

1. 核对 Minecraft、加载器和 AE2 版本，保留 AE2 本体。联机时让服主确认运行合成计算的一端也已更新。
2. 退出游戏或停服，移出旧的 `ae2vm` 和 `ae2vm-nodetect`，只放一个匹配的插件 JAR 到 `mods/`。源码包、开发包和分发 ZIP 都不用放进去。
3. 重启后在模组列表确认 `ae2vm` 版本。打开 ME 终端，用已有样板下一个小订单，核对材料和计划产量后再提交。

上面列出的 `nodetect` 包采用 `warn` 模式。检测到 `data_energistics` 时会记录警告并继续启动。

## 1.14.2 修复了什么

**同一份库存只能预留一次。** 例如，64 次合成每次需要 1 个指定红玻璃，另有 2 个槽位也接受红玻璃。三个槽位合计需要 192 个玻璃。网络里只有 64 个红玻璃时，计划先满足指定槽位，另外 128 个由其他合规材料或配方补足。材料不足时显示缺口。

**替代规则按样板槽位生效。** 即使另一张样板接受红玻璃，玻璃板样板也只能使用自己允许的原料。补货、改变候选库存或更新样板后，旧计划需要重新核对。

两版各通过 244 项离线测试。另用 UniMixins 0.3.1 对两版正式 AE2 分别检查了 3 个注入点。[原生 CPU 测试](src/test/java/com/ae2vm/addon/GtnhCraftingJobTest.java)覆盖 64 个玻璃扣去 6 个后剩 58 个、待产 16 个玻璃板，以及预览后仅剩 4 个时报告缺少 2 个。

**离线回归用例**　[GlassReservationTest](src/test/java/com/ae2vm/addon/bench/GlassReservationTest.java)

这些用例使用模拟网络和测试样板，验证库存预留及候选匹配。结果仅覆盖离线场景，整合包内的机器吞吐和服务器 TPS 需另行测量。

## 配置与排查

首次运行后，编辑 `config/ae2vm.cfg` 的 `general` 区块。

```text
general {
    B:proxyEnabled=true
    B:debugLogging=false
}
```

- **取料失败或任务停住**　核对出错样板每个槽位允许的替代品、当前库存和其他订单的占用。修改样板后重新下单，已提交的任务不会自动改写。
- **对比原生计算**　将 `proxyEnabled` 设为 `false`，重启后用相同库存再下单。恢复加速时改回 `true`。
- **提交问题**　临时打开 `debugLogging` 并重启，复现一次后关闭。请在 [Issues](https://github.com/TaoLe-si/AE2-VM/issues) 附上版本、样板截图、库存、下单数量及脱敏后的 `logs/latest.log` 相关片段。

## 从源码构建

用 JDK 25 启动 Gradle，并为测试准备 JDK 8。默认目标为 1108。[构建目标](targets.properties) 决定插件版本后缀。构建会从 GTNH Maven 解析 dev 包，也可以把对应的 `appliedenergistics2-rv3-beta-<编号>-GTNH-dev.jar` 放在 `libs/`，或用 `-Pae2DevJar=路径` 指定。

```bat
gradlew.bat -Pae2Beta=1104 gtnhTest assemble
gradlew.bat -Pae2Beta=1108 gtnhTest assemble
```

构建产物位于 `build/libs/`。

代码入口　[PatternCompiler](src/main/java/com/ae2vm/addon/compiler/PatternCompiler.java) · [CraftingVM](src/main/java/com/ae2vm/addon/vm/CraftingVM.java) · [CraftingGridCacheMixin](src/main/java/com/ae2vm/addon/mixin/CraftingGridCacheMixin.java)

## 其他版本

| 加载器 | 源码分支 |
|---|---|
| NeoForge | [26.1.2](https://github.com/TaoLe-si/AE2-VM/tree/26.1.2-neoforge) · [1.21.1](https://github.com/TaoLe-si/AE2-VM/tree/1.21.1-neoforge) |
| Forge 1.17–1.20 | [1.20.1](https://github.com/TaoLe-si/AE2-VM/tree/1.20.1-forge) · [1.20.1 GTL](https://github.com/TaoLe-si/AE2-VM/tree/1.20.1-gtl) · [1.19.3](https://github.com/TaoLe-si/AE2-VM/tree/1.19.3-forge) · [1.19.2](https://github.com/TaoLe-si/AE2-VM/tree/1.19.2-forge) · [1.18.2](https://github.com/TaoLe-si/AE2-VM/tree/1.18.2-forge) · [1.18.1](https://github.com/TaoLe-si/AE2-VM/tree/1.18.1-forge) · [1.17.1](https://github.com/TaoLe-si/AE2-VM/tree/1.17.1-forge) |
| Forge 1.15–1.16 | [1.16.5](https://github.com/TaoLe-si/AE2-VM/tree/1.16.5-forge) · [1.16.4](https://github.com/TaoLe-si/AE2-VM/tree/1.16.4-forge) · [1.16.3](https://github.com/TaoLe-si/AE2-VM/tree/1.16.3-forge) · [1.16.2](https://github.com/TaoLe-si/AE2-VM/tree/1.16.2-forge) · [1.16.1](https://github.com/TaoLe-si/AE2-VM/tree/1.16.1-forge) · [1.15.2](https://github.com/TaoLe-si/AE2-VM/tree/1.15.2-forge) |
| 早期版本 | [1.12.2 Nova](https://github.com/TaoLe-si/AE2-VM/tree/1.12.2-nova) · [1.10.2](https://github.com/TaoLe-si/AE2-VM/tree/1.10.2-forge) · [1.7.10 GTNH 2.8.4](https://github.com/TaoLe-si/AE2-VM/tree/1.7.10-gtnh) · **1.7.10 GTNH · AE2 1104 / 1108** |

[Tao](https://github.com/TaoLe-si) · [AE2 VM](https://github.com/TaoLe-si/AE2-VM) · [LGPL-3.0](LICENSE)

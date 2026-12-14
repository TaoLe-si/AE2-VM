# AE2 VM · Minecraft 1.19.3 · Forge

**简体中文** · [English](README_en.md)　|　`1.19.3-forge`　|　[LGPL-3.0](LICENSE)

AE2 VM 缩短从 AE2 终端下单到看到材料清单的等待时间。它把样板编译成指令，用栈式虚拟机计算多层配方，并在库存和样板仍然匹配时复用计划。机器加工、物品传输和合成 CPU 的执行速度仍由原有设备决定。

## 选择安装包

| 插件版本 | Minecraft | 加载器 | AE2 构建目标 | Java 字节码 |
|---|---|---|---|---|
| 1.14.2 | 1.19.3 | Forge 44.1.0 | 13.0.10-beta | 17 |

**对应文件**　`ae2vm-nodetect-1.14.2_forge_1.19.3.jar`

此分支按 AE2 13.0.10-beta 的接口构建。相邻版本 [1.19.2 Forge](https://github.com/TaoLe-si/AE2-VM/tree/1.19.2-forge) 使用不同的 AE2 主版本。未注册的第三方请求方由 AE2 原生规划。

## 安装与启用

1. 核对 Minecraft、加载器和 AE2 版本，保留 AE2 本体。联机时让服主确认运行合成计算的一端也已更新。
2. 退出游戏或停服，移出旧的 `ae2vm` 和 `ae2vm-nodetect`，只放一个匹配的插件 JAR 到 `mods/`。源码包、开发包和分发 ZIP 都不用放进去。
3. 重启后在模组列表确认 `ae2vm` 版本。打开 ME 终端，用已有样板下一个小订单，核对材料和计划产量后再提交。

上面列出的 `nodetect` 包采用 `warn` 模式。检测到 `data_energistics` 时会记录警告并继续启动。

## 1.14.2 修复了什么

**同一份库存只能预留一次。** 例如，64 次合成每次需要 1 个指定红玻璃，另有 2 个槽位也接受红玻璃。三个槽位合计需要 192 个玻璃。网络里只有 64 个红玻璃时，计划先满足指定槽位，另外 128 个由其他合规材料或配方补足。材料不足时显示缺口。

**替代规则按样板槽位生效。** 即使另一张样板接受红玻璃，玻璃板样板也只能使用自己允许的原料。补货、改变候选库存或更新样板后，旧计划需要重新核对。

**离线回归用例**　[SharedSubstituteStockRegressionTest](src/test/java/com/ae2vm/addon/bench/SharedSubstituteStockRegressionTest.java) · [CraftingCpuSubstitutionTest](src/test/java/com/ae2vm/addon/bench/CraftingCpuSubstitutionTest.java)

这些用例用测试库存和样板检查计算结果，并通过对应 AE2 的 CPU 取料代码验证派发。结果仅覆盖离线场景，整合包内的机器吞吐和服务器 TPS 需另行测量。

## 配置与排查

首次运行后，编辑 `config/ae2vm-common.toml` 顶层的两个选项。

```toml
proxyEnabled = true
debugLogging = false
```

- **取料失败或任务停住**　核对出错样板每个槽位允许的替代品、当前库存和其他订单的占用。修改样板后重新下单，已提交的任务不会自动改写。
- **对比原生计算**　将 `proxyEnabled` 设为 `false`，重启后用相同库存再下单。恢复加速时改回 `true`。
- **提交问题**　临时打开 `debugLogging` 并重启，复现一次后关闭。请在 [Issues](https://github.com/TaoLe-si/AE2-VM/issues) 附上版本、样板截图、库存、下单数量及脱敏后的 `logs/latest.log` 相关片段。

## 从源码构建

按 [构建脚本](build.gradle) 放置 `libs/appliedenergistics2-forge-13.0.10-beta.jar`。同时准备脚本中列出的 ASM 9.3 组件。编译兼容类需要 Thunderbolt 的 API，请把 `compileOnly` 路径改为本机对应 JAR。先检查 [gradle.properties](gradle.properties) 中的本机路径和代理设置。

```bat
gradlew.bat -PblockedMode=warn test reobfJar
```

构建产物位于 `build/libs/`。

代码入口　[PatternCompiler](src/main/java/com/ae2vm/addon/compiler/PatternCompiler.java) · [CraftingVM](src/main/java/com/ae2vm/addon/vm/CraftingVM.java) · [CraftingServiceMixin](src/main/java/com/ae2vm/addon/mixin/CraftingServiceMixin.java)

## 其他版本

| 加载器 | 源码分支 |
|---|---|
| NeoForge | [26.1.2](https://github.com/TaoLe-si/AE2-VM/tree/26.1.2-neoforge) · [1.21.1](https://github.com/TaoLe-si/AE2-VM/tree/1.21.1-neoforge) |
| Forge 1.17–1.20 | [1.20.1](https://github.com/TaoLe-si/AE2-VM/tree/1.20.1-forge) · [1.20.1 GTL](https://github.com/TaoLe-si/AE2-VM/tree/1.20.1-gtl) · **1.19.3** · [1.19.2](https://github.com/TaoLe-si/AE2-VM/tree/1.19.2-forge) · [1.18.2](https://github.com/TaoLe-si/AE2-VM/tree/1.18.2-forge) · [1.18.1](https://github.com/TaoLe-si/AE2-VM/tree/1.18.1-forge) · [1.17.1](https://github.com/TaoLe-si/AE2-VM/tree/1.17.1-forge) |
| Forge 1.15–1.16 | [1.16.5](https://github.com/TaoLe-si/AE2-VM/tree/1.16.5-forge) · [1.16.4](https://github.com/TaoLe-si/AE2-VM/tree/1.16.4-forge) · [1.16.3](https://github.com/TaoLe-si/AE2-VM/tree/1.16.3-forge) · [1.16.2](https://github.com/TaoLe-si/AE2-VM/tree/1.16.2-forge) · [1.16.1](https://github.com/TaoLe-si/AE2-VM/tree/1.16.1-forge) · [1.15.2](https://github.com/TaoLe-si/AE2-VM/tree/1.15.2-forge) |
| 早期版本 | [1.12.2 Nova](https://github.com/TaoLe-si/AE2-VM/tree/1.12.2-nova) · [1.10.2](https://github.com/TaoLe-si/AE2-VM/tree/1.10.2-forge) · [1.7.10 GTNH 2.8.4](https://github.com/TaoLe-si/AE2-VM/tree/1.7.10-gtnh) · [1.7.10 GTNH · AE2 1104 / 1108](https://github.com/TaoLe-si/AE2-VM/tree/1.7.10-gtnh-latest) |

[Tao](https://github.com/TaoLe-si) · [AE2 VM](https://github.com/TaoLe-si/AE2-VM) · [LGPL-3.0](LICENSE)

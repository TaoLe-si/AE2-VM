# AE2 VM · Minecraft 1.21.1 · NeoForge

[简体中文](README.md) · **English**  |  `1.21.1-neoforge`  |  [LGPL-3.0](LICENSE)

AE2 VM targets the wait between requesting an autocraft in Applied Energistics 2 and seeing the material list. It compiles patterns into instructions, evaluates nested recipes on a stack and reuses plans while their stock and patterns still match. Machines, item transport and the crafting CPU keep their usual execution speeds.

## Choose a build

| Addon | Minecraft | Loader | AE2 build target | Java bytecode |
|---|---|---|---|---|
| 1.14.2 | 1.21.1 | NeoForge 21.1.169 | 19.2.17 | 21 |

**Filename**  `ae2vm-nodetect-1.14.2_neoforge_1.21.1.jar`

Use this branch for ATM10 To the Sky on Minecraft 1.21.1 with NeoForge. The glass regression models a report from ATM10SKY 2.4.0. Machines can still consume stock between preview and submission, causing a genuine shortage.

## Installation

1. Match Minecraft, the loader and AE2. Keep AE2 installed. In multiplayer, coordinate the update with the server owner so the instance doing the calculation is updated.
2. Close the game or stop the server. Move older `ae2vm` and `ae2vm-nodetect` files out of `mods/` and add one matching addon JAR. Leave source JARs, dev JARs and distribution ZIPs out.
3. Restart and check the `ae2vm` version in the mod list. Request a small craft from a known pattern in the ME terminal and check the ingredients and output before submitting.

The listed `nodetect` build uses `warn` mode. It logs a warning and continues startup if it detects `data_energistics`.

## What changed in 1.14.2

**Shared stock is reserved once.** Consider 64 crafts with one slot requiring red glass and two more that accept it. The order needs 192 glass blocks. With 64 red glass in storage, the planner gives those to the exact slot. Other valid ingredients or recipes must cover the remaining 128. Any shortfall is reported.

**Substitution is scoped to the pattern slot.** A pane recipe can only use its own valid inputs, even when another pattern accepts red glass. Replenishing stock, changing a candidate quantity or editing a pattern triggers a new check before reuse.

On one machine, repeated planning for the mixed order above took a median 52.53 µs in 1.14.1 and 7.82 µs in 1.14.2. An isolated pane cache lookup took 14.32 ns and 15.01 ns respectively. Each version used three JVMs, five warm-up batches and eleven measured batches per run. The old mixed plan could not execute, so these figures measure planning only.

**Offline regression tests**  [SharedSubstituteStockRegressionTest](src/test/java/com/ae2vm/addon/bench/SharedSubstituteStockRegressionTest.java) · [CraftingCpuSubstitutionTest](src/test/java/com/ae2vm/addon/bench/CraftingCpuSubstitutionTest.java)

These cases use test inventories and patterns and exercise the matching AE2 CPU withdrawal code. Machine throughput and server TPS require separate in-game measurements.

## Configuration and troubleshooting

After the first launch, edit these top-level keys in `config/ae2vm-common.toml`.

```toml
proxyEnabled = true
debugLogging = false
```

- **Withdrawal failure or stalled job**  Check substitutes on the affected slots, current stock and competing jobs. Submit a fresh request after changing patterns. Existing CPU jobs keep their original plans.
- **Compare with AE2**  Set `proxyEnabled` to `false`, restart and repeat with the same stock. Restore `true` to re-enable acceleration.
- **Report an issue**  Temporarily enable `debugLogging`, restart, reproduce once and turn it off. Include versions, pattern screenshots, stock, requested quantity and a redacted excerpt from `logs/latest.log` in [Issues](https://github.com/TaoLe-si/AE2-VM/issues).

## Build from source

Use JDK 21. Optional paths can be set with `-PmodsCopyDir` and `-PthunderboltJarPath`. The full `build` task triggers cleanup and copying to a mods directory. The command below keeps the output in the project.

```bat
gradlew.bat -PblockedMode=warn test jar
```

Build output is in `build/libs/`.

Source guide  [PatternCompiler](src/main/java/com/ae2vm/addon/compiler/PatternCompiler.java) · [CraftingVM](src/main/java/com/ae2vm/addon/vm/CraftingVM.java) · [CraftingServiceMixin](src/main/java/com/ae2vm/addon/mixin/CraftingServiceMixin.java)

## Other versions

| Loader | Source branches |
|---|---|
| NeoForge | [26.1.2](https://github.com/TaoLe-si/AE2-VM/blob/26.1.2-neoforge/README_en.md) · **1.21.1** |
| Forge 1.17–1.20 | [1.20.1](https://github.com/TaoLe-si/AE2-VM/blob/1.20.1-forge/README_en.md) · [1.20.1 GTL](https://github.com/TaoLe-si/AE2-VM/blob/1.20.1-gtl/README_en.md) · [1.19.3](https://github.com/TaoLe-si/AE2-VM/blob/1.19.3-forge/README_en.md) · [1.19.2](https://github.com/TaoLe-si/AE2-VM/blob/1.19.2-forge/README_en.md) · [1.18.2](https://github.com/TaoLe-si/AE2-VM/blob/1.18.2-forge/README_en.md) · [1.18.1](https://github.com/TaoLe-si/AE2-VM/blob/1.18.1-forge/README_en.md) · [1.17.1](https://github.com/TaoLe-si/AE2-VM/blob/1.17.1-forge/README_en.md) |
| Forge 1.15–1.16 | [1.16.5](https://github.com/TaoLe-si/AE2-VM/blob/1.16.5-forge/README_en.md) · [1.16.4](https://github.com/TaoLe-si/AE2-VM/blob/1.16.4-forge/README_en.md) · [1.16.3](https://github.com/TaoLe-si/AE2-VM/blob/1.16.3-forge/README_en.md) · [1.16.2](https://github.com/TaoLe-si/AE2-VM/blob/1.16.2-forge/README_en.md) · [1.16.1](https://github.com/TaoLe-si/AE2-VM/blob/1.16.1-forge/README_en.md) · [1.15.2](https://github.com/TaoLe-si/AE2-VM/blob/1.15.2-forge/README_en.md) |
| Legacy | [1.12.2 Nova](https://github.com/TaoLe-si/AE2-VM/blob/1.12.2-nova/README_en.md) · [1.10.2](https://github.com/TaoLe-si/AE2-VM/blob/1.10.2-forge/README_en.md) · [1.7.10 GTNH 2.8.4](https://github.com/TaoLe-si/AE2-VM/blob/1.7.10-gtnh/README_en.md) · [1.7.10 GTNH · AE2 1104 / 1108](https://github.com/TaoLe-si/AE2-VM/blob/1.7.10-gtnh-latest/README_en.md) |

[Tao](https://github.com/TaoLe-si) · [AE2 VM](https://github.com/TaoLe-si/AE2-VM) · [LGPL-3.0](LICENSE)

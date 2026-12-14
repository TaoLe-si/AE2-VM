# AE2 VM · Minecraft 1.7.10 · GTNH · AE2 1104 / 1108

[简体中文](README.md) · **English**  |  `1.7.10-gtnh-latest`  |  [LGPL-3.0](LICENSE)

AE2 VM targets the wait between requesting an autocraft in Applied Energistics 2 and seeing the material list. It compiles patterns into instructions, evaluates nested recipes on a stack and reuses plans while their stock and patterns still match. Machines, item transport and the crafting CPU keep their usual execution speeds.

## Choose a build

| Addon | Minecraft | Loader | AE2 build target | Java bytecode |
|---|---|---|---|---|
| 1.14.2 | 1.7.10 | Forge 10.13.4.1614 | rv3-beta-1104-GTNH / rv3-beta-1108-GTNH | 8 |

| Installed AE2 | Matching addon |
|---|---|
| GTNH 2.9.3 · 1104 | `ae2vm-nodetect-1.14.2_forge_1.7.10_gtnh+2.9.3_ae2-rv3-beta-1104-GTNH.jar` |
| AE2 1108 | `ae2vm-nodetect-1.14.2_forge_1.7.10_gtnh+standalone_ae2-rv3-beta-1108-GTNH.jar` |

GTNH 2.9.3 ships with AE2 1104. Select the standalone build only if your instance already runs 1108. Both builds use the pack’s UniMixins. A mismatched AE2 version disables the VM at startup.

The VM plans standard item orders. AE2 handles withdrawals and job merging. Fluid inputs, tunnel and probability patterns, lite mode and ignore-missing mode stay with AE2. VM orders support list previews only. The V2 crafting tree is unavailable.

[Pack manifest](https://raw.githubusercontent.com/GTNewHorizons/DreamAssemblerXXL/master/releases/manifests/2.9.3.json) · [AE2 1104](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/releases/tag/rv3-beta-1104-GTNH) · [AE2 1108](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/releases/tag/rv3-beta-1108-GTNH)

## Installation

1. Match Minecraft, the loader and AE2. Keep AE2 installed. In multiplayer, coordinate the update with the server owner so the instance doing the calculation is updated.
2. Close the game or stop the server. Move older `ae2vm` and `ae2vm-nodetect` files out of `mods/` and add one matching addon JAR. Leave source JARs, dev JARs and distribution ZIPs out.
3. Restart and check the `ae2vm` version in the mod list. Request a small craft from a known pattern in the ME terminal and check the ingredients and output before submitting.

The listed `nodetect` build uses `warn` mode. It logs a warning and continues startup if it detects `data_energistics`.

## What changed in 1.14.2

**Shared stock is reserved once.** Consider 64 crafts with one slot requiring red glass and two more that accept it. The order needs 192 glass blocks. With 64 red glass in storage, the planner gives those to the exact slot. Other valid ingredients or recipes must cover the remaining 128. Any shortfall is reported.

**Substitution is scoped to the pattern slot.** A pane recipe can only use its own valid inputs, even when another pattern accepts red glass. Replenishing stock, changing a candidate quantity or editing a pattern triggers a new check before reuse.

Each target passed 244 offline tests. UniMixins 0.3.1 also applied all three hooks to each production AE2 JAR. [Native CPU tests](src/test/java/com/ae2vm/addon/GtnhCraftingJobTest.java) check that withdrawing 6 of 64 glass leaves 58 with 16 panes pending. If stock drops to 4 after preview, the job reports a shortage of 2.

**Offline regression tests**  [GlassReservationTest](src/test/java/com/ae2vm/addon/bench/GlassReservationTest.java)

These tests use a simulated network and patterns to check reservations and candidate matching. Machine throughput and server TPS require separate in-game measurements.

## Configuration and troubleshooting

After the first launch, edit the `general` section in `config/ae2vm.cfg`.

```text
general {
    B:proxyEnabled=true
    B:debugLogging=false
}
```

- **Withdrawal failure or stalled job**  Check substitutes on the affected slots, current stock and competing jobs. Submit a fresh request after changing patterns. Existing CPU jobs keep their original plans.
- **Compare with AE2**  Set `proxyEnabled` to `false`, restart and repeat with the same stock. Restore `true` to re-enable acceleration.
- **Report an issue**  Temporarily enable `debugLogging`, restart, reproduce once and turn it off. Include versions, pattern screenshots, stock, requested quantity and a redacted excerpt from `logs/latest.log` in [Issues](https://github.com/TaoLe-si/AE2-VM/issues).

## Build from source

Run Gradle with JDK 25 and provide a JDK 8 toolchain for tests. The default target is 1108. [Build targets](targets.properties) control the version suffix. Gradle resolves the dev artifact from GTNH Maven. Alternatively, place the matching `appliedenergistics2-rv3-beta-<number>-GTNH-dev.jar` in `libs/` or specify `-Pae2DevJar=path`.

```bat
gradlew.bat -Pae2Beta=1104 gtnhTest assemble
gradlew.bat -Pae2Beta=1108 gtnhTest assemble
```

Build output is in `build/libs/`.

Source guide  [PatternCompiler](src/main/java/com/ae2vm/addon/compiler/PatternCompiler.java) · [CraftingVM](src/main/java/com/ae2vm/addon/vm/CraftingVM.java) · [CraftingGridCacheMixin](src/main/java/com/ae2vm/addon/mixin/CraftingGridCacheMixin.java)

## Other versions

| Loader | Source branches |
|---|---|
| NeoForge | [26.1.2](https://github.com/TaoLe-si/AE2-VM/blob/26.1.2-neoforge/README_en.md) · [1.21.1](https://github.com/TaoLe-si/AE2-VM/blob/1.21.1-neoforge/README_en.md) |
| Forge 1.17–1.20 | [1.20.1](https://github.com/TaoLe-si/AE2-VM/blob/1.20.1-forge/README_en.md) · [1.20.1 GTL](https://github.com/TaoLe-si/AE2-VM/blob/1.20.1-gtl/README_en.md) · [1.19.3](https://github.com/TaoLe-si/AE2-VM/blob/1.19.3-forge/README_en.md) · [1.19.2](https://github.com/TaoLe-si/AE2-VM/blob/1.19.2-forge/README_en.md) · [1.18.2](https://github.com/TaoLe-si/AE2-VM/blob/1.18.2-forge/README_en.md) · [1.18.1](https://github.com/TaoLe-si/AE2-VM/blob/1.18.1-forge/README_en.md) · [1.17.1](https://github.com/TaoLe-si/AE2-VM/blob/1.17.1-forge/README_en.md) |
| Forge 1.15–1.16 | [1.16.5](https://github.com/TaoLe-si/AE2-VM/blob/1.16.5-forge/README_en.md) · [1.16.4](https://github.com/TaoLe-si/AE2-VM/blob/1.16.4-forge/README_en.md) · [1.16.3](https://github.com/TaoLe-si/AE2-VM/blob/1.16.3-forge/README_en.md) · [1.16.2](https://github.com/TaoLe-si/AE2-VM/blob/1.16.2-forge/README_en.md) · [1.16.1](https://github.com/TaoLe-si/AE2-VM/blob/1.16.1-forge/README_en.md) · [1.15.2](https://github.com/TaoLe-si/AE2-VM/blob/1.15.2-forge/README_en.md) |
| Legacy | [1.12.2 Nova](https://github.com/TaoLe-si/AE2-VM/blob/1.12.2-nova/README_en.md) · [1.10.2](https://github.com/TaoLe-si/AE2-VM/blob/1.10.2-forge/README_en.md) · [1.7.10 GTNH 2.8.4](https://github.com/TaoLe-si/AE2-VM/blob/1.7.10-gtnh/README_en.md) · **1.7.10 GTNH · AE2 1104 / 1108** |

[Tao](https://github.com/TaoLe-si) · [AE2 VM](https://github.com/TaoLe-si/AE2-VM) · [LGPL-3.0](LICENSE)

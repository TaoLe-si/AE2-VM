# AE2 VM 1.14.2 · GTNH · Minecraft 1.7.10

按已安装的 Applied Energistics 2 版本选一个插件。安装前退出游戏，服务端请在停服后操作。移出旧版 ae2vm，再将选中的一个 ae2vm JAR 放入 mods。联机时请与服主确认服务端采用同一版本。

| 已安装的 AE2 | 应选的插件文件名结尾 |
|---|---|
| GTNH 2.9.3 自带的 rv3-beta-1104-GTNH | gtnh+2.9.3_ae2-rv3-beta-1104-GTNH.jar |
| 单独安装的 rv3-beta-1108-GTNH | gtnh+standalone_ae2-rv3-beta-1108-GTNH.jar |

GTNH 2.9.3 默认保留原配的 AE2 1104 即可。单独升级 AE2 可能牵涉其他附属模组的依赖。standalone 表示单独针对 AE2 1108 构建，仍需要对应的 AE2、Forge 和 UniMixins 环境。GTNH 2.8.4 继续使用原有的 2.8.4 专版。

压缩包只包含两个供选择的加速插件及说明、校验值。请勿把压缩包、两个插件或带 -dev、-sources 的开发文件一起放进 mods。完成加载后可在 latest.log 搜索 [AE2-VM] 并核对 AE2 版本。若运行时检查发现 AE2 版本不匹配，插件会关闭 VM 加速。

## 合成范围

标准纯物品订单使用 VM 计算，提交和合并由 AE2 原生合成 CPU 处理。流体或混合输入、概率样板、隧道样板、轻量模式和忽略缺料模式交给原生 AE2。VM 订单提供清单预览，未生成 AE2 原生 V2 合成树视图。

已在离线环境检查玻璃用量、缺料、重复下单、样板更新和 CPU 暂存，并对两版正式 AE2 执行三个 Mixin 入口的织入检查。尚未在完整整合包或存档中实机验证。

[GTNH 2.9.3 官方清单](https://raw.githubusercontent.com/GTNewHorizons/DreamAssemblerXXL/master/releases/manifests/2.9.3.json) · [AE2 1104](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/releases/tag/rv3-beta-1104-GTNH) · [AE2 1108](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/releases/tag/rv3-beta-1108-GTNH)

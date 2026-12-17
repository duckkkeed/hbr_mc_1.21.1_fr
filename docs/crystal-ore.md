# CRYSTAL_ORE 世界生成设计（1.21.1 Fabric）

> 对应 1.12.2 工程里的 `CRYSTAL_ORE`（免费石英矿石）。
> 1.18「洞穴与山崖」之后原版矿石生成彻底换了一套模型，原来那套「逐列到地表高度、一次一个方块」的写法已经不适用，
> 本文记录**重新设计后的生成规则、实测密度、调参入口，以及为什么不再用旧实现**。
>
> 相关文档：Seraph 物品移植见 [seraph-port.md](seraph-port.md)。

---

## 1. 1.12.2 原版定义（历史）

| 项 | 位置 | 内容 |
|---|---|---|
| 方块 | `init/RegisterBlocks.java:24` | `new BlockBase("crystal_ore", Material.ROCK).setHardness(15f)` |
| 挖掘等级 | `init/RegisterBlocks.java:33` | `CRYSTAL_ORE.setHarvestLevel("pickaxe", 3)` → 需要**钻石镐** |
| 掉落 | 未覆写 | 原版默认：掉方块自身 |
| 烧炼 | `recipes/FurnaceRecipes.java:13-17` | 烧炼 → `crystal_lottery` ×1，经验 **1.0** |
| 世界生成 | `worldgen/SpawnCrystal.java` | 仅主世界；每区块 6 处；y 从 12 到**逐列地表高度**；每处最多试 9 次找 `Blocks.STONE`，找到就放**一个**方块（不成矿脉） |

## 2. 为什么不能直接照搬

| 1.12.2 的前提 | 1.18+ 的现实 |
|---|---|
| 世界高度 0–256，石头从 0 铺到地表 | 高度 **-64–320**，0 层以下被**深板岩**取代，还有凝灰岩夹层 |
| 高度提供器可以取「该列地表高度」 | `HeightProvider` 没有「高度图」类型，只有 constant / uniform / trapezoid / biased 等 |
| 一次放一个方块就够 | 原版矿石全部是**矿脉**（`minecraft:ore` + `size`），并配合高度分布带 |
| 只替换 `minecraft:stone` | 原版用 `#minecraft:stone_ore_replaceables`（石头/花岗岩/闪长岩/安山岩）和 `#minecraft:deepslate_ore_replaceables`（深板岩/凝灰岩）两个标签 |
| 一个方块就够表达「水晶」 | 现代矿石靠**上下分带 + 梯形分布**控制稀有度与手感 |

## 3. 当前设计（1.21.1）

### 3.1 结构

| 文件 | 作用 |
|---|---|
| `data/hbr_mc/worldgen/configured_feature/crystal_ore.json` | `minecraft:ore`，`size: 7`，**一份配置同时声明两个目标**：石头系 → `crystal_ore`，深板岩系 → `deepslate_crystal_ore` |
| `data/hbr_mc/worldgen/placed_feature/crystal_ore.json` | 浅层带：每区块 **2** 次，`in_square`，y ∈ **[0, 96]**（trapezoid） |
| `data/hbr_mc/worldgen/placed_feature/crystal_ore_deep.json` | 深层带：每区块 **1** 次，`in_square`，y ∈ **[-64, 0]**（trapezoid） |
| [HBR_MCWorldGen.java](../src/main/java/com/hbr_mc/worldgen/HBR_MCWorldGen.java) | 把两条 placed feature 挂到主世界所有生物群系的 `UNDERGROUND_ORES` 阶段 |

### 3.2 为什么这样拆

- **一份 configured + 两条 placed**：矿脉形状、目标方块、空气暴露策略只维护一处；上下两条带只差「次数 + 高度范围」，调参不会互相牵连。
- **双目标**：矿脉跨过 y=0 时会自然从石头变体过渡成深板岩变体，不需要两条独立特性，也不会在深板岩里刷出石头版矿。
- **trapezoid 高度分布**：中间多、两端少，比 uniform 更像原版矿（原版钻石/金/青金石都用它）。
- **浅层带上限 96**：0 层以上是石头，96 以上在山地仍有石头但占比小；上限放到 128 时大量尝试落在空气里（实测密度反而掉到 1.75/区块）。
- **`discard_chance_on_air_exposure = 0.0`**：不剔除暴露在空气中的矿脉，洞穴壁上能看到水晶——这是有意的观感取舍；想要「必须挖、不能洞穴白嫖」就调成 0.5 / 1.0。

### 3.3 与原版对齐的点

- 目标标签直接用原版：`#minecraft:stone_ore_replaceables`、`#minecraft:deepslate_ore_replaceables`，不再维护自定义标签。
- 高度分布用 `trapezoid`，负 y 用 `absolute`（与原版 `above_bottom` 等价，这里写绝对值更直观）。
- 生成阶段 `GenerationStep.Feature.UNDERGROUND_ORES`，仅主世界（`BiomeSelectors.foundInOverworld()`）。

## 4. 实测密度（1.21.1 服务端，64 区块）

测试条件：种子 `4242424242`，区块 `(200..207, 200..207)`，`gradlew runServer` 强制生成后逐方块统计。

| 矿石 | 每区块 | 说明 |
|---|---|---|
| `crystal_ore`（石头） | **5.25** | 浅层带，y 0–96 |
| `deepslate_crystal_ore` | **4.48** | 深层带，y -64–0 |
| **水晶矿合计** | **≈ 9.7** | 约青金石的 40% |
| 青金石矿（参照） | 24.84 | |
| 钻石矿（参照） | 24.70 | |
| 铁矿（参照） | 76.11 | |
| 煤矿（参照） | 59.50 | |

Y 分布（64 区块合计，每 16 格一段）：

```
-64..-49  43   -48..-33  79   -32..-17 119   -16..-1  46
  0..15   20    16..31   94    32..47  213    48..63   9
```

浅层峰值在 32–47，深层峰值在 -32..-17，符合梯形分布的预期；48 以上骤降是因为该区域地表约 y=60。

### 4.1 调参入口

| 想要的效果 | 改哪里 |
|---|---|
| 更密 / 更稀 | 两条 placed 的 `count`（浅层 2、深层 1） |
| 矿脉更大 / 更小 | configured 的 `size`（7）——注意产量对 size 是次线性的：8→7 只降了约 11% |
| 上/下带范围 | 两条 placed 的 `height_range` |
| 洞穴里不再露矿 | configured 的 `discard_chance_on_air_exposure` 改为 0.5 或 1.0 |
| 只出现在特定生物群系 | 给 placed 加 `minecraft:biome` 过滤，或在 `HBR_MCWorldGen` 里换 `BiomeSelectors` |

> 想再稀一点又不想要「有的区块完全没有」的方差，优先降 `count`；想保持每区块都有、只是更少，优先降 `size`。
> 注意 `size: 1` 在原版 `minecraft:ore` 里**一个方块都不会放**（见 §5），最小可用值是 2。

## 5. 历史坑：`minecraft:ore` + `size: 1` 是空转

第一版照搬「单体矿」写成 `{"type": "minecraft:ore", "config": {"size": 1, ...}}`，结果世界生成完全是 0。原因在 `OreFeature` 的几何计算：

```java
float g = size / 8.0F;                       // size=1 → 0.125
double radius = ((sin(pi*f) + 1) * (random.nextDouble() * size / 16.0) + 1.0) / 2.0;  // ≈ 0.5
// 判定：u*u + w*w + ab*ab < 1.0
// 半径 0.5 时，最近格子的 u/w/ab 都等于 1.0 → 条件永远不成立 → 0 个方块
```

所以旧实现才写了自定义特性 `hbr_mc:single_block_ore`。**本次重做后该特性已删除**（连同自定义标签 `hbr_mc:crystal_ore_replaceable`），
现在的矿是真正的 `minecraft:ore` 矿脉。

## 6. 文件清单

| 文件 | 作用 |
|---|---|
| [ModBlocks.java](../src/main/java/com/hbr_mc/block/ModBlocks.java) | 方块属性（硬度/抗性/需要工具） |
| [HBR_MCWorldGen.java](../src/main/java/com/hbr_mc/worldgen/HBR_MCWorldGen.java) | 注册两条 placed feature 并挂到主世界 |
| `data/hbr_mc/worldgen/configured_feature/crystal_ore.json` | 矿脉形状 + 双目标方块 |
| `data/hbr_mc/worldgen/placed_feature/crystal_ore.json` | 浅层带（2 次/区块，y 0–96） |
| `data/hbr_mc/worldgen/placed_feature/crystal_ore_deep.json` | 深层带（1 次/区块，y -64–0） |
| `data/minecraft/tags/block/needs_diamond_tool.json` | 需要钻石镐 |
| `data/minecraft/tags/block/mineable/pickaxe.json` | 镐可挖 |
| `data/hbr_mc/loot_table/blocks/crystal_ore.json` | 掉落 `raw_crystal`（时运/精准采集） |
| `data/hbr_mc/loot_table/blocks/deepslate_crystal_ore.json` | 同上（深板岩变体） |
| `data/hbr_mc/recipe/crystal_ore_smelting.json` | 烧炼 → `crystal_lottery`（经验 1.0） |
| `data/hbr_mc/recipe/deepslate_crystal_ore_smelting.json` | 同上（深板岩变体） |

## 7. 深板岩变体

`deepslate_crystal_ore` 不是独立生成的矿，而是同一条矿脉在深板岩里的形态，由 configured feature 的第二个 target 自动替换。

| 项 | 实现 |
|---|---|
| 方块属性 | 硬度 15 / 抗性 15 / 0 经验，`requiresTool()`，`DEEPSLATE_GRAY` 地图色 |
| 工具 | `mineable/pickaxe` + `needs_diamond_tool`（与主矿一致） |
| 掉落 | 精准采集掉自身，否则 `raw_crystal`（时运 `ore_drops` + 爆炸衰减） |
| 烧炼 | → `crystal_lottery` ×1，200 tick，经验 1.0 |
| 名称 | `Deepslate Free Crystal Ore` / `深板岩免费石英矿石` |
| 模型 | 父模型沿用主矿的 `minecraft:block/leaves`（cutout 渲染），贴图 `hbr_mc:block/deepslate_crystal_ore`（16×16，全不透明） |

## 8. 验证记录

- `gradlew compileJava`：通过。
- `gradlew runServer`（临时统计钩子，验证后已删除）：数据包 0 错误，两条 placed feature 均生效，实测密度见 §4。
- 临时统计世界 `run/oretest`、`run/eula.txt`、`run/server.properties` 均已清理。
- 未跑 `runClient` 做视觉确认（洞穴暴露观感、矿脉形状）。

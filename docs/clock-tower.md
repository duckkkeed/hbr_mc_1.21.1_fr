# 时钟塔结构（clock_tower）移植说明（1.12.2 Forge → 1.21.1 Fabric）

> 本文记录 `clock_tower` 结构的移植方式、数值与已知差异。
> 它是**治疗补给箱（`heal_stash_perma`）在生存里的唯一来源**。
> `BAN_HEAL` 默认开启时，补给箱也是**唯一被放行的玩家回血方式**（见 [ban-heal.md](ban-heal.md)）。
>
> 相关：方块行为见 [seraph-port.md](seraph-port.md) §13.2；星癌体见 [cancer-entity.md](cancer-entity.md)；
> BAN_HEAL 见 [ban-heal.md](ban-heal.md)。

---

## 1. 1.12.2 的实现

📄 `worldgen/WorldGenStructures` + `worldgen/IDFGenStructure`，通过 Forge 的 `IWorldGenerator` 注册。

| 项 | 1.12.2 |
|---|---|
| 结构文件 | `assets/hbr_mc/structures/clock_tower.nbt`（7×32×7，含 1 个 `heal_stash_perma`、64 张 `cancer_carpet`、红石灯 / 拉杆 / 铁门 / 梯子 / 栅栏 / 原木等） |
| 触发 | 每个区块独立判定：`random.nextFloat() < CLOCK_TOWER_CHANCE (0.005)`，即 **0.5% / 区块** |
| 维度 | 仅主世界 |
| 位置 | 区块角 `(chunkX<<4, y, chunkZ<<4)` 再偏移 `(+7, -10, +7)`，即**区块中心附近、地面往下 10 格** |
| y 的来源 | 从 `world.getHeight()` 向下找**生物群系 topBlock**（如草方块），找不到就放弃 |
| 排除区 | 距离世界出生点 `SPAWN_CLEAR_DISTANCE = 4` 个区块内不生成 |
| 旋转 | 无（`Rotation.NONE`） |

## 2. 1.21.1 的移植

用原版 **jigsaw 结构**表达（不写自定义 `StructureType`），NBT 原样复制：

| 文件 | 作用 |
|---|---|
| `data/hbr_mc/structure/clock_tower.nbt` | ~~1.12.2 原始结构文件（`DataVersion 1343`），加载时由 `DataFixTypes.STRUCTURE` 自动数据修复~~ |
| `data/hbr_mc/worldgen/template_pool/clock_tower.json` | 单元素模板池，引用上面的 NBT，`projection: rigid` |
| `data/hbr_mc/worldgen/structure/clock_tower.json` | `type: minecraft:jigsaw`、`biomes: #minecraft:is_overworld`、`step: surface_structures`、`terrain_adaptation: none`、`start_height: {absolute: -10}`、`project_start_to_heightmap: WORLD_SURFACE_WG`、`size: 1` |
| `data/hbr_mc/worldgen/structure_set/clock_tower.json` | `random_spread`：`spacing: 14`、`separation: 7`、固定 salt |
| `data/hbr_mc/tags/worldgen/structure/clock_tower.json` | 仅用于 `/locate structure` 与自检定位 |

- 概率：`random_spread` 每 14×14 区块选一个起始区块 → 单区块命中率 `1/14² ≈ 0.51%`，与 1.12.2 的 0.5% 基本一致；
- y：`start_height = -10` 叠加到 `WORLD_SURFACE_WG` 的表面高度上，即结构起点（底部）在"地表往下 10 格"，与原版 `yOffset(-10)` 对齐；结构高 32 格，塔身大部分会露出地面；
- 结构内容不需要改：调色板里的 `hbr_mc:heal_stash_perma` / `hbr_mc:cancer_carpet` 与 1.21.1 注册名相同，
  其余 1.12.2 方块名（`minecraft:grass`、`brick_block`、`lit_redstone_lamp` 等）由 DataFixer 展平。

## 3. 验证（`HBR_MC_SELFTEST=true` 自测已固化）

```
[自测] OK   时钟塔结构文件可加载
[自测] OK   时钟塔尺寸 = 7×32×7（实际 7×32×7）
[自测] OK   时钟塔 structure 已注册
[自测] OK   时钟塔 structure_set 已注册
[自测] OK   时钟塔 template_pool 已注册
[自测] OK   时钟塔模板可以摆放
[自测] 时钟塔实摆：非空气方块 958，治疗补给箱 1
[自测] OK   时钟塔内含治疗补给箱（实际 1 个）
[自测] 时钟塔定位结果：BlockPos{x=240, y=0, z=512}
[自测] OK   时钟塔能通过 locateStructure 在主世界找到
```

自检会把模板真的摆到高空、数一遍非空气方块与 `heal_stash_perma`，再用
`locateStructure` 走一遍 structure_set 的随机分布，最后把测试区域还原成空气。

## 4. 已知差异

| 项 | 1.12.2 | 1.21.1 |
|---|---|---|
| x/z 偏移 | 区块角再 `+7`（近似区块中心） | jigsaw 起点固定在区块角，**整体偏 7 格**；7×7 的塔观感影响很小 |
| 高度基准 | 向下找**生物群系 topBlock**（会跳过树叶/雪层） | `WORLD_SURFACE_WG`（含树叶/水面），森林里会整体偏高、海洋里会落在水面 |
| 出生点排除区 | 4 区块内不生成 | 未模拟（原版 jigsaw 没有"按出生点排除"的字段） |
| 结构内实体 | 无（当前结构 NBT 的 `entities` 为空，调色板中也没有钟 / 物品展示框） | 以当前 NBT 为准，不额外生成实体 |
| 一次性 `heal_stash` | 无配方、无结构、无掉落（创造限定） | 保持一致（创造限定） |

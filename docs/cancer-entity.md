# Cancer（星癌体）实体移植说明（1.12.2 Forge → 1.21.1 Fabric）

> 本文记录星癌体实体的移植范围、实现方式、实测结果与已知差异。
> 当前包含**五种变体的服务端实体 + 客户端渲染 + 六维/掉落/经验 + AI + 自然生成**（刷怪蛋见 §2.6）。
>
> 相关文档：Seraph 的物品与成长见 [seraph-port.md](seraph-port.md)。

---

## 1. 1.12.2 里的实现

### 1.1 类结构

| 类 | 作用 |
|---|---|
| `entities/EntityBase` | 继承 `EntityCreature`，提供 `setAttr` / `set6Attr` / `setDPMax`、首 tick 回调、护盾伤害处理 |
| `entities/cancer/EntityCancer` | 继承 `EntityBase`，实现 `IMob`、`ICancer`；护盾、掉落、击杀经验、雪地/沙漠难度加成 |
| `entities/cancer/EntityWalkerCancerBase` | 近战小怪 AI（攻击、游荡、注视、受击反击、攻击玩家/村民） |
| `EntitySlasher` / `EntityCrestHopper` / `EntityDoll` / `EntityMarionette` / `EntitySmallHopper` | 具体变体，各自 `setSize(...)`、`setAttr(...)`、`set6Attr(...)`、`setDPMax(...)` |
| `EntityDummyCancer` / `EntityDummy50` / `EntityDummy100` | 测试假人 |

### 1.2 各变体数值

| 变体 | 尺寸 | 生命 | 攻击 | 移速 | 索敌 | 护盾 | 六维 | 等级 |
|---|---|---|---|---|---|---|---|---|
| Slasher | 1.5 × 3.0 | 20 | 20 | 0.30 | 32 | 50 | 50 | 1 |
| CrestHopper | 2.0 × 4.0 | 10 | 3 | 0.30 | 32 | 40 | 40 | 3 |
| SmallHopper | 1.8 × 2.0 | 10 | 3 | 0.30 | 32 | 20 | 20 | 3 |
| Doll | 0.8 × 1.4 | 5 | 3 | 0.25 | 32 | 10 | 10 | 3 |
| Marionette | 0.6 × 1.2 | 5 | 3 | 0.15 | 32 | 5 | 3 | 1 |

> 「六维」= STR / DEX / END / MEN / INT / LUC 全部取同一个值（原版 `set6Attr(value)`）。
> 雪地群系额外 +180、沙漠额外 +100（`ModConfig.SPAWN_CONF` 的默认值）。

### 1.3 关键行为

| 行为 | 1.12.2 实现 |
|---|---|
| 「壳」护盾 | `getInitShield()` / `setDPMax(...)`，用 `absorptionAmount` 表示；自定义 `damageEntity` 保证护盾未破时**完全不掉血** |
| 破盾反馈 | 护盾归零时给 `SELF_RECOIL` 20 tick、播玻璃破碎音、生成蓝色釉陶瓦碎块粒子 |
| 掉落 | `handleCancerDrop` → `dropByAttribute(CANCER_SHELL, 1)`；变体再按 STR 概率掉诺瓦原水（A/B/C） |
| 击杀经验 | `dropLoot` 里给 32 格内主手/副手持炽天使的玩家 `addXP(等级×10 + 5×STR)`，并按概率升技能等级 |
| 环境难度 | `onInitialSpawn` 里雪地/沙漠生物群系额外加六维 |
| 生成条件 | `getCanSpawnHere` 要求头顶能看见天空 |
| AI | `EntityWalkerCancerBase` 注册近战、游荡、注视、受击反击、攻击玩家/村民 |
| 摔落 | 落差 > 20 时着火并播放爆炸音 |
| 水下呼吸 | `canBreatheUnderwater() = true` |
| 客户端 | 5 个 `RenderLiving` + 对应的 Blockbench `ModelBase` 模型与 `textures/models/cancer/*.png` |

---

## 2. 1.21.1 的移植结果

### 2.1 实体基类

📄 [EntityCancer.java](../src/main/java/com/hbr_mc/entity/EntityCancer.java)

- 继承 `HostileEntity`，构造参数 `(EntityType<? extends EntityCancer>, World)`；
- **基类本身不注册 EntityType**（旧的 `hbr_mc:cancer` 已移除）；
- 共用属性构造器 `cancerAttributes(生命, 攻击, 移速, 索敌, 护盾, 六维)`，子类只填数值；
- 六维：六项（STR/DEX/END/MEN/INT/LUC）都取**同一个值**，对应原版 `set6Attr(value)`；
  默认值写进 `cancerAttributes(...)`，由原版属性系统提供（见下方 mixin 注意点）；
- 环境难度：`initialize(...)` 里按群系给六维加**持久 modifier**（`cancer_biome_boost`），
  雪地 `+180`、沙漠 `+100`，对应原版 `onInitialSpawn` 的 `boost6Attr(...)`；
- 护盾：`initialize(...)` 里 `setAbsorptionAmount(getInitShield())`；
- 等级/经验：`getLevel()`（默认 1）、`getXpWorth() = 等级 × 10`；
- 击杀经验：`onDeath(...)` 里遍历 32 格内玩家，主手优先、否则副手，
  给炽天使 `SeraphUtil.addXP(stack, 等级 × 10 + 5 × STR, player)`；
- AI：`initGoals()` 里逐条对应原版 `EntityWalkerCancerBase`（近战 / 游荡 / 注视 / 环顾 /
  受击反击 + 招呼同类 / 追玩家 / 追村民），对照表见该方法的 javadoc；
- 近战结算：`tryAttack(...)` 覆写成 `CombatUtil.attackAsHBR(this, target, 攻击力, 150)`，
  与原版 `EntityBase#attackEntityAsMob → standardAttack` 一致（**不是**原版攻击力直接扣血）；
- 水下呼吸：原版 `canBreatheUnderwater = true`，1.21.1 的 `canBreatheInWater` 是 `final`，
  改用实体类型标签 `minecraft:can_breathe_under_water` 实现
  （[can_breathe_under_water.json](../src/main/resources/data/minecraft/tags/entity_type/can_breathe_under_water.json)）。

> `GENERIC_MAX_ABSORPTION` 必须等于该类护盾值：1.21.1 的 `setAbsorptionAmount` 会被这个上限夹断，
> 不加上限时设 20 会变成 0（实测踩过）。
>
> 这个"吸收值当壳"就是原版 **DP（怪物侧）** 的近似：原版还额外有
> `DP_MAX` / `DP_LOSS_SYNC` 两个属性镜像、以及"破壳前免疫非炽天使伤害"的
> `isEntityInvulnerable` + `CombatUtil.canBreakShield`。移植约束见
> [seraph-port.md](seraph-port.md) §16（其中也说明了它和玩家侧 `SeraphDamageAbsorb` 的关系）。
>
> **六维靠 mixin 才能生效**：本 mod 的六个属性不在原版实体属性表里，
> [`AttributeContainerMixin`](../src/main/java/com/hbr_mc/mixin/AttributeContainerMixin.java)
> 会往每个 `AttributeContainer` 的 `custom` 表里补实例。注意它**只补默认表（fallback）里没有的属性**：
> 若抢先塞 0 值实例，`getCustomInstance` 就再也不会走 `fallback.createOverride`，
> 星癌体用 `cancerAttributes(...)` 写的六维会被永久盖成 0（这个坑已经踩过并修正）。

### 2.2 变体与注册

📄 [ModEntities.java](../src/main/java/com/hbr_mc/entity/ModEntities.java)，
五个变体类分别在 `com.hbr_mc.entity` 下。

| 实体 ID | 类 | 碰撞箱 | 生命 | 攻击 | 移速 | 索敌 | 护盾 | 六维 | 等级 / 经验 |
|---|---|---|---|---|---|---|---|---|---|
| `hbr_mc:c_slasher` | `EntitySlasher` | 1.5 × 3.0 | 20 | 20 | 0.30 | 32 | 50 | 50 | 1 / 10 |
| `hbr_mc:c_crest_hopper` | `EntityCrestHopper` | 2.0 × 4.0 | 10 | 3 | 0.30 | 32 | 40 | 40 | 3 / 30 |
| `hbr_mc:c_small_hopper` | `EntitySmallHopper` | 1.8 × 2.0 | 10 | 3 | 0.30 | 32 | 20 | 20 | 3 / 30 |
| `hbr_mc:c_doll` | `EntityDoll` | 0.8 × 1.4 | 5 | 3 | 0.25 | 32 | 10 | 10 | 3 / 30 |
| `hbr_mc:c_marionette` | `EntityMarionette` | 0.6 × 1.2 | 5 | 3 | 0.15 | 32 | 5 | 3 | 1 / 10 |

- SpawnGroup 统一 `MONSTER`，追踪距离 64；
- 属性通过 `FabricDefaultAttributeRegistry.register(...)` 逐个注册；
- 自然生成：📄 [CancerSpawns.java](../src/main/java/com/hbr_mc/entity/CancerSpawns.java) ——
  主世界所有群系，权重 30/变体、每次 1~3 只（对应原版 `RegisterSpawn`），
  落点规则 `ON_GROUND` + `EntityCancer#canSpawn`（**只要头顶见天，不查光照**：原版星癌体继承
  `EntityCreature` 而非 `EntityMob`，白天同样会刷）；数值在
  [CancerConfig.java](../src/main/java/com/hbr_mc/entity/CancerConfig.java)；
- **第二道趋光关**：1.21.1 的 `SpawnHelper` 在谓词之后还会调 `PathAwareEntity#canSpawn`，
  它要求 `getPathfindingFavor(...) >= 0`；`HostileEntity` 把这个值实现成 `0.5 - 亮度`，
  白天是 `-0.5` 会直接拦掉。所以 `EntityCancer` 把 `getPathfindingFavor` 覆写成 `0.0F`
  （对应 1.12.2 `EntityCreature#getBlockPathWeight` 的 0）——否则白天仍然刷不出来；
- 眼高：Slasher `1.5`（`height × 0.5`），其余按 `height × 0.85`；
- **旧的通用实体 `hbr_mc:cancer` 已删除**：`/summon hbr_mc:cancer` 现在会报未知实体，请用 `c_slasher` 等。

### 2.3 战利品

掉落**不再走数据包战利品表**，而是由 `EntityCancer#dropLoot` 按 STR 直接生成
（对应原版 `dropLoot` → `handleCancerDrop` → `dropByAttribute` → `advancedDrop`）：

| 变体 | 癌壳 | 额外材料 | 掉率 |
|---|---|---|---|
| Slasher | `cancer_shell` | `boost_1_b` | 各 `STR / 100`（基础 50%） |
| CrestHopper | `cancer_shell` | `boost_1_a` | 各 `STR / 100`（基础 40%） |
| SmallHopper | `cancer_shell` | `boost_1_a` | 各 `STR / 100`（基础 20%） |
| Doll | `cancer_shell` | `boost_1_c` | 各 `STR / 100`（基础 10%） |
| Marionette | `cancer_shell` | `boost_1_c` | 各 `STR / 100`（基础 3%） |

- 掉率规则与 1.12.2 的 `advancedDrop` 一致：`chance = STR / 100`，**整数部分必掉**、余数按概率掉；
  雪地 `+180`、沙漠 `+100` 会把六维抬到 103~230，所以加成后一次常掉 **2~3 个**壳（原版同样如此）；
- 为什么不用战利品表：原版掉率读的是**实体属性**，数据包的 `random_chance` 条件拿不到 STR，
  所以这里把 `getLootTableId()` 覆写成 `LootTables.EMPTY`，并在 `dropLoot` 里用代码掉；
- 因此 `data/hbr_mc/loot_table/entities/*.json` 五张表**已删除**，改数据包调不掉率；
- 与原版的唯一差异：原版 `advancedDrop` 在"余数判定失败"时会把整数部分一起吞掉（STR ≥ 100 才触发，疑似 bug），
  这里按意图修正为整数部分必掉。

> 六维与掉落/经验的关系：`STR` 决定壳与材料的掉率、`STR` 还进击杀经验（`等级 × 10 + 5 × STR`）；
> `END` / `MEN` 决定玩家用炽天使打它时的减伤（`CombatUtil.attackAsHBR` 读**目标**的 END/MEN）。
> `DEX` / `INT` / `LUC` 目前只在"星癌体主动攻击玩家"时才会用到，而 AI 尚未移植，所以暂时是纯数值。

### 2.4 客户端渲染

模型全部由 1.12.2 的 Blockbench `ModelBase` 翻译成 1.21.1 的 `SinglePartEntityModel`：
旋转点、立方体、UV、旋转角逐一对应（`rotateAngleX/Y/Z` → `pitch/yaw/roll`），动画也照搬。

| 变体 | 模型 | 贴图 | 阴影 | 缩放 | 垂直偏移 |
|---|---|---|---|---|---|
| Slasher | [SlasherModel](../src/client/java/com/hbr_mc/client/model/SlasherModel.java) | `slasher.png`（64×64） | 1.6 | 2.0 | -1.5 |
| CrestHopper | [CrestHopperModel](../src/client/java/com/hbr_mc/client/model/CrestHopperModel.java)（由 `ModelCrestHopper2` 自动转换） | `crest_hopper_2.png`（256×256） | 1.6 | 1.5 | 0 |
| SmallHopper | [SmallHopperModel](../src/client/java/com/hbr_mc/client/model/SmallHopperModel.java) | `small_hopper.png`（64×64） | 1.6 | 1.8 | 0 |
| Doll | [MarionetteModel](../src/client/java/com/hbr_mc/client/model/MarionetteModel.java) | `marionette.png`（32×32） | 0.7 | 1.7 | 0 |
| Marionette | [MarionetteModel](../src/client/java/com/hbr_mc/client/model/MarionetteModel.java) | `marionette.png` | 0.5 | 1.4 | 0 |

- 渲染器基类：📄 [CancerRenderer.java](../src/client/java/com/hbr_mc/client/renderer/CancerRenderer.java)
  （模型/贴图/阴影/缩放/偏移全部参数化）；
- 破壳后的破碎/发光层：📄 [CancerBreakLayer.java](../src/client/java/com/hbr_mc/client/renderer/CancerBreakLayer.java)
  （对应 1.12.2 `LayerBreak`，用 `textures/entity/cancer_break.png` 加色重绘模型，壳耗尽时才显示）；
- 各变体渲染器：📄 [CancerRenderers.java](../src/client/java/com/hbr_mc/client/renderer/CancerRenderers.java)；
- 注册：📄 [HBR_MCClient.java](../src/client/java/com/hbr_mc/client/HBR_MCClient.java) 里
  `EntityRendererRegistry.register(...)` 逐个绑定；
- 贴图来源：1.12.2 的 `assets/hbr_mc/textures/models/cancer/*.png`，复制到
  `assets/hbr_mc/textures/entity/cancer/`。

动画对照：

- Slasher：中心球跟随头部、整体轻微摇摆、内环旋转、攻击摆动；
- CrestHopper / SmallHopper：头部朝向 + 六/四条腿的上下摆动（原版 `offsetY` → `ModelPart.pivotY`）；
- Doll / Marionette：头部 10° 的正弦摆动。

### 2.5 名称

| ID | en_us | zh_cn |
|---|---|---|
| `entity.hbr_mc.c_slasher` | Slasher | Slasher |
| `entity.hbr_mc.c_crest_hopper` | CrestHopper | CrestHopper |
| `entity.hbr_mc.c_small_hopper` | SmallHopper | SmallHopper |
| `entity.hbr_mc.c_doll` | Doll | Doll |
| `entity.hbr_mc.c_marionette` | Marionette | Marionette |

在 [en_us.json](../src/main/resources/assets/hbr_mc/lang/en_us.json)、
[zh_cn.json](../src/main/resources/assets/hbr_mc/lang/zh_cn.json) 和
[ModLanguageProvider.java](../src/main/java/com/hbr_mc/datagen/ModLanguageProvider.java) 中维护。

### 2.6 刷怪蛋

1.12.2 没有刷怪蛋（只有测试用的 `ItemSpawnTestCancer` / `accurate_spawner`）；1.21.1 按原版规范补了 5 个：

| 物品 ID | 对应实体 | 主色 / 斑点色 |
|---|---|---|
| `hbr_mc:c_slasher_spawn_egg` | `hbr_mc:c_slasher` | `0x8C2F39` / `0xE8C7C7` |
| `hbr_mc:c_crest_hopper_spawn_egg` | `hbr_mc:c_crest_hopper` | `0x2F5D8C` / `0xC7D8E8` |
| `hbr_mc:c_small_hopper_spawn_egg` | `hbr_mc:c_small_hopper` | `0x3F7A3A` / `0xC9E8B0` |
| `hbr_mc:c_doll_spawn_egg` | `hbr_mc:c_doll` | `0xB06A8C` / `0xF0DCE6` |
| `hbr_mc:c_marionette_spawn_egg` | `hbr_mc:c_marionette` | `0x5D3F8C` / `0xE0D2F0` |

实现要点：

- 物品类是原版 `SpawnEggItem`（`new SpawnEggItem(EntityType, primary, secondary, settings)`）；
- 模型复用 `minecraft:item/template_spawn_egg`（`layer0 = item/spawn_egg`、`layer1 = item/spawn_egg_overlay`），
  5 个 JSON 只有 `parent`；
- **颜色不需要自己注册 tint**：`MinecraftClient` 构造 `ItemColors` 时会遍历 `SpawnEggItem.getAll()`，
  为每个刷怪蛋注册 `(stack, tintIndex) -> Argb.fullAlpha(egg.getColor(tintIndex))`；
- 只放在创造栏第二页「红烧天堂 刷怪蛋」(`hbr_mc:hbr_mc_2`)，该页图标用 `c_slasher_spawn_egg`；
- 自测里加了两条检查：5 个物品都是 `SpawnEggItem`、且 `SpawnEggItem.forEntity(...)` 能反查回对应物品。

### 2.7 击杀奖励（经验 + 技能升级）

对应 1.12.2 `EntityCancer#dropLoot` 的后半段，实现在
[EntityCancer#onDeath](../src/main/java/com/hbr_mc/entity/EntityCancer.java#L515) 与
`EntityCancer#trySkillLevelUp`：

1. 击杀者必须是玩家（`source.getAttacker() instanceof PlayerEntity`）；
2. 遍历 32 格内**所有**玩家，每人按「主手 → 副手」找第一把炽天使（不判损坏）；
3. 给经验 `等级×10 + 5×STR`（`getXpWorth() + 5 * STR`）；
4. 再按 `CombatConfig.SKILL_UP_CHANCE = 0.01` 判定：命中则取 `getMaxSkillSlot(stack)`
   （A=1、S/SS=2）随机一个槽位，`SeraphUtil.skillLevelUp` +1 级，上限 10。

与原版一致的地方：每人独立判定（多人一起打会各自 roll）、没有音效/提示、等级满了命中也不动作。

与原版的两处**有意差异**：
- 原版第一次升级因为 `addInt` 从缺失值 0 起算，写回 1，等于白 roll 一次；本移植走
  `getSkillLevel`(默认 1) → `setSkillLevel(2)`，第一次就生效（修掉原版 bug）；
- 原版 `getSkillLevel` 的 `level < 0` 分支是死代码，本移植已删除。

自测覆盖（`checkSkillUpgrade`）：概率 0/1、SS 双槽随机、A 级只升槽 0、10 级封顶、
非炽天使物品不触发、以及 1% 的统计量级（10000 次约 100 次）。

---

## 3. 验证记录

### 3.1 六维（本轮，自测已固化）

`HBR_MC_SELFTEST=true gradlew runServer` 会跑 `SeraphSelfTest`，其中 `checkCancerSixAttr` 逐个创建变体、
读六维（`ModAttributes.get`），结果：

```
[自测] OK   c_slasher 六维全为 50（实际 str=50 dex=50 end=50 men=50 int=50 luc=50）
[自测] OK   c_crest_hopper 六维全为 40（实际 str=40 dex=40 end=40 men=40 int=40 luc=40）
[自测] OK   c_small_hopper 六维全为 20（实际 str=20 dex=20 end=20 men=20 int=20 luc=20）
[自测] OK   c_doll 六维全为 10（实际 str=10 dex=10 end=10 men=10 int=10 luc=10）
[自测] OK   c_marionette 六维全为 3（实际 str=3 dex=3 end=3 men=3 int=3 luc=3）
[自测] OK   STR=350 掉癌壳 ≥ 3（实际 3）
[自测] OK   STR=350 掉诺瓦原水 B ≥ 3（实际 3）
[自测] RESULT OK: Seraph 属性/成长/技能/伤害/配方/弹丸 链路全部通过
```

- 六维那 5 条同时验证了 `AttributeContainerMixin` 的修正（默认容器里的基值没有被 0 覆盖）；
- 掉落那两条（`checkCancerDrop`）用 Slasher 把 STR 设到 250，但实测读到 **350** —— 说明测试点所在群系吃到了
  **沙漠 +100** 的加成（群系加成也一并验证了）；`350/100 = 3.5`，整数部分必掉 3 个，实际正好 3 个壳 + 3 个材料。

### 3.2 早期验证（实体/护盾/战利品表）

测试环境：`gradlew runServer`（无头服务端），临时自测逐个生成变体后打印尺寸/属性/护盾/等级/战利品。

```
VAR hbr_mc:c_slasher       type=1.5x3.0 hp=20 shield=50 level=1 xp=10 loot=hbr_mc:entities/c_slasher       empty=false
VAR hbr_mc:c_crest_hopper  type=2.0x4.0 hp=10 shield=40 level=3 xp=30 loot=hbr_mc:entities/c_crest_hopper  empty=false
VAR hbr_mc:c_small_hopper  type=1.8x2.0 hp=10 shield=20 level=3 xp=30 loot=hbr_mc:entities/c_small_hopper  empty=false
VAR hbr_mc:c_doll          type=0.8x1.4 hp=5  shield=10 level=3 xp=30 loot=hbr_mc:entities/c_doll          empty=false
VAR hbr_mc:c_marionette    type=0.6x1.2 hp=5  shield=5  level=1 xp=10 loot=hbr_mc:entities/c_marionette    empty=false
```

- 护盾值由 `initialize` 正确写入；
- 已实测 `hbr_mc:cancer` 不在实体注册表中：`/summon hbr_mc:cancer` 不再生成实体（执行前后实体计数 0/0），
  而 `/summon hbr_mc:c_slasher` 正常生成（计数变为 1）；
- `compileJava` + `compileClientJava` 通过；
- 客户端模型/渲染只做了编译验证，**尚未实机截图确认比例/朝向**；
- 上面 `loot=...` 那几行是**改掉落实现之前**的输出；现在 `getLootTableId()` 恒为 `minecraft:empty`，
  掉落由代码按 STR 生成（§2.3）。

### 3.3 AI / 自然生成（本轮，自测已固化）

`checkCancerSpawns` 读主世界群系表的 MONSTER 池，`checkCancerAttack` 直接打一只僵尸验证近战公式：

```
[自测] OK   c_slasher 已加入主世界 MONSTER 生成表（1~3 只）
[自测] OK   c_crest_hopper 已加入主世界 MONSTER 生成表（1~3 只）
[自测] OK   c_small_hopper 已加入主世界 MONSTER 生成表（1~3 只）
[自测] OK   c_doll 已加入主世界 MONSTER 生成表（1~3 只）
[自测] OK   c_marionette 已加入主世界 MONSTER 生成表（1~3 只）
[自测] OK   星癌体落点规则 = ON_GROUND
[自测] OK   星癌体水下不窒息（can_breathe_under_water 标签）
[自测] OK   头顶不见天的位置不能自然生成
[自测] OK   正午露天允许星癌体自然生成
[自测] OK   对照：同一位置原版僵尸正午被光照拦住
[自测] 真实地表正午：候选 20，落点允许 20，空间 8，谓词通过 8
[自测] OK   真实地表正午存在可通过的生成点（谓词通过 8）
[自测] 真实刷怪流程（正午）生成 7 只星癌体
[自测] OK   正午用真实 SpawnHelper 能刷出星癌体（实际 7 只）
[自测] OK   六维极低时仍算命中
[自测] OK   六维极低时几乎打不动（实际 HP=19.991）
[自测] OK   六维拉满时一击必杀
[自测] RESULT OK
```

- 近战那条同时证明了走的是六维公式：STR/DEX = -100 时只造成 0.01 伤害（原版 20 攻击力会直接秒掉 20 血僵尸），
  STR/DEX = 500 时按 5× 上限秒杀；
- "正午露天"那条是为 **1.12.2 的实际行为**兜底的回归检查：原版星癌体继承 `EntityCreature` 而不是
  `EntityMob`，`EntityMob#getCanSpawnHere` 里的 `isValidLightLevel()` 从未执行，所以白天也刷；
  同一位置的原版僵尸仍会被光照拦住（对照组），证明差异来自本 mod 的生成规则而不是光照没生效；
- **"真实刷怪流程"那两条是补的教训**：只验证 `SpawnRestriction` 谓词会漏掉
  `PathAwareEntity#canSpawn` 的第二道趋光判断（`getPathfindingFavor >= 0`），
  于是出现过"谓词通过、游戏里白天就是不刷"的假阳性。`checkRealSpawner` 直接构造假玩家
  （`SpawnHelper` 要求 24 格外有玩家）并在正午调用 300 次真实的
  `SpawnHelper.spawnEntitiesInChunk(MONSTER, ...)`，以"真的生成出来"为准；
- AI 的 **目标选择/寻路没有在自检里跑**（需要真实 tick 与玩家），只验证了"实体能创建、goals 构造不抛异常"；
  实机确认方法见下面的游戏内测试。

实机确认自然生成：白天（或 `/time set noon`）在露天平地等待，
`/kill @e[type=hbr_mc:c_slasher]` 前后对比实体数量；`/gamerule doMobSpawning false` 可临时关掉。

游戏内测试：

```
/summon hbr_mc:c_slasher
/summon hbr_mc:c_crest_hopper
/summon hbr_mc:c_small_hopper
/summon hbr_mc:c_doll
/summon hbr_mc:c_marionette
```

---

## 4. 文件清单

| 文件 | 作用 |
|---|---|
| [EntityCancer.java](../src/main/java/com/hbr_mc/entity/EntityCancer.java) | 实体基类：属性/六维、雪地沙漠加成、护盾、AI、近战公式、掉落、经验 |
| [CancerConfig.java](../src/main/java/com/hbr_mc/entity/CancerConfig.java) | 雪地/沙漠额外六维 + 自然生成权重（原版 `ModConfig.SPAWN_CONF`） |
| [CancerSpawns.java](../src/main/java/com/hbr_mc/entity/CancerSpawns.java) | 自然生成：落点规则 + 生物群系生成项 |
| [EntitySlasher.java](../src/main/java/com/hbr_mc/entity/EntitySlasher.java) 等 5 个 | 变体数值与额外掉落 |
| [ModEntities.java](../src/main/java/com/hbr_mc/entity/ModEntities.java) | 5 个 EntityType 与属性注册 |
| [AttributeContainerMixin.java](../src/main/java/com/hbr_mc/mixin/AttributeContainerMixin.java) | 给所有生物补六维属性实例（默认表里已有的跳过） |
| [SlasherModel.java](../src/client/java/com/hbr_mc/client/model/SlasherModel.java) 等 4 个 | 实体模型 |
| [CancerRenderer.java](../src/client/java/com/hbr_mc/client/renderer/CancerRenderer.java) | 渲染器基类 |
| [CancerRenderers.java](../src/client/java/com/hbr_mc/client/renderer/CancerRenderers.java) | 各变体渲染参数 |
| [HBR_MCClient.java](../src/client/java/com/hbr_mc/client/HBR_MCClient.java) | 注册实体渲染器 |
| `assets/hbr_mc/textures/entity/cancer/*.png` | 4 张实体贴图 |
| `data/minecraft/tags/entity_type/can_breathe_under_water.json` | 水下呼吸标签 |

> 原来 5 张实体战利品表（`data/hbr_mc/loot_table/entities/*.json`）已删除，掉落改由代码按 STR 生成（§2.3）。

---

## 5. 已知差异 / TODO

| 项 | 1.12.2 | 当前 1.21.1 |
|---|---|---|
| AI | 近战/游荡/注视/反击 | ✅ 已移植：`MeleeAttackGoal` / `WanderAroundFarGoal` / `LookAtEntityGoal` / `LookAroundGoal` / `RevengeGoal(组反击)` / 追玩家 / 追村民 |
| 近战公式 | `attackEntityAsMob` → `CombatUtil.attackAsHBR(cap 150)` | ✅ `tryAttack` 覆写为同一公式（六维参战，不再是攻击力直扣） |
| 自然生成 / 刷怪蛋 | 有生成条件与刷怪蛋 | ✅ 自然生成已移植（主世界、权重 30、1~3 只、**头顶见天即可**）；刷怪蛋见 §2.6 |
| 生成光照条件 | **不查光照**：星癌体继承 `EntityCreature` 而非 `EntityMob`，`EntityMob#isValidLightLevel()` 从未执行 → **白天也刷** | ✅ 已按原版实际行为还原：`canSpawn` 只用 `MobEntity.canMobSpawn` + 头顶见天；另外覆写 `getPathfindingFavor = 0` 绕过 1.21.1 `PathAwareEntity#canSpawn` 的趋光判断（白天亮度 1.0 会判 false）。和平难度仍由刷怪器层面拦截 |
| 客户端渲染 | 5 个模型 + 贴图 | ✅ 全部移植 |
| 六维 | `set6Attr` + `boostAttr`（雪地/沙漠加成） | ✅ 已移植：`cancerAttributes(..., six)` + `initialize` 里的持久 modifier；自测逐变体核对 |
| DP / 壳的完整规则 | `setDPMax` + `DP_MAX`/`DP_LOSS_SYNC` + 破壳前免疫 | ✅ 已移植：`setDpMax` + `DP_MAX` 镜像 + `isInvulnerableTo` 破壳免疫 + 破壳反馈，见 [dp-system.md](dp-system.md) |
| 护盾（破盾表现） | 破盾前完全挡伤；破盾眩晕 + 玻璃碎粒子 | ✅ 破壳前免疫（炽天使/弹丸/虚空才能破）；破壳给「反作用力」+ 玻璃破碎音 + 蓝釉陶瓦粒子 |
| 击杀经验 | `等级×10 + 5×STR`，并可升技能 | `等级×10 + 5×STR` ✅；技能升级 ✅（1% 随机升一个可用槽，见 §2.7） |
| 掉落 | 癌壳按 STR/100 概率 | ✅ 癌壳与材料都按 STR/100，代码生成（§2.3） |
| 环境难度 | 雪地/沙漠额外加属性 | ✅ 已移植（雪地 +180 / 沙漠 +100）；群系判定用 `isCold` + `IS_BADLANDS`/温度 ≥ 2.0 近似 Forge 的 SNOWY/SANDY |
| 水下呼吸 | `canBreatheUnderwater = true` | ✅ 用实体类型标签 `minecraft:can_breathe_under_water` 实现（`canBreatheInWater` 是 `final`，标签是官方提供的开关） |
| 摔落着火 | 落差 > 20 着火 + 爆炸音 | 未移植 |
| 测试假人 | `cancer_test` / 50 / 100 | 未移植 |

启动日志里每个实体各一条 `No data fixer registered for ...`，是模组实体没有旧版数据修复器的常规提示，不影响运行。

### 后续建议

1. **护盾 / DP**：已按 [dp-system.md](dp-system.md) 落地（`DpService` + `isInvulnerableTo` 破壳免疫 +
   `DP_MAX` 镜像 + 破壳反馈）；后续要调的只有"严格壳"开关与 HUD 数值。
2. **六维的攻防侧**：`tryAttack` 已接六维公式，`DEX`/`INT`/`LUC` 现在会随 AI 攻击一起参与结算；
   想调强度就改各变体的 `set6Attr` 值或 `CancerConfig` 的群系加成。
3. **还没移植的小项**：摔落 > 20 格着火 + 爆炸音、测试假人（`cancer_test` / 50 / 100）。
4. **自然生成密度**：1.12.2 原值五条各 30（合计 150），加上"白天也刷"，地表会非常密。
   嫌多就改 [CancerConfig.java](../src/main/java/com/hbr_mc/entity/CancerConfig.java) 的 `SPAWN_WEIGHT_*`，
   设 0 可单独关掉某个变体。

# DP（护盾式耐久条）移植说明（1.12.2 Forge → 1.21.1 Fabric）

> 对应 1.12.2 的 `init/util/DShieldUtil`、`entities/EntityBase#setDPMax`、
> `entities/cancer/EntityCancer#damageEntity`、`client/RenderDP`、
> `events/DesignPlayerDamageRework`，以及 `ItemSeraphBase#onHit` 里的"伤害转耐久"。
>
> 相关文档：Seraph 物品与成长见 [seraph-port.md](seraph-port.md)，
> 星癌体的护盾/掉落见 [cancer-entity.md](cancer-entity.md)，
> 玩家禁疗（BAN_HEAL）与治疗补给箱见 [ban-heal.md](ban-heal.md)。

---

## 0. 总览

| 功能 | 1.12.2 | 本工程 | 状态 |
|---|---|---|---|
| 玩家 DP = 武器耐久 | `DShieldUtil.getRemainDP` + `ItemSeraphBase#onHit` | `DpService` + `SeraphDamageAbsorb` | ✅ |
| 玩家 DP 破后掉血 | 原版没有（无限吸收，见 §3） | `seraph_broken` 后放行 + 溢出伤害补算 | ✅ 修正 |
| 怪物 DP = 吸收值（壳） | `EntityBase#setDPMax` + `damageEntity` | `EntityCancer#setDpMax` + 原版吸收结算 | ✅ |
| 壳未破免疫普通伤害 | `EntityBase#isEntityInvulnerable` + `CombatUtil.canBreakShield` | `EntityCancer#isInvulnerableTo` + `DpService.canBreak` | ✅ |
| 破壳反馈 | `SELF_RECOIL` 20t + 玻璃破碎音 + 釉陶瓦碎块 | 同左 | ✅ |
| DP 上限/损失属性 | `DP_MAX` / `DP_LOSS_SYNC` | `ModAttributes`（`DP_MAX` tracked） | ✅ |
| 头顶 DP 条 | `RenderDP` | `DpBarRenderer`（`AFTER_ENTITIES`） | ✅ |
| 普通近战改走六维公式 | `DesignPlayerDamageRework` | `SeraphAttackRework`（`AttackEntityCallback`） | ✅ |
| 技能"对 DP +30%" | `getAbsorptionAmount() > 0` | `DpService.dp(target) > 0` | ✅ 口径统一 |
| DP 的 GUI 配置界面 | `ModConfig.GUI_CONF` | `DpClientConfig` + Cloth Config 界面（默认按键 `K`，或 `/dpconfig`） | ✅ |

---

## 1. DP 的三层结构（原版口径）

| 对象 | DP 当前值 | DP 上限 | 载体 |
|---|---|---|---|
| 玩家（主手炽天使） | `武器剩余耐久 + absorption` | `武器 getMaxDamage()` | 物品堆的 `DAMAGE` / `MAX_DAMAGE` |
| 玩家（无炽天使） | `absorption` | `DP_MAX` 属性 | 原版吸收值 |
| 星癌体（壳） | `absorption` | `DP_MAX` 属性（= 初始护盾） | 原版吸收值 |

> 关键点：**玩家 DP 不是新加的数据，而是"武器耐久"**。原版 `getRemainDP(player)` 对持炽天使的玩家
> 直接返回 `maxDamage - damage + absorption`，扣减入口是 `ItemSeraphBase#onHit`
> ——也就是本工程的 `SeraphDamageAbsorb`。所以移植 DP 时玩家侧几乎"本来就有"，
> 真正要补的是怪物壳规则、HUD 与"DP 破后掉血"的语义。

---

## 2. 本工程实现

### 2.1 `DpService`（唯一读写入口）

📄 [DpService.java](../src/main/java/com/hbr_mc/combat/DpService.java)

| 方法 | 语义 |
|---|---|
| `dpMax(entity)` | DP 上限；`0` 表示没有 DP（HUD 不画） |
| `dp(entity)` | 当前 DP：玩家 = 武器剩余耐久 + absorption；其它 = absorption |
| `damageDp(entity, amount)` | 扣 DP，返回**实际吸收量**（武器耐久会夹断并打 `seraph_broken`） |
| `isDepleted(entity)` | 有上限且当前值为 0 |
| `usesWeaponDp(entity)` | 是否以"主手炽天使耐久"为 DP |
| `canBreak(source)` | 能否破壳：虚空 / 持有未损坏炽天使的攻击者 / 本 mod 弹丸 |
| `syncStatus(entity)` | 把 `DP_MAX - DP` 写回 `DP_LOSS_SYNC`（属性含义与原版一致） |

### 2.2 玩家侧：`SeraphDamageAbsorb`

📄 [SeraphDamageAbsorb.java](../src/main/java/com/hbr_mc/event/SeraphDamageAbsorb.java)

挂在 Fabric 的 `ServerLivingEntityEvents.ALLOW_DAMAGE`（在无敌判定之后、护甲减伤之前）：

```
主手是炽天使？
 ├─ 已损坏（DP 空）        → 放行，正常扣血
 ├─ DP 够吸               → 扣耐久（damageDurability 夹断）→ 取消本次伤害
 └─ DP 只够吸一部分        → 扣到上限并置 broken，把溢出量排到下一个服务端任务里重新 damage()
                              （重新进入时 isBroken=true → 直接放行，不会递归）
```

与原版的差异：

| 项 | 1.12.2 | 本项目 |
|---|---|---|
| 抵消方式 | `setAmount(0)`，流程继续 | 返回 `false` 取消，因此没有受击动画/击退/护甲损耗 |
| 耐久耗尽后 | 夹到上限后**继续吸收**（可无限挡伤害，bug） | 视为 DP 空，溢出伤害正常结算 |
| 来源过滤 | 不过滤（摔落/虚空/窒息都吸） | 默认同样不过滤；可在配置界面“规则”里开启（`HbrCommonConfig.playerDpFilterEnvironmental`，默认 `false`） |

### 2.3 怪物侧：`EntityCancer`

📄 [EntityCancer.java](../src/main/java/com/hbr_mc/entity/EntityCancer.java)

- 属性构造器里给 `DP_MAX` 与 `GENERIC_MAX_ABSORPTION` 都写入初始护盾；
- `initialize(...)` → `setDpMax(getInitShield())`：写吸收值 + `DP_MAX` 基础值 + 同步；
- **壳量同步**：`EntityCancer` 自带一个 tracked data `SHELL_DP`（`getShellDp()` / `setShellDp()`），
  因为 1.21.1 里**怪物的吸收值不会同步给客户端**（只有 `PlayerEntity.ABSORPTION_AMOUNT` 是 tracked）。
  `setDpMax` / `damage` 会立即回写，`tick()` 里再做一次兜底同步；
- `isInvulnerableTo(source)`：壳未破且来源不能破壳 → **免疫**（对应原版 `isEntityInvulnerable`）；
- `damage(...)`：
  - 打不动时播 `BLOCK_ANVIL_PLACE`（原版 `attackEntityFrom` 的行为）；
  - 检测"吸收值从 >0 变 0"→ `onShellBroken()`；
  - 每次成功受伤后 `DpService.syncStatus`；
- `onShellBroken()`：`SELF_RECOIL` 20 tick + `BLOCK_GLASS_BREAK` + 蓝色釉陶瓦 `BLOCK` 粒子。

### 2.3.1 破壳后的破碎贴图（`LayerBreak`）

📄 [CancerBreakLayer.java](../src/client/java/com/hbr_mc/client/renderer/CancerBreakLayer.java) +
`assets/hbr_mc/textures/entity/cancer_break.png`

原版 `LayerBreak` 挂在所有生物渲染器上，但只对星癌体、且<b>只在壳已耗尽时</b>生效：
把<b>同一套模型用 `cancer_break.png` 再画一遍</b>，加色混合 + 强制满亮度，
视觉上是"壳碎后身上透出一层裂纹/发光"。

1.21.1 写成 `FeatureRenderer` 并在 `CancerRenderer` 基类构造器里 `addFeature`（五个变体共用）：

| 原版 | 1.21.1 |
|---|---|
| `blendFunc(ONE, ONE)` + `disableAlpha` | `RenderLayer.getEyes(texture)`（加色混合、不吃光照） |
| 强制 lightmap `61680` | `LightmapTextureManager.MAX_LIGHT_COORDINATE` |
| `isDPDepleted(entity)` | `getShellMax() > 0 && getShellDp() <= 0`（读 tracked 壳量，见 §2.3） |
| `getMainModel().render(...)` | `getContextModel().render(matrices, buffer, MAX_LIGHT, DEFAULT_UV, 0xFFFFFFFF)` |

> **踩过的坑（必读）**：第一版用 `getAbsorptionAmount()` 判断"壳还在不在"，
> 结果星癌体**一生成就带破碎贴图**。原因是 1.21.1 里只有 `PlayerEntity` 把吸收值放进了
> `DataTracker`（`PlayerEntity.ABSORPTION_AMOUNT`），怪物的 `absorptionAmount` 是纯服务端字段、
> 不同步 —— 客户端恒为 0，于是 `吸收值 <= 0 && 有上限` 立刻成立。
> 修法就是 §2.3 的 `SHELL_DP` tracked data：层与 HUD 都改读 `getShellDp()`，
> 服务端在 `setDpMax` / `damage` / `tick` 三处把它与真实吸收值对齐。

> 贴图是 128×128，而各变体模型声明的 UV 尺寸是 64/32/256——原版也是同一张图套所有变体，
> UV 归一化后表现为"整块发光/裂纹"，不是逐模型的精确裂纹，这里保持一致。

> 1.21.1 的原版吸收值本来就会"先扣吸收、溢出扣血"，所以不需要像原版那样
> 再覆写 `damageEntity`；原版 `damageEntity` 与 vanilla 的差异只在破壳反馈与"有壳时不吃眩晕"，
> 前者已在 `onShellBroken` 补上。

### 2.4 破壳规则

`DpService.canBreak(source)` 等价原版 `CombatUtil.canBreakShield`：

1. `minecraft:out_of_world`（虚空）恒可破；
2. 攻击者主手是**未损坏**的炽天使（对应 `SeraphUtil.isUsingSeraph`）；
3. `source.getSource() instanceof EntityHBRProjectile`（本 mod 的弹丸）。

严格免疫由 `HbrCommonConfig.strictShell()` 控制（默认 `true`，界面“规则”里可关）。
**注意**：打开后，没拿炽天使的玩家
打不动带壳的星癌体——这是原版设计，不是 bug；`/summon` 出来的怪想测试可先给它破壳或调开关。

### 2.5 头顶 DP 条：`DpBarRenderer`

📄 [DpBarRenderer.java](../src/client/java/com/hbr_mc/client/renderer/DpBarRenderer.java)

- 时机：`WorldRenderEvents.AFTER_ENTITIES`；
- 坐标：`实体插值坐标 - 相机坐标`（1.21.1 的世界矩阵以相机为原点），再乘相机旋转做广告牌；
- 缩放：`0.026666672`，与原版 `RenderDP` 一致，条宽 20"像素"、条高 2、背景外扩 1；
- 颜色：背景黑 64 alpha，前景青色 `(0,255,255)` 127 alpha（原版写死值）；
- 过滤：隐身/死亡/没有 DP 的实体跳过，超过 64 格跳过。

数值来自 `DpService`，所以玩家（武器耐久）和星癌体（壳）共用同一套渲染。
星癌体的当前值来自 tracked 的 `SHELL_DP`（见 §2.3），客户端不会读到恒 0 的吸收值。

#### 2.5.1 选层踩过的坑（必读）

第一版用了 `RenderLayer.getDebugFilledBox()`，结果 DP 条只剩半个/缺一角。原因在层定义：

| 层 | DrawMode | 剔除 | 后果 |
|---|---|---|---|
| `DEBUG_FILLED_BOX` | `TRIANGLE_STRIP` | **开启**（默认 `ENABLE_CULLING`） | 按 QUADS 顺序喂 4 个顶点时，两个三角形绕向相反，其中一个被剔掉 |
| `DEBUG_QUADS` | `QUADS` | 关闭（`DISABLE_CULLING`） | 适合"两块矩形广告牌"，顶点按左上→右上→右下→左下绕一圈即可 |

另外 `DEBUG_FILLED_BOX` 还带 `VIEW_OFFSET_Z_LAYERING` 且默认 `ALL_MASK`（会写深度），
而原版 `RenderDP` 是 `disableDepth()`（永远浮在最上层）。当前实现只切换到 `DEBUG_QUADS`
（仍受深度测试影响，会被地形遮挡）；若要做到"永远最上层"，需要自建
`COLOR_PROGRAM + TRANSLUCENT_TRANSPARENCY + DISABLE_CULLING + ALWAYS_DEPTH_TEST + COLOR_MASK + NO_LAYERING` 的层。

### 2.6 普通近战：`SeraphAttackRework`

📄 [SeraphAttackRework.java](../src/main/java/com/hbr_mc/event/SeraphAttackRework.java)

对应原版 `DesignPlayerDamageRework`：

- 触发条件：玩家主手是能用的炽天使，且**目标是玩家或目标有 DP**；
- 炮类武器：取消原版近战且不结算（原版同样如此）；
- 其它武器：按 `EnumSeraphType.hitCount` 分段调 `CombatUtil.attackAsHBR`，
  每段 `NORMAL_ATK_POWER / hitCount`；
- 因为取消了原版攻击，手动补 `addExhaustion(0.1)` 与 `takeKnockback(0.4, ...)`。

### 2.7 属性与同步

| 属性 | 用途 | tracked |
|---|---|---|
| `hbr_mc:dpmax` | 怪物壳上限，HUD 读它算比例 | ✅（唯一需要同步的属性） |
| `hbr_mc:dpsync` | 已损失 DP，与原版含义一致（调试/兼容用） | ❌ |

`DpService.syncStatus` 只写 `DP_LOSS_SYNC`，不依赖它做 HUD（玩家耐久与吸收值本来就同步）。

另外星癌体的壳量走**实体自己的 tracked data**（`EntityCancer.SHELL_DP`），不是属性也不是吸收值：
HUD 与破碎贴图都读它，保证客户端与服务端看到同一个数。

### 2.8 配置

📄 [DpConfig.java](../src/main/java/com/hbr_mc/combat/DpConfig.java)（默认值；其中 HUD 四项与两项规则开关可在 Cloth 配置界面覆盖；规则第三项 BAN_HEAL 见下方注）

| 常量 | 默认 | 作用 |
|---|---|---|
| `STRICT_SHELL` | `true` | 壳是否严格免疫（默认值，界面“规则”可改） |
| `PLAYER_DP_ENABLED` | `true` | 玩家伤害转耐久是否启用（仍是常量） |
| `PLAYER_DP_FILTER_ENVIRONMENTAL` | `false` | 是否只吸收战斗伤害（默认值，界面“规则”可改） |
| `PLAYER_MELEE_REWORK` | `true` | 普通近战是否走六维公式（仍是常量） |
| `RENDER_BARS` | `true` | 是否画头顶 DP 条（默认值，界面“DP HUD”可改） |
| `MAX_RENDER_DISTANCE` / `HEIGHT_OFFSET` / `HUD_SIZE` / `HUD_SCALE` | 64 / 0.5 / 20 / 0.026666672 | 与原版 `GUI_CONF` 同名同值（前三个可在界面改） |

> 规则分类里的第三项是玩家禁疗 `BAN_HEAL`：它不在 `DpConfig` 中，默认值来自
> `BanHeal.DEFAULT_BAN_HEAL`（`true`），同样可在 Cloth 界面“规则”里改；详见 [ban-heal.md](ban-heal.md)。

### 2.9 与技能的联动

`CombatUtil.HPAttack` / `DPAttack` 原来用 `getAbsorptionAmount() > 0` 判断"有没有盾"，
移植 DP 后改为 `DpService.dp(target) > 0`，这样：

- 星癌体（壳）仍然吃"对 DP +30%"；
- 以武器耐久为 DP 的玩家也会被算作"有 DP"，技能文案里的 `对DP+30%` 才真正生效。

---

## 3. 与 1.12.2 的差异

| 项 | 1.12.2 | 本项目 | 原因 |
|---|---|---|---|
| 玩家伤害抵消 | `event.setAmount(0)`，后续流程继续 | `ALLOW_DAMAGE` 返回 `false`，整次伤害取消 | 1.21.1 没有可改数值的伤害事件 |
| 玩家耐久耗尽 | 继续无限吸收 | DP 空 → 溢出伤害正常结算 | 修正原版 bug，见下 |
| 玩家 DP 取值（无武器） | 客户端读 `DP_LOSS_SYNC`（其实是损失量）、服务端读 absorption | 统一 `dp()` | 原版客户端/服务端口径不一致 |
| 破壳免疫的实现位置 | `isEntityInvulnerable` + 自定义 `damageEntity` | `isInvulnerableTo` + `damage` | 1.21.1 的吸收结算已内建 |
| 近战取消后的手感 | 原版只取消伤害事件，击退/消耗仍在 | 手动补击退与消耗 | `AttackEntityCallback` 取消的是整次攻击 |
| HUD 渲染 | GL11 立即模式 | `RenderLayer.getDebugQuads` + `VertexConsumer` | 1.21.1 渲染管线（层选择踩过的坑见 §2.5.1） |
| 破壳粒子 | `EnumParticleTypes.BLOCK_CRACK` + 方块 stateId | `BlockStateParticleEffect(BLOCK, 蓝釉陶瓦)` | 1.21.1 粒子 API |

> **关于"无限吸收"**：原版 `ItemSeraphBase#onHit` 不检查 `is_broken`，
> 而 `setDamage` 会把耐久夹在上限，于是武器坏了以后每次受伤仍然 `setAmount(0)`，
> 玩家可以靠一把坏武器永久免伤。本工程把"已损坏"视为 DP 已空，
> 并在耐久只够吸一部分时把溢出量重新结算，这是 DP 语义下的必要修正。

---

## 4. 验证

### 4.1 无头自检（`HBR_MC_SELFTEST=true`）

`SeraphSelfTest#checkDp` 覆盖星癌体壳、破壳规则、破壳反馈、`damageDp` 扣减与损失同步：

```
（自测输出见 §4.3）
```

玩家侧"武器耐久当 DP"需要真实玩家，无头服务端测不了，进游戏验证：
拿一把炽天使站在星癌体面前挨打（DP 条下降、血量不掉）；把耐久打空后继续挨打（开始掉血）。

### 4.2 游戏内验证清单

1. `/summon hbr_mc:c_slasher`，观察头顶出现青色 DP 条（长度 = 壳量）；
2. 空手/木剑打它：**打不动**（有"当当"的铁砧音）；
3. 拿炽天使打它：壳掉、破壳瞬间有玻璃破碎音 + 蓝釉陶瓦粒子，且它短暂获得「反作用力」；
4. 壳破后继续打：正常掉血（DP 条消失）；
5. 玩家自己拿炽天使被怪打：武器耐久下降、血量不掉；耐久打空后开始掉血；
6. 用 RapidFire SS 的流星/散射命中带壳目标，伤害应为"对 DP +30%"档。

### 4.3 自检输出

```
[自测] OK   星癌体实体可创建
[自测] OK   壳 = DP，上限 20（实际 20.0）
[自测] OK   壳 = DP，当前 20（实际 20.0）
[自测] OK   普通来源不能破壳
[自测] OK   虚空伤害可以破壳
[自测] OK   壳未破时免疫普通来源
[自测] OK   普通来源被完全挡下（不扣壳不扣血）
[自测] OK   可破壳来源打穿壳（吸收归零）
[自测] OK   破壳后获得反作用力
[自测] OK   damageDp 吸收 7（实际 7.0）
[自测] OK   扣减后 DP = 13（实际 13.0）
[自测] OK   DP_LOSS_SYNC = 7（实际 7.0）
[自测] OK   壳破后普通伤害正常结算
[自测] OK   弹丸命中目标并造成伤害（20.000 -> 0.000）
...
[自测] ===== 结束：108 项检查，0 项失败 =====
[自测] RESULT OK
```

> 以上只是 DP 相关的节选；完整自检共 108 项（含 BAN_HEAL 与补给箱，见 [ban-heal.md](ban-heal.md) §6.2）。

---

## 5. 文件清单

| 文件 | 作用 |
|---|---|
| [DpService.java](../src/main/java/com/hbr_mc/combat/DpService.java) | DP 读写、扣减、破壳判定、损失同步 |
| [DpConfig.java](../src/main/java/com/hbr_mc/combat/DpConfig.java) | 开关与 HUD 数值 |
| [SeraphDamageAbsorb.java](../src/main/java/com/hbr_mc/event/SeraphDamageAbsorb.java) | 玩家侧：伤害 → 武器耐久（DP 优先、溢出转血） |
| [SeraphAttackRework.java](../src/main/java/com/hbr_mc/event/SeraphAttackRework.java) | 普通近战走六维公式 |
| [EntityCancer.java](../src/main/java/com/hbr_mc/entity/EntityCancer.java) | 怪物侧壳：`setDpMax` / 免疫 / 破壳反馈 |
| [CancerBreakLayer.java](../src/client/java/com/hbr_mc/client/renderer/CancerBreakLayer.java) | 破壳后的破碎/发光贴图（对应原版 `LayerBreak`） |
| `assets/hbr_mc/textures/entity/cancer_break.png` | 破碎贴图（128×128，从 1.12.2 搬入） |
| [DpBarRenderer.java](../src/client/java/com/hbr_mc/client/renderer/DpBarRenderer.java) | 头顶 DP 条 |
| [ModAttributes.java](../src/main/java/com/hbr_mc/attribute/ModAttributes.java) | `DP_MAX`（tracked）/ `DP_LOSS_SYNC` |
| [CombatUtil.java](../src/main/java/com/hbr_mc/combat/CombatUtil.java) | `canBreakShield`、对 DP 加成口径 |

---

## 6. 仍需确认 / 后续

1. **耐久 + 吸收是否相加**：原版 `getRemainDP` 对玩家是"耐久 + 吸收"，HUD 会把金心也算进 DP；
   目前照抄。若想改成二选一，改 `DpService.dp` 一处即可。
2. **虚空/摔落是否仍被吸收**：原版会（拿着炽天使掉不进虚空）。默认保留，
   可在配置界面“规则”里打开“玩家 DP 过滤环境伤害”（`HbrCommonConfig.playerDpFilterEnvironmental`）。
3. **严格壳的体验**：没有炽天使的玩家完全打不动星癌体；若觉得太硬，在界面“规则”里关掉严格壳
   （默认仍是原版的 `true`）。
4. **DP 的 GUI 配置**：已按原版 `GUI_CONF` 的四项实现，见 §7；`DpConfig` 里对应常量只作为默认值。
5. **玩家 DP 条位置**：原版给所有实体（含自己）画；本工程同样包含自己（第一人称时看不到，
   第三人称能看到头顶条）。

---

## 7. HBR_MC 配置界面（Cloth Config）

三个分类：**DP HUD**（对应 1.12.2 `ModConfig.GUI_CONF` 的四个字段）、**规则**
（`STRICT_SHELL` / `PLAYER_DP_FILTER_ENVIRONMENTAL` / `BAN_HEAL` / `ALLOW_SPOILERS`，默认值与原版一致；
BAN_HEAL 详见 [ban-heal.md](ban-heal.md)）与 **进度**
（三项奖励石英数，详见 [advancement-port.md](advancement-port.md) §4），
界面用 Cloth Config API（`15.0.140`）实现。

**入口**

- 默认按键 **`K`**（`key.hbr_mc.config`，可在“选项 → 控制”里改）；
- 客户端命令 **`/hbrconfig`**（旧名 `/dpconfig` 保留）。
- 界面标题是“HBR_MC 设置”，包含三个分类：**DP HUD**、**规则**、**进度**。

**条目**（`HbrConfigScreen` → DP HUD 分类）

| 条目 | 字段 | 默认值 | 范围 | 对应原版 |
|---|---|---|---|---|
| 显示头顶 DP 条 | `renderBars` | `true` | 开关 | `RENDER_DP` |
| 高度偏移（格） | `heightOffset` | `0.5` | 0 ~ 5 | `GUI_Y` |
| 最大显示距离（格） | `maxRenderDistance` | `64` | 8 ~ 512 | `MAX_RENDER_HUD_DISTANCE` |
| 条宽（半宽） | `hudSize` | `20` | 4 ~ 128 | `RENDER_HUD_SIZE` |

**条目**（规则分类）

| 条目 | 字段 | 默认值 | 说明 |
|---|---|---|---|
| 严格壳 | `strictShell` | `true` | 壳只允许炽天使持有者、本 mod 弹丸、虚空打破 |
| 玩家 DP 过滤环境伤害 | `playerDpFilterEnvironmental` | `false` | 开启后摔落/虚空/窒息不再被 DP 吸收 |
| 禁止玩家回血（BAN_HEAL） | `banHeal` | `true` | 取消玩家经 `LivingEntity#heal` 的回血（自然/饱和恢复、再生、瞬间治疗、金苹果等）；只有治疗补给箱被放行。详见 [ban-heal.md](ban-heal.md) |
| 允许剧透内容 | `allowSpoilers` | `false` | 开启后：炽天使击杀玩家授予隐藏进度 `main/kula`、普通史莱姆死亡 10% 掉落花环、剧透物品提示框去混淆（对应原版 `ALLOW_SPOILERS`） |

**条目**（进度分类）

| 条目 | 字段 | 默认值 | 范围 | 对应原版 |
|---|---|---|---|---|
| 石英奖励：普通进度（task） | `crystalPerTask` | `0` | 0 ~ 999 | `CRYSTAL_PER_TASK` |
| 石英奖励：目标进度（goal） | `crystalPerGoal` | `0` | 0 ~ 999 | `CRYSTAL_PER_GOAL` |
| 石英奖励：挑战进度（challenge） | `crystalPerChallenge` | `6` | 0 ~ 999 | `CRYSTAL_PER_CHALL` |

**存取**

- DP HUD：`config/hbr_mc/dp-client.json`；读取时范围夹断，手改 JSON 也不会出现异常尺寸；
  文件不存在时使用 `DpConfig` 里的默认值（与原版一致）。
- 规则 + 进度：`config/hbr_mc/common.json` 的 `strictShell` / `playerDpFilterEnvironmental` /
  `banHeal` / `allowSpoilers` / `crystalPerTask` / `crystalPerGoal` / `crystalPerChallenge`；
  服务端命令 `/hbr_mc strict_shell|env_filter|ban_heal|spoilers [true|false]` 与
  `/hbr_mc rewards [task|goal|challenge] [count]` 也写这份文件（权限 2）。
- “保存并退出”时 Cloth Config 同时调用 `DpClientConfig#save` 和 `HbrCommonConfig#save`。

**依赖**

- `build.gradle`：shedaniel maven + `modImplementation me.shedaniel.cloth:cloth-config-fabric:15.0.140`；
- `fabric.mod.json`：`depends` 增加 `"cloth-config": ">=15.0.0"`（没有打包 JiJ，玩家需自行安装 Cloth Config）；
- 渲染侧只在 `DpBarRenderer` 读取这四项，其余（颜色、条高、缩放）仍是 `DpConfig` 常量。

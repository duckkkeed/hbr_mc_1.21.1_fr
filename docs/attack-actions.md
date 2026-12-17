# Seraph 复杂攻击动作（设计 + 落地清单）

> 适用：本仓库的 1.21.1 Fabric 分支。
>
> 目标：把 Seraph 武器从「点一下、同一 tick 瞬间结算 N 段伤害」升级成
> **有起手 → 判定 → 收招 → 连段**的动作，并让第三人称、第一人称都能看到对应姿态。
>
> 本文是**设计稿**：仓库里目前还没有这套代码，落地顺序见 §8。
> 先读 §0 的现状，能解释为什么现在「加个动画」会牵扯到服务端、网络和 mixin 三层。

---

## 0. 现状：为什么现在没有「动作」

| 层 | 现状 | 代码 |
|---|---|---|
| 输入 | 左键点到实体 → Fabric `AttackEntityCallback`；点空不会触发 | [SeraphAttackRework.java](../src/main/java/com/hbr_mc/event/SeraphAttackRework.java) |
| 结算 | 回调里**立刻**按 `hitCount` 循环 `CombatUtil.attackAsHBR`，同一 tick 打完全部段数 | 同上 |
| 技能 | 右键蓄力 20 tick → `finishUsing` 里**瞬间**结算 | [ItemSeraphBase.java](../src/main/java/com/hbr_mc/item/seraph/ItemSeraphBase.java) §563 |
| 物品 | 普通 `Item`，没有攻击动画；只有 `swingHand` 的原版挥臂 | 同上 |
| 客户端 | 只有提示框 / 模型 / HUD 渲染；**没有**自定义 payload、没有玩家模型或手持物品的 mixin | [hbr_mc.client.mixins.json](../src/client/resources/hbr_mc.client.mixins.json) |
| 同步 | 无自定义网络包；属性靠组件同步 | — |

结论：**缺的不是伤害，而是「时间轴」**。
现在「一次点击」= 一个瞬时事件；要变成「一个动作」，至少要补三层：

1. **服务端状态机**：谁在什么 tick 处于哪个阶段、哪一 tick 结算、什么时候能接下一段；
2. **S2C 同步**：把「谁、放了哪个动作、已经过了几 tick」告诉周围客户端；
3. **客户端表现**：改玩家手臂姿态（第三人称）、改手持物品变换（第一人称），再加刀光/音效/镜头。

---

## 1. 「复杂动作」拆成五个维度

以一次 3 段连击为例（20 TPS，1 tick = 50ms）：

```
段 1                段 2                段 3
tick 0   3   5      8   11  13          16   21      24
     |起手|判定|收招|  |起手|判定|收招|  ...  |起手|判定1|判定2|收招|
         ↑ 连段窗口（收招后 8 tick 内再点 → 接下一段）
```

| 维度 | 说明 | 放在哪 |
|---|---|---|
| **时间** | 起手 / 判定 / 收招 / 连段窗口，全部按 tick 计 | 服务端 `AttackMove` |
| **空间** | 扇形、圆、直线、单体；每段判定独立 | 服务端 `HitShape` |
| **位移** | 突进、后撤、原地；只在起手/判定帧施加 | 服务端 `setVelocity` |
| **表现** | 手臂关键帧、手持物品变换、刀光、音效、镜头 | 客户端（资源 + mixin） |
| **输入** | 连点、长按、潜行派生；点空也算不算 | 先服务端回调，后加 C2S |

武器差异只需要换**动作表**，不需要给 21 件武器各写一套逻辑：

| `EnumSeraphType` | 模式 | 建议动作 |
|---|---|---|
| `DOUBLE_SWORD` | SLASH | 2 段双斩 |
| `SWORD` | SLASH | 3 段三连斩 |
| `SCYTHE` | SLASH | 3 段横扫（末段两段判定） |
| `LARGE_SWORD` / `SHIELD` | SMASH | 1 段重击（长起手、大击退） |
| `CANNON` / `GUN` | SHOOT | **不接管近战**（保持原版「取消但不打」，伤害走右键技能）；可选：只发一个纯表现的后坐动作 |
| `null`（3 件 GlitterShadow） | — | 回退到 SWORD 的三连斩 |

> `getSeraphType()` 对 `GLITTER_SHADOW*` 三件是 `null`（见 [seraph-port.md](seraph-port.md) §11.4），
> 任何按 type 查表的代码都必须有回退，否则新动作直接 NPE。

---

## 2. 总体架构

```
[输入] 左键 / 右键
   │
   ▼
[服务端] AttackManager（唯一权威）
   ├─ 动作状态：startup → active(hit frames) → recovery → combo window
   ├─ 判定：HitShape + CombatUtil（六维 / DP / 破壳 / 多段）
   ├─ 位移：setVelocity + velocityModified
   └─ S2C：AttackAnimPayload(moveId, combo, elapsedTicks)
          │
          ▼
[客户端] AttackAnimations（只做表现）
   ├─ PlayerEntityModelMixin   第三人称手臂/身体姿态
   ├─ HeldItemRendererMixin    第一人称手持变换
   ├─ 粒子刀光 / 音效 / 镜头
   └─ 不参与任何伤害与命中判定
```

四条原则：

1. **服务端权威**：伤害、位移、冷却、连段全部在服务端算；客户端只根据包里的 `moveId` 找姿态。
2. **时间轴用 tick**：不要用毫秒，也不要用 `System.currentTimeMillis()` 做动画时钟。
3. **数据与表现分离**：`AttackMove`（判定/数值）在 common；`AttackPose`（关键帧）在客户端资源。
4. **原版客户端也要能打**：没有 S2C 通道时跳过动画，但伤害链路照常工作（见 §5.4）。

---

## 3. 数据模型

### 3.1 服务端动作数据（common）

```java
package com.hbr_mc.combat.action;

/** 一个完整动作的时间轴与判定。 */
public record AttackMove(
        Identifier id,
        int startup,        // 起手：不能取消、不能接下一段
        int active,         // 判定持续
        int recovery,       // 收招：不能行动，但可以预输入下一段
        int comboWindow,    // 收招结束后还能接下一段的 tick 数；0 = 不接
        float lunge,        // 起手位移冲量（格/tick），0 = 原地
        List<HitFrame> hits,
        SoundEvent swingSound,
        float swingPitch
) {
    public int totalTicks() {
        return startup + active + recovery;
    }

    /** tick 从 1 开始计（第一次 END_SERVER_TICK 后为 1）。 */
    public boolean isStartup(int tick) {
        return tick <= startup;
    }
}

/** 一次判定窗口。tick 相对动作开始，必须 >= startup + 1。 */
public record HitFrame(
        int tick,
        HitShape shape,
        CombatUtil.EnumAttrType attrType,
        CombatUtil.EnumDefType defType,
        float potency,      // 以 NORMAL_ATK_POWER 为单位（1.0 = 10 点基础威力）
        float cap,
        float knockback,
        int maxTargets
) {
}
```

判定形状用 sealed interface，避免每段写一堆 `if`：

```java
public sealed interface HitShape {
    boolean contains(Vec3d origin, Vec3d look, Entity target);

    /** 面前扇形：angleDegrees 为总张角。 */
    record Arc(float range, float angleDegrees, float verticalRange) implements HitShape {
        @Override
        public boolean contains(Vec3d origin, Vec3d look, Entity target) {
            Vec3d to = target.getBoundingBox().getCenter().subtract(origin);
            if (to.lengthSquared() > range * range) return false;
            if (Math.abs(to.y) > verticalRange) return false;

            Vec3d flatTo = new Vec3d(to.x, 0.0, to.z);
            Vec3d flatLook = new Vec3d(look.x, 0.0, look.z);
            if (flatTo.lengthSquared() < 1.0E-6 || flatLook.lengthSquared() < 1.0E-6) return true;
            double cos = flatLook.normalize().dotProduct(flatTo.normalize());
            return cos >= Math.cos(Math.toRadians(angleDegrees * 0.5));
        }
    }

    /** 以玩家为圆心的圆（横扫/回旋）。 */
    record Circle(float radius, float verticalRange) implements HitShape {
        @Override
        public boolean contains(Vec3d origin, Vec3d look, Entity target) {
            Vec3d to = target.getBoundingBox().getCenter().subtract(origin);
            return to.x * to.x + to.z * to.z <= radius * radius
                    && Math.abs(to.y) <= verticalRange;
        }
    }

    /** 突刺：沿视线方向的一条带。 */
    record Line(float length, float width, float verticalRange) implements HitShape {
        @Override
        public boolean contains(Vec3d origin, Vec3d look, Entity target) {
            Vec3d to = target.getBoundingBox().getCenter().subtract(origin);
            if (Math.abs(to.y) > verticalRange) return false;
            double forward = to.dotProduct(new Vec3d(look.x, 0.0, look.z).normalize());
            if (forward < 0.0 || forward > length) return false;
            double lateralSq = to.x * to.x + to.z * to.z - forward * forward;
            return lateralSq <= (width * 0.5) * (width * 0.5);
        }
    }
}
```

### 3.2 默认动作表（先按这张表做，实测再调）

`potency` 是 `NORMAL_ATK_POWER`（10）的倍数；`cap` 用 `NORMAL_ATK_CAP`（150）。
总伤害的目标：**一整轮连击 ≈ 原来 2~3 次点击的总和**，而不是把每次点击翻倍。

| 动作 id | 适用 | total | startup | 判定 tick | potency | 击退 | lunge | comboWindow |
|---|---|---|---|---|---|---|---|---|
| `slash_1` | DOUBLE_SWORD / SWORD | 10 | 3 | 4 | 0.8 | 0.25 | 0.10 | 8 |
| `slash_2` | 同上 | 10 | 3 | 3 | 0.9 | 0.25 | 0.10 | 8 |
| `slash_3` | 同上 | 16 | 5 | 6, 9 | 0.7 + 1.0 | 0.5 / 0.8 | 0.20 | 0 |
| `sweep_1/2/3` | SCYTHE | 12/12/18 | 4/3/6 | 5/4/7,10 | 0.8/0.9/0.8+1.0 | 0.3 | 0.12 | 10 |
| `smash_heavy` | LARGE_SWORD / SHIELD | 18 | 7 | 8 | 2.0 | 0.8 | 0.15 | 0 |
| `shoot_recoil` | CANNON / GUN（仅表现） | 12 | 3 | 4 | —（不结算） | 0.1 | -0.08（后撤） | 0 |

> `smash_heavy` 的 2.0 倍看起来高，但它有 7 tick 起手 + 1 tick 判定 + 10 tick 收招，DPS 与三连斩接近；
> 数值请以游戏内实测为准，不要在没测之前把它当平衡结论。

### 3.3 动画数据（客户端资源）

动画不放在 `AttackMove` 里，而是按 `moveId` 放到客户端资源：

```
assets/hbr_mc/attack_pose/slash_1.json
assets/hbr_mc/attack_pose/slash_2.json
...
```

`AttackMove` 只传 id；没装资源包 / 找不到文件时退化为「不播放自定义姿态」，不会崩。

格式（`length` 单位 tick，`t` 是 0~1 的归一化时间）：

```json
{
  "length": 10,
  "tracks": {
    "right_arm": {
      "pitch": [[0.00, -0.20], [0.18, -1.90], [0.32, 1.15], [0.55, 1.15], [1.00, -0.20]],
      "yaw":   [[0.00,  0.00], [0.18, -0.55], [0.32, 0.65], [1.00,  0.00]],
      "roll":  [[0.00,  0.00], [0.32, -0.35], [1.00,  0.00]]
    },
    "body": {
      "yaw":   [[0.00, 0.00], [0.18, -0.35], [0.32, 0.40], [1.00, 0.00]]
    },
    "first_person": {
      "z":     [[0.00, 0.00], [0.18, 0.18], [0.32, -0.22], [1.00, 0.00]],
      "rx":    [[0.00, 0.00], [0.18, -35.0], [0.32, 40.0], [1.00, 0.00]]
    }
  }
}
```

约定：

- 角度一律**弧度**（`first_person` 的 `rx/ry/rz` 用度，方便和 Blockbench 对齐）；
- `pitch` 正方向与 `ModelPart` 一致，**不要**在这里再套一层 `-`；
- 缺省通道 = 不改（保持原版姿态），不要写 0 覆盖；
- 采样用 `smoothstep`（`t*t*(3-2t)`）或分段 `easeOutCubic`，不要线性硬切；
- 关键帧数量控制在 4~6 个/通道，动作好坏主要看**节奏**，不是关键帧密度。

### 3.4 注册与按武器取动作

```java
public final class SeraphMoves {
    private static final Map<Identifier, AttackMove> MOVES = new HashMap<>();

    public static void registerDefaults() {
        // hit(tick, shape, potency, knockback) 是补全 attrType / cap / maxTargets 的工厂方法
        register(slash("slash_1", 10, 3, hit(4, ARC_120, 0.8F, 0.25F)));
        register(slash("slash_2", 10, 3, hit(3, ARC_120, 0.9F, 0.25F)));
        register(slash("slash_3", 16, 5, hit(6, ARC_140, 0.7F, 0.5F),
                                         hit(9, ARC_160, 1.0F, 0.8F)));
        register(smash("smash_heavy", 18, 7, hit(8, ARC_90, 2.0F, 0.8F)));
        // 仅表现，不给 HitFrame；由枪类的「取消但不打」分支单独播
        register(cosmetic("shoot_recoil", 12, 3));
    }

    /** 返回该武器的连段；空列表 = 不接管，走原版近战。 */
    public static List<Identifier> comboFor(ItemSeraphBase item) {
        EnumSeraphType type = item.getSeraphType();
        if (type == null) {
            return List.of(SLASH_1, SLASH_2, SLASH_3); // GlitterShadow 回退
        }
        return switch (type) {
            case DOUBLE_SWORD -> List.of(SLASH_1, SLASH_2);
            case SWORD -> List.of(SLASH_1, SLASH_2, SLASH_3);
            case SCYTHE -> List.of(SWEEP_1, SWEEP_2, SWEEP_3);
            case LARGE_SWORD, SHIELD -> List.of(SMASH_HEAVY);
            // 炮/枪：原版就是「取消但不打」，不要给近战判定；
            // 想让它们有后坐观感，在 SeraphAttackRework 的炮分支里单独 playCosmetic(...)。
            case CANNON, GUN -> List.of();
        };
    }
}
```

`ItemSeraphBase` 只需要加一个可覆写入口，21 件物品不用改：

```java
/** 该物品的普通攻击连段；返回空表示不接管（走原版/旧逻辑）。 */
public List<Identifier> getAttackCombo(ItemStack stack) {
    return SeraphMoves.comboFor(this);
}
```

这样：
- 新增武器只需 `super(..., EnumSeraphType.XXX)`，自动拿到同类动作；
- 想给某一件武器单独做动作，覆写 `getAttackCombo` 即可；
- 不想被动作系统接管的武器，返回 `List.of()`。

---

## 4. 服务端状态机

### 4.1 生命周期

新增 `com.hbr_mc.combat.action.AttackManager`，在 `HBR_MC#onInitialize` 里 `AttackManager.register()`：

```java
public final class AttackManager {
    private static final Map<UUID, ActiveAttack> ACTIVE = new HashMap<>();
    private static final Map<UUID, ComboState> COMBO = new HashMap<>();

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(AttackManager::tickAll);
    }

    /** 由 SeraphAttackRework 调用；返回 true 表示本系统接管了这次攻击。 */
    public static boolean tryStart(ServerPlayerEntity player, LivingEntity target) {
        // 1. 基本校验：活着、非旁观、主手可用炽天使、没在蓄力、没在动作中
        // 2. 攻击冷却：player.getAttackCooldownProgress(0.5F) >= 0.9F
        // 3. 取连段；空 -> false
        // 4. 取下一段：COMBO 还在窗口内 -> index+1，否则 0
        // 5. ACTIVE.put(uuid, new ActiveAttack(...))
        // 6. 同步：sendAnim(player, move, index, 0)
        // 7. player.resetLastAttackedTicks(); player.addExhaustion(0.1F);
        // 8. return true
    }

    private static void tickAll(MinecraftServer server) {
        Iterator<Map.Entry<UUID, ActiveAttack>> it = ACTIVE.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            ServerPlayerEntity player = server.getPlayerManager().getPlayer(entry.getKey());
            ActiveAttack atk = entry.getValue();

            if (!canContinue(player, atk)) {
                it.remove();
                continue; // 换武器/死亡/蓄力 -> 直接取消，不保留连段
            }

            atk.tick++;
            if (atk.tick == 1 && atk.move.lunge() != 0.0F) {
                applyLunge(player, atk.move.lunge());
            }
            for (HitFrame frame : atk.move.hits()) {
                if (frame.tick() == atk.tick) {
                    applyHit(player, atk, frame);
                }
            }
            if (atk.tick >= atk.move.totalTicks()) {
                it.remove();
                // 记录连段窗口：COMBO.put(uuid, new ComboState(atk.combo, now + move.comboWindow()))
            }
        }
    }
}
```

`tick` 的语义要钉死：**动作开始的那个 tick 为 0，之后每个 `END_SERVER_TICK` +1**。
所以 `HitFrame.tick = 4` 表示「开始后第 4 个服务端 tick 结算」，不是第 4 个 tick 内。

### 4.2 连段

```java
record ComboState(int index, long windowEndTick) {}

// tryStart 里：
long now = player.getServerWorld().getTime();
ComboState combo = COMBO.get(player.getUuid());
int next;
if (combo != null && now <= combo.windowEndTick() && combo.index() + 1 < moves.size()) {
    next = combo.index() + 1;
} else {
    next = 0;
}
```

规则：

- 收招结束才写 `windowEndTick = now + comboWindow`；窗口内再点 → 下一段；
- 窗口外 → 从第 1 段重来；
- 换武器、损坏、死亡、切换维度 → 清 `COMBO`；
- 预输入（recovery 期间点击）可以先缓存 `queuedAttack`，收招结束再启动，手感会好很多；
  第一版可以先不做，直接用 `comboWindow` 兜底。

### 4.3 判定

```java
private static void applyHit(ServerPlayerEntity player, ActiveAttack atk, HitFrame frame) {
    ServerWorld world = player.getServerWorld();
    Vec3d origin = player.getPos().add(0.0, player.getStandingEyeHeight() * 0.5, 0.0);
    Vec3d look = player.getRotationVec(1.0F);

    Box search = new Box(origin, origin).expand(frame.shape() instanceof HitShape.Arc arc
            ? arc.range() : 5.0);
    List<LivingEntity> targets = world.getEntitiesByClass(LivingEntity.class, search,
            e -> isValidTarget(player, e));
    targets.sort(Comparator.comparingDouble(e -> e.squaredDistanceTo(player)));

    int count = 0;
    for (LivingEntity target : targets) {
        if (count >= frame.maxTargets()) break;
        if (!frame.shape().contains(origin, look, target)) continue;
        if (!player.canSee(target)) continue; // 可选；单体技能建议保留

        // 与现有系统完全同一条伤害链路：六维 / DP / 破壳 / 多段无敌帧
        CombatUtil.attackAsHBR(player, target, frame.attrType(), frame.defType(),
                CombatConfig.NORMAL_ATK_POWER * frame.potency(), frame.cap());

        applyKnockback(player, target, frame.knockback());
        count++;
    }

    playHitEffects(world, player, atk.move(), frame, count > 0);
}
```

要点：

- `CombatUtil.attackAsHBR` 内部已经 `target.timeUntilRegen = 0`（见 [CombatUtil.java](../src/main/java/com/hbr_mc/combat/CombatUtil.java#L249-L298)），
  **不要在调用前再清零一次**；也不要自己调 `target.damage(...)`，否则 DP/壳规则会绕过。
- 单体动作把 `maxTargets` 设 1，并按「离玩家最近」排序，保证打的是面前的怪而不是侧后的。
- `isValidTarget`：`isAlive()`、`isAttackable()`、不是自己、`!player.isTeammate(e)`、不是旁观者、
  不在创造无敌、没骑乘/睡觉（按需要）；星癌体的壳由 `DpService` 处理，不用在这里判。
- `canSee` 对近战通常可以省；有高低差/隔墙需求时再加，且只对最终候选目标调用。
- `applyKnockback` 用「目标 - 玩家」的水平方向，不要用玩家 yaw 硬算：
  ```java
  Vec3d dir = target.getPos().subtract(player.getPos());
  Vec3d flat = new Vec3d(dir.x, 0.0, dir.z).normalize();
  target.takeKnockback(strength, flat.x, flat.z);
  if (strength > 0.5F) target.addVelocity(0.0, 0.12, 0.0);
  ```

### 4.4 位移

```java
private static void applyLunge(ServerPlayerEntity player, float lunge) {
    Vec3d dir = new Vec3d(player.getRotationVec(1.0F).x, 0.0, player.getRotationVec(1.0F).z).normalize();
    double y = player.isOnGround() ? 0.0 : player.getVelocity().y;
    player.setVelocity(dir.multiply(lunge).add(0.0, y, 0.0));
    player.velocityModified = true;   // 1.21.1 的 setVelocity 不会自动置位
}
```

- 一次性冲量适合短突进；长距离冲刺应拆成「每 tick 加一点」，否则会被服务器纠正/撞墙。
- 位移只在 `tick == 1`（或专门的位移帧）施加，收招阶段不要再推。
- 客户端预测是 P3 的事；第一版接受轻微橡皮筋。

### 4.5 与现有系统的衔接

**`SeraphAttackRework`** 保留类名和注册点，内部改成：

```java
if (seraph instanceof ItemSeraphCannonBase) {
    // 原行为：炮类不走近战。想给它一点观感，可以只发纯表现包（没有 HitFrame，不结算伤害）：
    // AttackManager.playCosmetic((ServerPlayerEntity) player, SeraphMoves.SHOOT_RECOIL);
    return ActionResult.FAIL;
}
if (!AttackManager.tryStart((ServerPlayerEntity) player, target)) {
    return ActionResult.PASS; // 不接管：保留原版近战
}
return ActionResult.FAIL;     // 接管：取消原版伤害，由 hit frame 结算
```

同时保留原有的 `world.isClient`、`DpConfig.PLAYER_MELEE_REWORK`、
`SeraphUtil.canAttackWithMainHandSeraph`、`target instanceof LivingEntity` 四道 guard。

**关键取舍：打普通怪要不要也走六维公式？**

现有逻辑只在「目标是玩家 或 `DpService.dpMax(target) > 0`」时接管
（见 [SeraphAttackRework.java](../src/main/java/com/hbr_mc/event/SeraphAttackRework.java#L69-L73)）。
如果新系统对所有怪都 `FAIL` 并用自己的判定，等于把普通怪的伤害也改成六维公式，
是一次平衡改动。建议：

- 第一版**保持原门槛**：门槛外返回 `PASS`，只发一个「纯表现」动作包（不改伤害）；
- 想统一时加 `DpConfig.PLAYER_MELEE_REWORK_ALL_TARGETS`，单独开关、单独测。

**耐久**：`ItemSeraphBase#postHit` 仍返回 `false`；我们的伤害走 `CombatUtil.attackAsHBR`
（内部再调 `target.damage`），不会触发 `postHit`，所以「命中不掉耐久」的语义保持不变
（见 [seraph-port.md](seraph-port.md) §1）。

**冷却**：不要用 `player.getItemCooldownManager().set(item, ...)` 做攻击冷却——
它是按 `Item` 记的，会和右键技能、传送共用一个 key。攻击节奏用 `AttackManager` 内部的
`lastAttackTick` / `comboWindow`，或者只用原版 `getAttackCooldownProgress`。

**原版被取消后丢的东西**（需要手动补）：

| 原版行为 | 补偿 |
|---|---|
| `resetLastAttackedTicks()` | 在 `tryStart` 里补 |
| 挥击消耗 `addExhaustion(0.1)` | 在 `tryStart` 里补一次 |
| 击退 / 冲刺击退 | 由 `HitFrame.knockback` 补 |
| `Stats.USED` / `swingHand` | 在第一个 hit frame 补 `swingHand` 和统计 |
| 附魔 `EnchantmentHelper.onTargetDamaged` | 目前 Seraph 不靠附魔；若以后要，在 `applyHit` 里补 |
| 暴击/横扫 | 六维公式里的 `checkCritical` 已经覆盖暴击；横扫由 `Arc` 形状覆盖 |

### 4.6 中断条件

`canContinue` 至少检查：

- `player == null || player.isRemoved() || player.isDead() || player.isSpectator()`
- `player.getMainHandStack().getItem() != atk.item()`（换武器）
- `ItemSeraphBase.isBroken(player.getMainHandStack())`（打坏了）
- `player.isUsingItem()`（开始蓄力/喝药）
- `player.getWorld() != atk.world()` 或切维度
- 服务端停止 → `ServerLifecycleEvents.SERVER_STOPPED` 清空两张 map

---

## 5. 网络同步

### 5.1 Payload

```java
package com.hbr_mc.network;

public record AttackAnimPayload(int entityId, Identifier moveId, int combo, int elapsedTicks)
        implements CustomPayload {

    public static final CustomPayload.Id<AttackAnimPayload> ID =
            new CustomPayload.Id<>(HBR_MC.id("attack_anim"));

    public static final PacketCodec<RegistryByteBuf, AttackAnimPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.VAR_INT, AttackAnimPayload::entityId,
            Identifier.PACKET_CODEC, AttackAnimPayload::moveId,
            PacketCodecs.VAR_INT, AttackAnimPayload::combo,
            PacketCodecs.VAR_INT, AttackAnimPayload::elapsedTicks,
            AttackAnimPayload::new);

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
```

**为什么是 `elapsedTicks` 而不是 `startAge`**：
客户端实体的 `age` 和服务端实体的 `age` 不一定从同一个值开始（实体生成时机不同），
直接传「服务端起始 age」会让动画整体偏移一个常量。传「发包时已经过了几 tick」，
客户端收到时用 `localStartAge = entity.age - elapsedTicks` 反推，和两边 age 的差值无关。

### 5.2 注册与收发

common（`HBR_MC#onInitialize`）：

```java
PayloadTypeRegistry.playS2C().register(AttackAnimPayload.ID, AttackAnimPayload.CODEC);
```

客户端（`HBR_MCClient#onInitializeClient`）：

```java
ClientPlayNetworking.registerGlobalReceiver(AttackAnimPayload.ID, (payload, context) ->
        context.client().execute(() -> AttackAnimations.start(payload)));
```

服务端发送：

```java
public static void sendAnim(ServerPlayerEntity source, ServerPlayerEntity target,
                            AttackMove move, int combo, int elapsedTicks) {
    if (!ServerPlayNetworking.canSend(target, AttackAnimPayload.ID)) {
        return; // 原版/未装 mod 的客户端：跳过，不打扰
    }
    ServerPlayNetworking.send(target, new AttackAnimPayload(
            source.getId(), move.id(), combo, elapsedTicks));
}
```

发给谁：

- 自己（第一人称/第三人称都要用）；
- `source.getServerWorld().getPlayers(p -> p != source && p.squaredDistanceTo(source) < 64 * 64)`；
- 距离可配置；动作很短，不需要补发给后加入的玩家。

### 5.3 客户端时钟

```java
void start(AttackAnimPayload payload) {
    Entity entity = MinecraftClient.getInstance().world.getEntityById(payload.entityId());
    if (!(entity instanceof PlayerEntity player)) return;
    AttackMove move = SeraphMoves.get(payload.moveId());
    if (move == null) return;

    long localStartAge = player.age - payload.elapsedTicks();
    ACTIVE.put(player.getId(), new ClientAnim(player, move, payload.combo(), localStartAge));
}
```

渲染时 `PlayerEntityModel#setAngles` 拿到的 `animationProgress` 就是
`entity.age + tickDelta`（1.21.1 `LivingEntityRenderer#getAnimationProgress` 的返回值，
再作为第 4 个参数传给 `setAngles`），所以：

```java
float elapsed = animationProgress - anim.localStartAge;
float t = MathHelper.clamp(elapsed / move.totalTicks(), 0.0F, 1.0F);
```

不需要额外拿 `tickDelta`，也不用 `world.getTime()`。

清理：`elapsed > totalTicks + 5` 就移除；实体卸载/换维度时整表清空。

### 5.4 兼容性

| 场景 | 行为 |
|---|---|
| 客户端装了 mod、服务端装了 | 完整动作 + 动画 |
| 客户端没装、服务端装了 | `ServerPlayNetworking.canSend` 为 false，跳过 S2C；伤害/连段仍由服务端算 |
| 客户端装了、服务端没装 | 客户端不要发任何 C2S（用 `ClientPlayNetworking.canSend` 判断）；`AttackEntityCallback` 在客户端返回 `PASS`，保持原版行为 |
| 单机 | 同「都装了」 |

**P1 不引入 C2S**，只用服务端 `AttackEntityCallback` 作为输入：
这样即使客户端没装 mod 也能打，只是看不到动画。
点空（没有实体）不会触发，所以第一版连段要求「点到怪」；点空连段放 P2（见 §8）。

---

## 6. 客户端表现

### 6.1 第三人称：`PlayerEntityModelMixin`

新建 `src/client/java/com/hbr_mc/client/mixin/PlayerEntityModelMixin.java`，
并加入 [hbr_mc.client.mixins.json](../src/client/resources/hbr_mc.client.mixins.json) 的 `client` 列表。

```java
@Mixin(PlayerEntityModel.class)
public abstract class PlayerEntityModelMixin {

    @Inject(method = "setAngles", at = @At("TAIL"))
    private void hbr$applyAttackPose(LivingEntity entity,
                                     float limbAngle, float limbDistance, float animationProgress,
                                     float headYaw, float headPitch, CallbackInfo ci) {
        // PlayerEntityModel<T extends LivingEntity>：泛型擦除后首参是 LivingEntity，
        // handler 必须写 LivingEntity，再在方法体里判断/强转；写 PlayerEntity 会匹配不上。
        if (!(entity instanceof PlayerEntity player)) return;
        AttackPose pose = AttackAnimations.poseFor(player, animationProgress);
        if (pose == null) return;

        PlayerEntityModel<?> model = (PlayerEntityModel<?>) (Object) this;
        BipedEntityModel<?> biped = (BipedEntityModel<?>) (Object) this;

        // 以原版姿态为起点做权重混合，避免动作开始时硬切
        float keep = AttackAnimations.blendWeight(player, animationProgress);
        biped.rightArm.pitch = MathHelper.lerp(keep, biped.rightArm.pitch, pose.rightPitch());
        biped.rightArm.yaw   = MathHelper.lerp(keep, biped.rightArm.yaw,   pose.rightYaw());
        biped.rightArm.roll  = MathHelper.lerp(keep, biped.rightArm.roll,  pose.rightRoll());
        // 需要双手/身体时同样处理 leftArm / body / head

        // 关键：PlayerEntityModel#setAngles 在 super 里已经 copy 过袖套了，
        // TAIL 再改手臂，袖套不会自动跟随，必须再 copy 一次。
        model.rightSleeve.copyTransform(biped.rightArm);
        model.leftSleeve.copyTransform(biped.leftArm);
        model.jacket.copyTransform(biped.body);
    }
}
```

为什么这样能生效：

- `PlayerEntityModel#setAngles` 先 `super.setAngles(...)`（`BipedEntityModel` 设置手臂 + `animateArms`），
  然后 copy 袖套；我们的 `TAIL` 在最后，改的是最终值；
- 盔甲层 `ArmorFeatureRenderer` 在渲染时会 `getContextModel().copyBipedStateTo(armorModel)`，
  所以盔甲会**自动**跟着新手臂姿态走，不需要额外 mixin；
- 手持物品 `HeldItemFeatureRenderer` 用 `model.setArmAngle(arm, matrices)`，也会自动跟随。

坑：`rightSleeve` / `leftSleeve` / `jacket` 是 `PlayerEntityModel` 的 public 字段，
但 `rightArm` / `leftArm` / `body` 在父类 `BipedEntityModel`，不要用 `@Shadow` 去影子父类字段
（Mixin 只认目标类自己声明的成员）；直接强转成 `BipedEntityModel` 访问即可。

### 6.2 第一人称：`HeldItemRendererMixin`

```java
@Mixin(HeldItemRenderer.class)
public abstract class HeldItemRendererMixin {

    @Unique private boolean hbr$pushed;

    @Inject(method = "renderFirstPersonItem", at = @At("HEAD"))
    private void hbr$begin(AbstractClientPlayerEntity player, float tickDelta, float pitch, Hand hand,
                           float swingProgress, ItemStack item, float equipProgress,
                           MatrixStack matrices, VertexConsumerProvider consumers, int light,
                           CallbackInfo ci) {
        if (hand != Hand.MAIN_HAND || item.isEmpty()) return;
        FirstPersonPose pose = AttackAnimations.firstPersonPose(player, item, tickDelta);
        if (pose == null) return;

        matrices.push();
        matrices.translate(pose.x(), pose.y(), pose.z());
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(pose.rx()));
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(pose.ry()));
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(pose.rz()));
        matrices.scale(pose.scale(), pose.scale(), pose.scale());
        hbr$pushed = true;
    }

    @Inject(method = "renderFirstPersonItem", at = @At("RETURN"))
    private void hbr$end(AbstractClientPlayerEntity player, float tickDelta, float pitch, Hand hand,
                         float swingProgress, ItemStack item, float equipProgress,
                         MatrixStack matrices, VertexConsumerProvider consumers, int light,
                         CallbackInfo ci) {
        if (!hbr$pushed) return;
        hbr$pushed = false;
        matrices.pop();
    }
}
```

注意：

- `renderFirstPersonItem` 是 **private**，且方法内有多个 `return`；`@At("RETURN")` 会命中每个返回点，
  所以 push/pop 能配对。若方法抛异常，pop 不会执行；追求稳可以用 MixinExtras 的 `@WrapOperation`
  或 `try/finally`。
- 这个方法主手/副手各调一次，只处理 `hand == MAIN_HAND` 且主手是 Seraph 的情况。
- 原版在方法内部还会施加 `applyEquipOffset` / `applySwingOffset`；我们的变换是**外层**，
  两者会叠加。若叠加太夸张，可在 `HEAD` 用 `@ModifyVariable` 把 `swingProgress` 压到 0。
- 变换顺序：先平移再旋转，手感更像「把武器往前送再挥」；反过来会绕着手臂根部转。

### 6.3 蓄力 / 施法姿势（不需要网络）

`isUsingItem()` 是实体状态，本身就会同步，所以「右键蓄力」的姿势可以完全客户端算：

```java
// PlayerEntityModelMixin 里，applyAttackPose 之后：
if (entity.isUsingItem() && entity.getActiveItem().getItem() instanceof ItemSeraphBase) {
    float charge = entity.getItemUseTime() / 20.0F; // 0..1
    // 双手前推/举刀，按 charge 插值
}
```

技能释放：在 `postCastSkill` 里额外发一个 `cast` 动作包（`moveId = "cast_<weapon>"`），
客户端放 12~20 tick 的施法姿态；**伤害仍保持现在的瞬间结算**。
这样不用改 21 件武器的 `castSkill*`，就能先有「技能动作」的观感。

如果以后要让技能伤害也踩在判定帧上，需要把 `castSkill*` 改成「登记动作 → 由 AttackManager 结算」，
那是 P4 的独立重构，不要和普通攻击混在一起做。

### 6.4 刀光

**P1：粒子版（推荐先做）**

```java
ServerWorld world = player.getServerWorld();
Vec3d center = player.getPos().add(player.getRotationVec(1.0F).multiply(1.2)).add(0, 1.0, 0);
world.spawnParticles(ParticleTypes.SWEEP_ATTACK, center.x, center.y, center.z,
        1, 0.0, 0.0, 0.0, 0.0);
```

- 服务端生成，所有客户端可见，不需要自定义渲染；
- 沿扇形再撒几个 `ParticleTypes.CRIT` / `ENCHANTED_HIT` 就有「命中」感；
- 成本低，先验证节奏，再考虑几何刀光。

**P3：几何刀光（真正的拖尾）**

- 在 `WorldRenderEvents.AFTER_ENTITIES` 里画三角带；
- 用 `RenderLayer.getEntityTranslucentEmissive(texture)`，纹理放
  `assets/hbr_mc/textures/particle/slash_trail.png`；
- 顶点坐标要相对相机（`context.camera()` 的 pos），否则会飘；
- 记录最近 N 帧的「武器尖端」世界坐标，按时间衰减 alpha；
- 尖端位置可以先从玩家眼睛 + yaw/pitch + 动作进度估算，精确做法是在
  `PlayerEntityRenderer` 里抓手臂矩阵（更复杂，P4 再说）。

### 6.5 音效与镜头

- 起手：`SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP`（低音量、pitch 1.1）；
- 命中：`ENTITY_PLAYER_ATTACK_STRONG` / `ENTITY_PLAYER_ATTACK_CRIT`，按 combo 升 pitch；
- 重击：`ENTITY_GENERIC_EXPLODE` + `BLOCK_ANVIL_LAND`（参考 `CLAVIS` 现有音效）；
- 镜头：FOV 短促变化 / 轻微 roll 需要 mixin `GameRenderer` 或 `Camera`，放 P4；
- 命中停顿（hitstop）会冻结服务端 tick，牵一发动全身，不建议在第一版做。

### 6.6 可选后端：PAL / PlayerAnimator

如果以后动作数量上去了（>10 套）或需要 Blockbench 精细关键帧，可以把「姿态采样」换成动画库：

| 方案 | 依赖 | 表现力 | 工作量 | 风险 |
|---|---|---|---|---|
| 本文的自建关键帧 | 无 | 中：手臂/身体/手持物品 | 中 | Mixin 与其他动作 mod 冲突 |
| [PAL](https://docs.zigythebird.com/pal/) 1.1.6+mc.1.21.1 | `com.zigythebird.playeranim:PlayerAnimationLibFabric` + `https://repo.redlance.org/public` | 高：GeckoLib/Blockbench 关键帧、层、混合、第一人称 | 低-中 | 1.21.1 属 Legacy 分支；API 可能变；**不要 JiJ**，声明为外部前置 |
| PlayerAnimator 2.0.4+1.21.1 | 已停止维护（README 明说） | 高 | 低 | 不再修 bug，不建议新项目用 |

接入点很干净：`AttackAnimations.poseFor(...)` 改成从 PAL 的 `PlayerAnimationController`
读当前帧，或者直接 `triggerAnimation(moveId)`，服务端/网络层完全不用动。
但 PAL 的动画是**玩家骨骼**动画，不包含「手持物品相对手臂」的变换；
第一人称的手持动作仍要自己做（或再叠一层 `HeldItemRenderer` 变换）。

---

## 7. 手感数值（起点，不是结论）

| 项 | 建议 | 说明 |
|---|---|---|
| 起手 | 3~5 tick（重击 7~9） | 太短没有「动作感」，太长会被玩家骂 |
| 判定 | 1~3 tick | 多段判定间隔 ≥ 2 tick，否则同 tick 连续 `damage` 观感差 |
| 收招 | 4~8 tick | 收招期间只允许预输入，不允许再次结算 |
| 连段窗口 | 8~12 tick | 从收招结束算起；太短接不上，太长可以无限连 |
| 位移 | 0.1~0.25 格/tick | 重击 0.15，冲刺型 0.3+ |
| 击退 | 0.2~0.8 | 末段/重击才给 0.6+，并加一点 Y |
| 伤害 | 每段 0.8~1.0×，末段 1.3~1.5× | 一整轮 ≈ 原来 2~3 次点击 |
| 音效 | 起手 + 命中各一次 | 不要每 tick 都放 |

---

## 8. 落地顺序

| 阶段 | 内容 | 涉及文件 | 验收 |
|---|---|---|---|
| **P0** | 数据模型 + 注册表 + 单段动作；`SeraphAttackRework` 改为「startup 后结算一次」；加 `/seraph attack <move>` 调试命令 | `combat/action/*`、`SeraphAttackRework`、`CommandSeraph` | `/seraph attack slash_1` 能在第 4 tick 打到怪；原版近战被取消且不掉耐久 |
| **P1** | 连段 + 多段判定 + 位移 + 粒子/音效 + 中断 | `AttackManager`、`SeraphMoves` | 连续点击 3 次出 3 段；第 4 次从第 1 段重来；换武器/死亡会中断 |
| **P2** | S2C 同步 + 第三人称 mixin | `AttackAnimPayload`、`PlayerEntityModelMixin` | 两个客户端：A 打怪，B 能看到 A 的手臂动作；A 自己 F5 也正确；GUN 仍不接管近战 |
| **P3** | 第一人称 mixin + 蓄力姿势 + 粒子刀光 | `HeldItemRendererMixin`、`AttackPoses`、`attack_pose/*.json` | 第一人称能看到武器前后摇；蓄力有姿势；刀光不穿墙 |
| **P4** | 按武器细化、技能施法动作、镜头、几何刀光、PAL（可选） | 按需 | 逐武器验收；性能/兼容回归 |

P0/P1 不需要客户端代码，完全可以先做、先在服务端自检里跑通；
P2 之后才需要 `runClient` 手动看效果。

---

## 9. 坑清单（按踩到的概率排序）

1. **`AttackEntityCallback` 是双端的**：客户端也会触发；所有服务端逻辑必须 `if (world.isClient) return PASS;`。
2. **返回 `FAIL` 会跳过原版整条攻击流程**：伤害、击退、挥击消耗、统计、附魔全没了，必须按 §4.5 补。
3. **不要用 `ItemCooldownManager` 做攻击冷却**：和右键技能/传送共用一个 `Item` key，会把技能锁住。
4. **`timeUntilRegen` 不要在 `CombatUtil` 外再清零**：它已经在 `attackAsHBR` 里清零，外层再清是冗余，
   而且自己调 `target.damage` 会绕过 DP/壳规则。
5. **`EnumSeraphType` 可能为 `null`**：GlitterShadow 三件就是；查表前必须回退。
6. **`PlayerEntityModel#setAngles` 的 TAIL 之后袖套不会自动跟随**：必须再 `copyTransform` 一次（§6.1）。
7. **盔甲反而会自动跟随**：`ArmorFeatureRenderer#copyBipedStateTo` 在渲染时复制，不需要额外 mixin。
8. **第一人称 push/pop 必须严格配对**：`renderFirstPersonItem` 有多个 return；用 `RETURN` 注入，别用 `TAIL` 之外的单点。
9. **`renderFirstPersonItem` 是 private**：mixin 里写方法名字符串即可，但重构后要重新核对映射。
10. **网络线程不能直接改客户端状态**：`ClientPlayNetworking` 回调里用 `context.client().execute(...)`。
11. **不要用服务端 `entity.age` 当客户端动画起点**：两边 age 有常量差；传 `elapsedTicks`（§5.1）。
12. **动画时钟不要用 `world.getTime()`**：它会被时间同步包跳变；用 `entity.age + tickDelta`。
13. **`setVelocity` 不会自动置 `velocityModified`**：玩家速度要手动 `player.velocityModified = true`，否则客户端看不到位移。
14. **多段伤害的目标可能中途死亡**：每段前重新判 `isAlive()`；`CombatUtil` 里也有保护。
15. **`maxTargets` 不设上限**会一刀打一片；扇形建议 3~5，重击 1~2。
16. **队友/旁观/创造**：用 `isTeammate`、`isSpectator`、`isInvulnerableTo` 过滤，别把友军打进战斗。
17. **原版客户端**：S2C 前检查 `ServerPlayNetworking.canSend`；C2S 前检查 `ClientPlayNetworking.canSend`（P2 才用）。
18. **与 Better Combat / First Person Model / 动作类 mod 冲突**：都是改手臂/手持渲染；
   用 `@Inject` 的 TAIL/HEAD 而不是 `@Overwrite`，并提供配置开关能整体关掉。
19. **`comboWindow` 和攻击冷却别互相打架**：原版 `getAttackCooldownProgress` 可能比连段窗口长；
   建议攻击节奏完全由 `AttackMove` 决定，原版冷却只用来限制「第一次起手」。
20. **无头自检测不了动画**：`runServer` 只能测状态机和伤害；动画必须 `runClient` 手动看，
    两个客户端才能测同步。
21. **`PlayerEntityModel<T extends LivingEntity>` 的泛型擦除**：`setAngles` 的字节码描述符首参是
    `LivingEntity`，不是 `PlayerEntity`；Mixin handler 写 `PlayerEntity` 会匹配失败，要写
    `LivingEntity` 再 `instanceof` 判断（§6.1）。

---

## 10. 验证方式

**服务端（无需客户端）**

- 在 [SeraphSelfTest.java](../src/main/java/com/hbr_mc/debug/SeraphSelfTest.java) 里加检查：
  - `SeraphMoves` 每个 id 都能取到，`hits` 的 tick 都落在 `[startup + 1, startup + active]`；
  - 用假玩家 + 僵尸手动 `AttackManager.tryStart`，逐 tick 调 `tickAll`，断言
    「第 4 tick 前血量不变、第 4 tick 后掉血」；
  - 连段：连续三次 `tryStart` 得到 index 0 → 1 → 2，窗口外回到 0；
  - 中断：换主手物品后 `canContinue == false`。
- 运行：`$env:HBR_MC_SELFTEST="true"; .\gradlew.bat runServer`（现有自检入口，见 [seraph-port.md](seraph-port.md) §17）。

**客户端（手动）**

1. `.\gradlew.bat runClient`；
2. 主手拿 BraveBlue，对僵尸左键三连：F5 看手臂、F1 看第一人称、听音效、看粒子；
3. 换 SupremeEdge（GUN）确认**不接管近战**（保持原 `FAIL`）；如果做了纯表现包，应只播后坐动画、不结算伤害；
4. 打普通怪（无 DP）确认走的是「不改伤害」的分支；
5. 两个客户端（或一个客户端 + 一个原版客户端）验证同步和兼容。

---

## 11. 需要先拍板的 5 件事

1. **普通怪是否也走六维公式？** 保持现有「只打玩家/有 DP 的目标」，还是加开关统一？
2. **点空要不要连段？** 要的话 P2 加 C2S（`ClientPlayNetworking` + `canSend` 双端判断）。
3. **动画后端**：自建关键帧（无依赖）还是 PAL（表现力强、加前置、1.21.1 属 Legacy）？
4. **技能动作做到哪一步？** 只加施法姿态（推荐，P4 前不动伤害），还是把技能伤害也改成判定帧？
5. **第一版先做哪把武器？** 建议 BraveBlue（DOUBLE_SWORD，2 段，逻辑最干净），跑通后再推广到 SLASH/SMASH/SHOOT 三类。

---

## 参考

- [Seraph 移植说明](seraph-port.md)（§1 命中不掉耐久、§13 技能与伤害）
- [DP 系统](dp-system.md)（§2.6 普通近战改造、破壳规则）
- 1.21.1 源码：`PlayerEntityModel#setAngles`、`BipedEntityModel#animateArms`、
  `HeldItemRenderer#renderFirstPersonItem`、`HeldItemFeatureRenderer`、`ArmorFeatureRenderer`
- Fabric API：`AttackEntityCallback`、`ServerTickEvents`、`PayloadTypeRegistry`、
  `ServerPlayNetworking`、`ClientPlayNetworking`、`WorldRenderEvents`
- [PAL 文档](https://docs.zigythebird.com/pal/)（1.21.1 → `1.1.6+mc.1.21.1`，Legacy 分支）
- [PlayerAnimator README](https://github.com/KosmX/minecraftPlayerAnimator)（已停止维护，仅作历史参考）

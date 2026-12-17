# 玩家禁疗（BAN_HEAL）移植说明（1.12.2 Forge → 1.21.1 Fabric）

> 对应 1.12.2 的 `events/DesignBanHeal`、`init/ModConfig` 的 `GeneralConf.BAN_HEAL`，
> 以及 `blocks/BlockHealStash` 里的临时放行。
> `BAN_HEAL` 默认开启：服务端世界里，玩家经 `LivingEntity#heal` 的回血都会被取消；
> 只有治疗补给箱等本 mod 明确放行的调用例外；直接 `setHealth` 等不在范围内（见 §3.2）。
>
> 相关文档：治疗补给箱与技能次数恢复见 [seraph-port.md](seraph-port.md) §13.2；
> 配置界面与 `common.json` 见 [dp-system.md](dp-system.md) §7；
> 补给箱的生存来源见 [clock-tower.md](clock-tower.md)。

---

## 0. 总览

| 项 | 1.12.2 | 本工程（1.21.1） |
|---|---|---|
| 开关 | `ModConfig.CONFIG.BAN_HEAL`，默认 `true` | `HbrCommonConfig.banHeal()`（`common.json` 的 `banHeal`），默认 `true` |
| 拦截钩子 | Forge `LivingHealEvent`（`DesignBanHeal`） | `LivingEntityHealMixin` 注入 `LivingEntity#heal` 的 `HEAD`，`ci.cancel()` |
| 判定条件 | 非 remote、`BAN_HEAL` 开、`EntityPlayer`、`!HEAL_ALLOWED` | `BanHeal#shouldBlockHeal`：`PlayerEntity`、非 client 世界、`banHeal()` 开、当前线程放行深度为 0 |
| 放行方式 | `DesignBanHeal.setHealAllowed(true/false)`（静态布尔） | `BanHeal.withHealingAllowed(Runnable)`（`ThreadLocal` 深度 + `try/finally`） |
| 放行方 | `BlockHealStash`（治疗补给箱） | `HealStashBlock`（治疗补给箱） |
| 配置入口 | Forge 配置文件 | `config/hbr_mc/common.json` / Cloth 界面 / `/hbr_mc ban_heal` |

**默认开启与原版一致**：玩家不能靠自然恢复、饱和恢复、再生、瞬间治疗、金苹果等回血，
只能通过治疗补给箱回血。对之前已经装了本移植版（没有 BAN_HEAL）的存档/整合包来说，
这是行为变化，升级前请留意（关闭方式见 §4）。

> 本文说的“禁疗”都指**经 `LivingEntity#heal` 的玩家回血**；直接 `setHealth`、吸收值、
> 最大生命属性、非玩家实体等不在范围内（完整清单见 §3.2）。这与 1.12.2 的 `LivingHealEvent` 口径一致。

---

## 1. 1.12.2 的实现

### 1.1 配置开关

`init/ModConfig.java` 的 `GeneralConf` 里：

```java
public boolean BAN_HEAL = true;
```

即 `ModConfig.CONFIG.BAN_HEAL`，默认开启。

### 1.2 `DesignBanHeal`：取消玩家经 `heal` 的治疗

`events/DesignBanHeal.java` 的核心逻辑（保留原方法名与判定顺序）：

```java
static boolean HEAL_ALLOWED = false;

public static void setHealAllowed(boolean allowed) {
    HEAL_ALLOWED = allowed;
}

@SubscribeEvent
public static void onPlayerHeal(LivingHealEvent event) {
    if (event.getEntityLiving().world.isRemote) {
        return;
    }
    if (ModConfig.CONFIG.BAN_HEAL && event.getEntityLiving() instanceof EntityPlayer) {
        if (!HEAL_ALLOWED) {
            event.setCanceled(true);
        }
    }
}
```

- 只在**服务端**（`!world.isRemote`）处理；
- 只拦 **`EntityPlayer`**；非玩家实体不受影响；
- `BAN_HEAL` 开启且没有临时放行（`HEAL_ALLOWED == false`）时 `setCanceled(true)`。

> **事件触发时机（已对照源码）**：本仓库 `D:\hbr_mc\HBR_MC-main`（Forge 14.23.5.2847）
> 的反编译源码里，`EntityLivingBase#heal(float)` 的第一句就是
> `healAmount = ForgeEventFactory.onLivingHeal(this, healAmount);`，**早于**
> `float f = this.getHealth(); if (f > 0.0F)` 的存活判断。事件被取消时 factory 返回 `0`，
> 随后的 `if (healAmount <= 0) return;` 使这次治疗不生效。
> 因此 1.21.1 在 `heal` 入口（`HEAD`）注入，与原版的触发位置实际一致。
> 两版对已死玩家（`health <= 0`）的 `heal` 都是空操作。

### 1.3 `BlockHealStash`：唯一被放行的玩家回血

`blocks/BlockHealStash.java#onBlockActivated` 的顺序：

```java
DesignBanHeal.setHealAllowed(true);
worldIn.playSound(null, pos, SoundEvents.ENTITY_PLAYER_LEVELUP, SoundCategory.BLOCKS, 1.0F, 1.0F);
playerIn.heal(healAmount);
DesignBanHeal.setHealAllowed(false);
// 手持炽天使：repairSeraphFully + recoverSeraphSkill + 200 tick 冷却
// oneUse：setBlockToAir(pos)
```

- 放行窗口是 **`setHealAllowed(true)` → 音效 → `heal` → `setHealAllowed(false)`**，即音效也在窗口内；
- 原版**没有** `try/finally`：如果中间抛异常，`HEAL_ALLOWED` 可能停在 `true`；
- 1.12.2 的 mod 代码里，对玩家调用 `heal` 的**只有** `BlockHealStash` 这一处。
  `CombatUtil.areaHeal` 与 `SeraphUtil.cureSeraph` 虽然名字里带 heal，修的却是**炽天使物品耐久（DP）**，
  不是玩家血量，也不经过 `LivingHealEvent`，所以不受 `BAN_HEAL` 影响
  （1.21.1 的 `CombatUtil.areaHeal` / `SeraphUtil.cureSeraph` 同理）。

---

## 2. 1.21.1 的实现

### 2.1 为什么把 Mixin 挂在 `LivingEntity` 上

1.21.1 / Fabric 没有 Forge 那种可直接取消的 `LivingHealEvent`；原版也没有可取消的 `heal` 事件，
所以用 Mixin 注入 `heal` 的入口。目标类选择 `LivingEntity` 而不是 `PlayerEntity`，原因如下：

| 类 | 是否覆写 `heal(float)` | 说明 |
|---|---|---|
| `LivingEntity` | **定义** | `f > 0` 时 `setHealth(f + amount)`；这是所有治疗最终汇合的入口 |
| `PlayerEntity` | 不覆写 | 玩家直接继承父类方法；`@Mixin(PlayerEntity.class)` 找不到目标方法 |
| `ServerPlayerEntity` | 不覆写 | 服务端玩家同样走 `LivingEntity#heal` |
| `ClientPlayerEntity` | 覆写，但**方法体为空** | 客户端本来就不会因 `heal` 改血；血量由服务端同步 |

自然恢复、饱和恢复、和平难度恢复、再生/瞬间治疗状态效果、金苹果/信标/可疑炖菜等最终都调用
`LivingEntity#heal(float)`（具体链路见 §3.1）。在这一处拦一次，就能覆盖上面全部来源。

### 2.2 Mixin 与判定

📄 [LivingEntityHealMixin.java](../src/main/java/com/hbr_mc/mixin/LivingEntityHealMixin.java)
（已在 [hbr_mc.mixins.json](../src/main/resources/hbr_mc.mixins.json) 的 `mixins` 列表注册，`defaultRequire: 1`）：

```java
@Mixin(LivingEntity.class)
public abstract class LivingEntityHealMixin {
    @Inject(method = "heal", at = @At("HEAD"), cancellable = true)
    private void hbr_mc$banPlayerHeal(float amount, CallbackInfo ci) {
        if (BanHeal.shouldBlockHeal((LivingEntity) (Object) this)) {
            ci.cancel();
        }
    }
}
```

判定全部集中在 📄 [BanHeal.java](../src/main/java/com/hbr_mc/event/BanHeal.java) 的
`shouldBlockHeal(LivingEntity)`，顺序为：

```
shouldBlockHeal(entity)
├─ entity 不是 PlayerEntity          → false   // 非玩家实体照常回血
├─ entity.getWorld().isClient        → false   // 只在服务端拦
├─ !HbrCommonConfig.banHeal()        → false   // 开关关闭，恢复原版
└─ 当前线程的放行深度 <= 0 ? true : false
```

Mixin 只负责"取消"，不修改治疗量；原版 `DesignBanHeal` 也只调用 `setCanceled(true)`，行为一致。
`shouldBlockHeal` 不检查 `amount`，`amount <= 0` 的调用也会被整体取消（边界见 §5）。

流程：

```
player.heal(amount)                 // 任意来源：自然恢复 / 再生 / 金苹果 / 命令 / 其它 mod …
└─ LivingEntityHealMixin @HEAD（cancellable = true）
   └─ BanHeal.shouldBlockHeal(player)?
      ├─ false → 原版 heal 继续：health > 0 时 setHealth(health + amount)
      └─ true  → ci.cancel()：本次不回血
```

### 2.3 临时放行窗口：`BanHeal.withHealingAllowed`

```java
private static final ThreadLocal<Integer> ALLOWED_DEPTH = ThreadLocal.withInitial(() -> 0);

public static void withHealingAllowed(Runnable action) {
    int depth = ALLOWED_DEPTH.get();
    ALLOWED_DEPTH.set(depth + 1);
    try {
        action.run();
    } finally {
        if (depth == 0) {
            ALLOWED_DEPTH.remove();
        } else {
            ALLOWED_DEPTH.set(depth);   // 恢复外层深度
        }
    }
}
```

- 用**深度**而不是布尔：支持嵌套——内层结束时只把深度减回外层，外层仍然放行；
- `try/finally` 保证即使 `action` 抛异常，放行状态也会恢复，不会让玩家永久可治疗；
- `ThreadLocal` 让放行只影响**当前线程**，不会串到其它线程；
- 只有被 `withHealingAllowed(...)` 包住的那段 `player.heal(...)` 放行，窗口外立刻恢复拦截。
- 自检里“放行窗口抛异常后仍恢复拦截”一项验证的就是这里的 `finally` 行为（§6.2）。

### 2.4 治疗补给箱的流程

📄 [HealStashBlock.java](../src/main/java/com/hbr_mc/block/HealStashBlock.java#L57-L77)

```java
if (world.isClient()) return ActionResult.SUCCESS;      // 客户端只回 SUCCESS，不执行逻辑
world.playSound(null, pos, SoundEvents.ENTITY_PLAYER_LEVELUP, SoundCategory.BLOCKS, 1.0F, 1.0F);
BanHeal.withHealingAllowed(() -> player.heal(this.healAmount));
ItemStack stack = SeraphUtil.getFirstSeraphInHand(player);
if (!stack.isEmpty()) {
    SeraphUtil.recoverSeraphSkill(stack);               // 满修 + 清空技能使用次数
    player.getItemCooldownManager().set(stack.getItem(), 200);
}
if (this.oneUse) {
    world.removeBlock(pos, false);
}
```

顺序保持为：**音效 → 回血 → 满修/清次数/200 tick 冷却 → 一次性方块消失**。

- 回血是 `BAN_HEAL` 开启时**唯一被放行的玩家回血方式**：
  `hbr_mc:heal_stash` 回 5、一次性；`hbr_mc:heal_stash_perma` 回 99、不可破坏、可反复使用；
- **满修 / 清次数 / 上冷却不受 BAN_HEAL 影响**：这些步骤不走 `player.heal`，也不需要放行窗口；
- 放行窗口只包住 `player.heal(...)` 这一次调用，**音效在窗口之外**（比 1.12.2 的窗口更窄，
  玩家看到/听到的效果相同）。

### 2.5 客户端与服务端

- `shouldBlockHeal` 在客户端世界直接返回 `false`；而 `ClientPlayerEntity#heal` 本身是空方法，
  客户端不会通过 `heal` 改血。**真正的拦截只发生在服务端**（`ServerPlayerEntity` → `LivingEntity#heal`）；
- 客户端血量由服务端同步，所以玩家看到的回血结果以服务端是否取消为准；
- 单人游戏里客户端界面与集成服务端在同一 JVM，共享 `HbrCommonConfig` 的静态值（见 §4.4）；
  专用服务器以服务器上的配置/命令为准。

---

## 3. 覆盖范围

原则：**只看这次回血最终是不是通过 `LivingEntity#heal(float)` 加血**。
是，就被 `BAN_HEAL` 拦（补给箱放行的除外）；绕过 `heal` 直接改血量的，不在拦截范围。

### 3.1 会被拦的路径（1.21.1）

| 回血来源 | 1.21.1 实际调用链 | BAN_HEAL 开启时 |
|---|---|---|
| 自然恢复（饱食度 ≥ 18） | `HungerManager#update` → `player.heal(1.0F)` | 拦截（不回血）；随后 `addExhaustion(6.0F)` 照常执行 |
| 饱和恢复（饱食度 20 且饱和度 > 0） | `HungerManager#update` → `player.heal(min(saturation, 6) / 6)` | 拦截；随后 `addExhaustion(f)` 照常执行 |
| 和平难度恢复 | `PlayerEntity#tickMovement`（`Difficulty.PEACEFUL` 且 `naturalRegeneration` 规则开）→ `heal(1.0F)` | 拦截 |
| 再生效果 | `RegenerationStatusEffect#applyUpdateEffect` → `entity.heal(1.0F)` | 拦截 |
| 瞬间治疗 | `InstantHealthOrDamageStatusEffect`（`applyInstantEffect` / `applyUpdateEffect`）→ `heal(...)` | 拦截 |
| 金苹果 / 信标 / 可疑炖菜等 | 先给予状态效果（如再生），效果 tick 时走到上面两条 | 回血部分被拦；不涉及 `heal` 的增益不受影响 |
| `/effect` 命令 | 给予再生 / 瞬间治疗状态效果，最终同上 | 拦截 |
| 其它 mod / 脚本调用 `PlayerEntity#heal` | 直接进入 `LivingEntity#heal` | 拦截 |
| **治疗补给箱** | `HealStashBlock#onUse` → `BanHeal.withHealingAllowed(() -> player.heal(...))` | **放行（例外）** |

> 表中的 `player.heal` 在服务端玩家上就是 `LivingEntity#heal`（`PlayerEntity` / `ServerPlayerEntity`
> 都不覆写）。`/effect`、药水与喷溅药水的瞬间治疗最终都走同一状态效果类。

### 3.2 不会被拦的路径

| 路径 | 说明 |
|---|---|
| 直接 `setHealth(...)` | 不经过 `heal`。1.21.1 的不死图腾 `LivingEntity#tryUseTotem` 先 `setHealth(1.0F)`，再给 900 tick 再生（amp 1）、100 tick 吸收（amp 1）、800 tick 抗火；**“设为 1 血”和吸收 100 tick 仍生效，再生被拦**，玩家会停在 1 血（除非另有直接设血或补给箱）。命令、其它 mod 直接 `setHealth` 同理。 |
| 死亡重生 / 首次进入 / 换维度 / NBT 载入 | 都不经过 `heal`：死亡重生后必为满血；首次进入的新玩家是满血；换维度保留当前血量；从存档 NBT 载入时按 `Health` 恢复血量。均不受 BAN_HEAL 影响。 |
| 吸收值（金心） | 吸收值不是血量，不走 `heal`；吸收效果、金苹果给的吸收值照常获得；其它 mod 直接改 absorption 也不受影响。 |
| 生命提升 / 最大生命属性 | `health_boost`（生命提升）效果、`/attribute ... minecraft:generic.max_health ...` 只改最大生命，不加当前 HP，不受影响。 |
| 其它 mod 覆写 `heal` 却不调 `super` | 不经过 `LivingEntity#heal`，BAN_HEAL 拦不到；若调用了 `super.heal(...)` 才会被拦。 |
| `/data` 改玩家 NBT | 原版 `EntityDataObject#setNbt` 对 `PlayerEntity` 直接抛 `commands.data.entity.invalid`，不能靠 `/data modify entity @s Health ...` 绕过。 |
| 非玩家实体 | `shouldBlockHeal` 第一步返回 `false`；星癌体、动物、僵尸等照常回血（自检用僵尸验证）。 |
| 客户端侧 `heal` | `ClientPlayerEntity#heal` 为空、客户端判定也返回 `false`；血量由服务端同步，拦截发生在服务端。 |
| 技能 `CombatUtil.areaHeal` → `SeraphUtil.cureSeraph` | 修的是**炽天使耐久（DP）**，不是玩家血量，不经过 `heal`；不受影响（与 1.12.2 相同）。 |

> 所以 `BAN_HEAL` 的准确含义是：**禁止玩家经 `LivingEntity#heal` 的回血**，而不是禁止一切加血手段。
> 这些 bypass 路径在 1.12.2 里同样拦不到（`LivingHealEvent` 也只在 `heal` 里触发）。

### 3.3 不回血 ≠ 不消耗

`HungerManager#update` 的顺序是**先 `player.heal(...)`、紧接着 `addExhaustion(...)`**；
`heal` 是否真的加到了血，不影响后面的消耗。只要 `canFoodHeal()` 仍为 true
（`0 < health < max`），自然恢复 / 饱和恢复的计时照走（`foodTickTimer` 照常累加并归零），
饱食度、饱和度也照常消耗。和平难度下 `PlayerEntity#tickMovement` 也仍会给饱食度、饱和度回补
（`saturationLevel < 20` 每 20 tick +1、`foodLevel` 未满每 10 tick +1），只是 `heal(1.0F)` 不回血。

因此 `BAN_HEAL` 开启时：

- 受伤玩家即使吃饱、饱和度很高，也**不会回血**，但**饱食度/饱和度仍会按原版速度下降**；
- "饿着 / 吃东西 / 吃含饱和效果的食物（如可疑炖菜）或获得饱和效果"都绕不过禁疗，只是白白消耗饱食度；
- 1.12.2 只取消 `LivingHealEvent`，表现完全相同（不是本移植新引入的差异）；
- 再生效果仍会被附加、计时并过期，药水仍被消耗；瞬间治疗也照常施加与消耗，只是 `heal`
  被取消；金苹果等只剩吸收值等非回血部分；
- 和平难度同理：只是血不再加上去，补饱食/饱和等其他效果不变。

---

## 4. 配置与生效范围

### 4.1 `common.json`

📄 [HbrCommonConfig.java](../src/main/java/com/hbr_mc/config/HbrCommonConfig.java)

| 项 | 值 |
|---|---|
| 文件 | `config/hbr_mc/common.json`（`FabricLoader#getConfigDir()/hbr_mc/common.json`） |
| 键名 | `banHeal`（JSON 布尔；1.12.2 里写作 `BAN_HEAL`） |
| 默认值 | `true`（`BanHeal.DEFAULT_BAN_HEAL`，对应原版 `ModConfig.GeneralConf.BAN_HEAL = true`） |
| 读取 | `HbrCommonConfig#load()`，`HBR_MC#onInitialize` 时调用；缺键或没文件时保持默认 `true` |
| 写入 | `HbrCommonConfig#save()`：命令设置时、Cloth 界面“保存并退出”时 |

`config/hbr_mc/common.json` 里与本文相关的字段（其余键见 [dp-system.md](dp-system.md) §7 与
[advancement-port.md](advancement-port.md) §4）：

```json
"banHeal": true
```

> 本次自检跑完后，`run/config/hbr_mc/common.json` 里实测已是 `"banHeal": true`
> （自检会临时改值，最后在 `finally` 里恢复并保存）。

**手改 JSON 的生效时机**：`load()` 只在模组初始化（启动）时调用；游戏运行中直接改文件不会被重新读取，
需要重启游戏/服务器（仅退回主菜单或重新进存档不会重读），或改用命令（命令会同时改内存并写文件，立即生效）。

### 4.2 Cloth Config 界面

📄 [HbrConfigScreen.java](../src/client/java/com/hbr_mc/client/config/HbrConfigScreen.java#L78-L100)

- 路径：**HBR_MC 设置 → 规则 → 禁止玩家回血（BAN_HEAL）**（英文 `Ban player healing (BAN_HEAL)`）；
- 类型：布尔开关；默认值 `BanHeal.DEFAULT_BAN_HEAL`（`true`）；
- 保存：`HbrCommonConfig::setBanHeal`；“保存并退出”时与 DP HUD/进度配置一起调用 `HbrCommonConfig#save`；
- 入口：默认按键 **`K`**，或 `/hbrconfig`（旧名 `/dpconfig` 仍可用）；
- 语言键：`text.hbr_mc.config.ban_heal` / `.tooltip`
  （[zh_cn.json](../src/main/resources/assets/hbr_mc/lang/zh_cn.json#L190-L191)、
  [en_us.json](../src/main/resources/assets/hbr_mc/lang/en_us.json#L190-L191)）。

### 4.3 命令

📄 [CommandHbrConfig.java](../src/main/java/com/hbr_mc/command/CommandHbrConfig.java#L34-L62)

```text
/hbr_mc ban_heal              # 查询当前值
/hbr_mc ban_heal true|false   # 设置并写入 common.json
```

| 项 | 说明 |
|---|---|
| 权限 | **2（OP）**；挂在 `/hbr_mc` 根节点下，整棵命令树都要求权限 2 |
| 查询 | 只回显给执行者；语言键 `command.hbr_mc.ban_heal.query`（“玩家禁疗（BAN_HEAL）：%s”） |
| 设置 | `HbrCommonConfig.setBanHeal(enabled)` 后 `HbrCommonConfig#save()`，立即在服务端生效、无需重启；会广播给 OP（`sendFeedback(..., true)`） |
| 回显值 | `%s` 是命令里的 `on` / `off`（`CommandHbrConfig#onOff`）；设置语言键 `command.hbr_mc.ban_heal.set` |
| 同组命令 | `/hbr_mc spoilers`、`/hbr_mc strict_shell`、`/hbr_mc env_filter`、`/hbr_mc rewards` |

### 4.4 生效范围与优先级

| 场景 | 行为 |
|---|---|
| 单人游戏 | 客户端界面与集成服务端在**同一 JVM**，`HbrCommonConfig.banHeal()` 是共享静态值；界面/命令保存后下一次 `heal` 判定即生效，无需重启 |
| 专用服务器 | 以**服务器**上的 `config/hbr_mc/common.json`（启动时读取）和 `/hbr_mc ban_heal`（在线改内存 + 写文件）为准；客户端界面只会改客户端本地的 `common.json`，**不会同步**到服务器 |
| 已有存档/整合包 | 默认开启会给现有世界带来行为变化：自然恢复、再生、金苹果等默认不再回血；不想改变请按 §4.1–§4.3 关闭 |
| 默认值 | 与原版一致：`BAN_HEAL = true`（`BanHeal.DEFAULT_BAN_HEAL`） |

---

## 5. 与 1.12.2 的差异

| 项 | 1.12.2 | 本工程（1.21.1） | 说明 |
|---|---|---|---|
| 拦截机制 | Forge `LivingHealEvent` + `@SubscribeEvent` | Mixin `@Inject(method = "heal", at = @At("HEAD"), cancellable = true)` | 1.21.1 / Fabric 没有等价事件 |
| 触发时机 | `EntityLivingBase#heal` 入口的 `ForgeEventFactory.onLivingHeal` | `LivingEntity#heal` 的 `HEAD` | 两者都在 `health > 0` 判断之前；已死玩家的 `heal` 两版都是空操作，行为等价 |
| 取消方式 | `event.setCanceled(true)`（factory 返回 0） | `ci.cancel()` | 原版事件还允许改治疗量；本 Mixin 只取消。`DesignBanHeal` 本身也只取消，所以行为一致 |
| 放行状态 | 单个静态布尔 `HEAL_ALLOWED` | `ThreadLocal<Integer>` 放行深度（0 = 未放行） | 支持嵌套；只影响当前线程 |
| 异常恢复 | 没有 `try/finally`，异常时可能停在放行状态 | `try/finally` 保证恢复 | 更安全，正常路径行为相同 |
| 放行窗口 | `setHealAllowed(true)` 包住音效 + `heal`，再设回 `false` | 只包 `player.heal(...)`；音效移到窗口外 | 玩家效果一致；窗口更窄 |
| 补给箱流程 | 放行 → 音效 → 回血 → 满修/清次数/冷却 → 一次性移除 | 音效 → 放行回血 → 满修/清次数/冷却 → 一次性移除 | **顺序与行为保持一致** |
| 配置方式 | Forge 配置文件（`GeneralConf.BAN_HEAL`） | `common.json` 的 `banHeal` + Cloth 界面 + `/hbr_mc ban_heal` | 默认值相同，均为 `true` |
| 直接 `setHealth` / 吸收值 / 最大生命 / 重生 / 非玩家等 | 不拦 | 不拦 | 两版语义一致，完整清单见 §3.2 |

> **负值 `heal` 边界**：当前 Mixin 在 `HEAD` 直接取消整个调用，`amount <= 0` 也会被取消；
> 1.12.2 开启 `BAN_HEAL` 时事件取消同样让本次 `heal` 无效，所以**开启时两版一致**。
> 关闭 `BAN_HEAL` 后，1.21.1 的 `heal(负值)` 会按原版把血往下扣，而 1.12.2 的 `heal` 对
> `<= 0` 直接 `return`；本 mod 内没有负值 `heal` 调用。

---

## 6. 验证

以下为 **2026-12-17** 的本地验证记录；游戏内手测清单见 §6.3（属于建议项，本次没有逐项实机执行）。

### 6.1 编译

```powershell
.\gradlew.bat compileJava compileClientJava --offline --console=plain
```

结果：`BUILD SUCCESSFUL`。

### 6.2 无头自检

```powershell
$env:HBR_MC_SELFTEST='true'; .\gradlew.bat runServer --offline --console=plain
```

结果：**108 项检查，0 项失败，`RESULT OK`**。
日志保存在 `run/logs/latest.log` 和 `build/selftest.log`（本次自检已更新这两个文件）；
`run/config/hbr_mc/common.json` 为 `"banHeal": true`。

与 BAN_HEAL 相关的实际输出（节选）：

```text
[自测] OK   BanHeal 默认值保持：BAN_HEAL = true
[自测] OK   四项规则命令生效
[自测] OK   四项规则 + 三项奖励都能从 common.json 重新加载
[自测] OK   BAN_HEAL 开启时直接 heal 被拦截（5.0 → 5.0）
[自测] OK   BAN_HEAL 开启时再生效果不回血（5.0 → 5.0）
[自测] OK   BAN_HEAL 开启时瞬间治疗不回血（5.0 → 5.0）
[自测] OK   临时放行窗口内 heal 生效（5.0 → 7.0）
[自测] OK   临时放行窗口结束后恢复拦截（7.0 → 7.0）
[自测] OK   放行窗口抛异常后仍恢复拦截（7.0 → 7.0）
[自测] OK   嵌套放行窗口正常叠加（7.0 → 9.0）
[自测] OK   关闭 BAN_HEAL 后 heal 生效（5.0 → 7.0）
[自测] OK   BAN_HEAL 开启时非玩家实体仍可回血（5.0 → 7.0）
[自测] OK   补给箱回复生命（5.0 → 10.0）
[自测] OK   无限补给箱回复生命（5.0 → 20.0）
[自测] ===== 结束：108 项检查，0 项失败 =====
[自测] RESULT OK: Seraph 属性/成长/技能/伤害/配方/弹丸 链路全部通过
```

自检实际覆盖的范围（📄 [SeraphSelfTest.java](../src/main/java/com/hbr_mc/debug/SeraphSelfTest.java)）：

- `checkCommonConfig`：`BanHeal.DEFAULT_BAN_HEAL == true`；`/hbr_mc ban_heal false` 是"四项规则命令"
  之一；`common.json` 回读包含 `banHeal`（与其余三项规则、三项奖励一起）；
- `checkBanHeal`（9 项）：BAN_HEAL 开启时**直接 `heal`**、**再生效果**、**瞬间治疗**都被拦；
  放行窗口内可回血；窗口结束后恢复拦截；**放行窗口内抛异常后仍恢复拦截**；嵌套窗口可叠加；
  关闭开关后恢复回血；非玩家（僵尸）仍可回血；
- `checkHealStash`：**强制把 BAN_HEAL 设为 true** 后验证补给箱回血（一次性 5.0 → 10.0、
  无限 5.0 → 20.0），以及满修炽天使、清空技能次数、200 tick 冷却、一次性方块消失、
  无限方块保留；
- 其余检查项覆盖既有功能（属性/成长/技能/伤害/配方/弹丸/DP/星癌体/时钟塔等），与 BAN_HEAL 无关。

**自检没有直接测的部分**（不要夸大）：

- 自然恢复、饱和恢复、和平难度恢复没有在无头自检里直接驱动 `HungerManager` / `tickMovement` 场景；
  它们是靠 §3.1 的源码调用链（最终都调 `LivingEntity#heal`）覆盖的；
- 金苹果 / 信标 / 可疑炖菜 / `/effect` 的实际游戏效果、Cloth 界面点击、专用服务器联机同步，
  也都需要进游戏或真实客户端验证（见 §6.3）。
- 直接 `setHealth`、不死图腾、重生 / 换维度 / NBT 载入、吸收值、最大生命属性等 bypass 路径
  未在自检里逐项覆盖（它们不经过 `heal`，由原版逻辑决定；见 §3.2），建议按 §6.3 实机抽查。

### 6.3 游戏内手测清单（建议，本次未逐项实机执行）

以下步骤留给实机验证；本次验证只做了编译与无头自检，**没有**在真实客户端里逐项手测
（尤其是 Cloth 界面、音效/手感、联机同步这几项）。

1. **默认值与命令**：进服执行 `/hbr_mc ban_heal`，应显示 `on`；执行 `/hbr_mc ban_heal false` 后
   再查询应显示 `off`，并检查服务器/单人实例的 `config/hbr_mc/common.json` 是否写入 `"banHeal": false`；
   测完改回 `true`。
2. **再生 / 瞬间治疗**：受伤后执行 `/effect give @s minecraft:regeneration 5 2`（或 `/effect give @s minecraft:instant_health`），
   血量应不上升；效果/药水仍会照常施加并消耗（再生效果仍会显示、计时）；`/effect clear @s` 清掉效果。
3. **自然恢复 / 饱和恢复**：受伤后把饱食度补满（吃牛排/金胡萝卜，或 `/effect give @s minecraft:saturation 10 5`），
   等待若干秒：**血量不涨，但饱食度/饱和度照常下降**。
4. **和平难度**：`/difficulty peaceful`，受伤后等待：血量不涨（`naturalRegeneration` 规则保持默认开）。
5. **金苹果**：吃金苹果后金心（吸收值）照常出现，但再生不回血；金苹果的回血部分被拦，
   只剩吸收值等非回血效果。
6. **不死图腾（可选）**：带图腾受致命伤害后应被设为 1 血、吸收 100 tick 仍生效，
   但之后的再生不回血——玩家会停在 1 血（"设为 1 血"走的是 `setHealth`，不受 BAN_HEAL 影响）。
7. **治疗补给箱**：残血时右键 `hbr_mc:heal_stash`（回 5、一次性消失）与
   `hbr_mc:heal_stash_perma`（回 99、方块保留）；手持炽天使时确认同时满修、清空技能次数、200 tick 冷却，
   且这些**不受** BAN_HEAL 影响。自检已覆盖数值行为，这里主要看真实客户端下的音效/手感。
8. **关闭后恢复原版**：`/hbr_mc ban_heal false` 后重复第 2–4 项，应恢复回血；不要忘记改回。
9. **Cloth 界面**：按 `K`（或 `/hbrconfig`）打开“HBR_MC 设置 → 规则”，切换“禁止玩家回血（BAN_HEAL）”
   并“保存并退出”。单人游戏应立即生效；**专用服务器请用服务器命令/文件**（客户端界面不会改服务器设置）。
10. **非玩家实体（可选）**：给牛/马等非玩家生物投掷治疗药水，应正常回血。
11. **bypass 路径抽查（可选）**：用 `/attribute` 提高 `minecraft:generic.max_health` 只加最大生命、不加当前 HP；
   换维度后血量保持；死亡重生 / 首次进入满血；`/data modify entity @s Health ...` 会被原版拒绝。

---

## 7. 文件清单

### 7.1 本工程改动（1.21.1）

| 文件 | 变更 | 作用 |
|---|---|---|
| [BanHeal.java](../src/main/java/com/hbr_mc/event/BanHeal.java) | 新增 | `DEFAULT_BAN_HEAL = true`；`shouldBlockHeal` 判定；`withHealingAllowed` 线程内放行窗口；Javadoc 明确覆盖边界 |
| [LivingEntityHealMixin.java](../src/main/java/com/hbr_mc/mixin/LivingEntityHealMixin.java) | 新增 | 注入 `LivingEntity#heal` 的 `HEAD`，条件成立时 `ci.cancel()` |
| [hbr_mc.mixins.json](../src/main/resources/hbr_mc.mixins.json) | 修改 | 在 `mixins` 列表注册 `LivingEntityHealMixin` |
| [HbrCommonConfig.java](../src/main/java/com/hbr_mc/config/HbrCommonConfig.java) | 修改 | `banHeal` 字段 / getter / setter，`common.json` 读写键 `banHeal` |
| [CommandHbrConfig.java](../src/main/java/com/hbr_mc/command/CommandHbrConfig.java) | 修改 | `/hbr_mc ban_heal [true\|false]`（权限 2，查询/设置并写 `common.json`） |
| [HbrConfigScreen.java](../src/client/java/com/hbr_mc/client/config/HbrConfigScreen.java) | 修改 | Cloth 界面“规则”分类新增“禁止玩家回血（BAN_HEAL）”开关 |
| [HealStashBlock.java](../src/main/java/com/hbr_mc/block/HealStashBlock.java) | 修改 | `player.heal(...)` 用 `BanHeal.withHealingAllowed(...)` 包住；Javadoc 更新（“经 `LivingEntity#heal` 的治疗”） |
| [zh_cn.json](../src/main/resources/assets/hbr_mc/lang/zh_cn.json) / [en_us.json](../src/main/resources/assets/hbr_mc/lang/en_us.json) | 修改 | 新增 `text.hbr_mc.config.ban_heal(.tooltip)` 与 `command.hbr_mc.ban_heal.query/set` |
| [SeraphSelfTest.java](../src/main/java/com/hbr_mc/debug/SeraphSelfTest.java) | 修改 | `checkCommonConfig` 加入 BAN_HEAL 默认值/命令/回读；新增 `checkBanHeal`（9 项，含异常恢复）；`checkHealStash` 强制开启 BAN_HEAL |
| [ban-heal.md](ban-heal.md) | 新增 | 本文档 |

### 7.2 对照的 1.12.2 源码（只读核对，未修改）

位于 `D:\hbr_mc\HBR_MC-main\src\main\java\com\deeplake\hbr_mc\`：

- `events/DesignBanHeal.java`：`HEAL_ALLOWED` 与 `LivingHealEvent` 判定；
- `blocks/BlockHealStash.java`：临时放行与补给箱流程；
- `init/ModConfig.java`：`GeneralConf.BAN_HEAL = true`；
- `init/RegisterBlocks.java`：`HEAL_STASH`（5）与 `HEAL_STASH_PERMA`（99，`setOneUse(false)`）；
- `init/util/CombatUtil.java` / `items/seraph/SeraphUtil.java`：`areaHeal` / `cureSeraph` 修的是炽天使耐久。

---

## 8. 注意事项

1. **默认开启会改变现有行为**：之前没有 BAN_HEAL 的 1.21.1 存档里，自然恢复、再生等可以回血；
   现在默认不能靠这些途径回血，常规回血只剩治疗补给箱。不想改变请在 `common.json`、Cloth 界面或命令处关闭。
   默认值与原版 `BAN_HEAL = true` 一致。
2. **只拦经 `LivingEntity#heal` 的回血**：直接 `setHealth`、吸收值（金心）、最大生命属性、
   非玩家实体都不拦；不死图腾的 1 血与吸收 100 tick 仍生效、只有再生被拦；
   死亡重生 / 首次进入 / 换维度 / NBT 载入、其它 mod 直接 `setHealth` / 改 absorption /
   覆写 `heal` 不调 `super` 也都不受 BAN_HEAL 影响（完整清单见 §3.2）。
3. **不回血不等于不消耗**：自然恢复 / 饱和恢复仍照常消耗饱食度与饱和度、重置计时；
   和平难度仍回补饱食/饱和；再生/瞬间治疗的效果与药水仍照常施加、计时、过期；
金苹果只剩吸收值等非回血部分（见 §3.3）。吃东西、获得饱和效果不能绕过禁疗；
   这点的表现与 1.12.2 一致。
4. **满修 / 清次数照常**：补给箱的满修炽天使、清空技能次数、200 tick 冷却、一次性方块消失都不走
   `heal`，不受 BAN_HEAL 影响；`CombatUtil.areaHeal` 修武器耐久也不受影响。
5. **专用服务器以服务器为准**：客户端界面只改客户端本地 `common.json`；服务器请用
   `/hbr_mc ban_heal` 或改服务器上的 `common.json`。手改 JSON 需要重启游戏/服务器才会重新读取
   （仅重新进存档不会重读），命令则立即生效并落盘。
6. **后续新增玩家回血途径时**：若确实是本 mod 允许的回血（类似补给箱），必须用
   `BanHeal.withHealingAllowed(...)` 包住，并且**只包** `player.heal(...)` 调用，不要把音效、
   修武器、清次数等整个流程包进去（保持窗口尽量窄）。普通的新回血效果不要包，让它被 BAN_HEAL 拦住。
7. **Mixin 维护**：`@Inject` 目标是 `LivingEntity#heal(float)`，`hbr_mc.mixins.json` 里
   `defaultRequire: 1` 会在映射变化/目标方法消失时直接报错，而不是静默失效；
   升级 Minecraft 版本后请重新跑自检确认 `BAN_HEAL` 检查项仍然通过。
8. **自检会临时改配置**：`checkCommonConfig` 与 `checkHealStash` 会临时修改 `banHeal` 等值，
   并在 `finally` 中恢复（`checkCommonConfig` 同时会 `save()` 落盘）；若中途崩溃，
   检查 `run/config/hbr_mc/common.json` 是否被留在非默认值。
9. **负值 `heal`**：Mixin 在 `HEAD` 整体取消，`amount <= 0` 也会被取消；开启 BAN_HEAL 时与
   1.12.2 一致。关闭后 1.21.1 会把负值按原版扣血，而 1.12.2 直接 `return`；本 mod 内没有负值
   `heal` 调用（详见 §5）。

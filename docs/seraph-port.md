# Seraph 物品移植说明（1.12.2 Forge → 1.21.1 Fabric）

> 对应 1.12.2 版工程里的 `ItemSeraphBase`。本文记录**已移植部分的机制差异与不变量**，
> 以及**尚未移植的部分**，避免以后维护时按旧版语义改错。
>
> 相关文档：提示框配色见 [tooltip-style.md](tooltip-style.md)。

---

## 0. 总览：钩子对照

| 功能 | 1.12.2 Forge | 1.21.1 Fabric | 状态 |
|---|---|---|---|
| 命中实体不掉耐久 | `Item#hitEntity` 返回 `true`（经核对：在 `ItemBase extends Item` 的继承链下其实是空操作，见 §1.2） | `Item#postHit` 返回 `false` + `postDamageEntity` 留空 | ✅ 已移植，**语义相反，见 §1** |
| 耐久条常显 | `showDurabilityBar` 恒 `true` | `isItemBarVisible` 在 `maxDamage > 0` 时恒 `true` | ✅ 已移植，见 §2.3 |
| 耐久条动态颜色 | `Item#getRGBDurabilityForDisplay` | `Item#getItemBarColor` | ✅ 已移植，见 §2 |
| 右键传送 | `Item#onItemUse` | `Item#useOnBlock` | ✅ 已移植，见 §3 |
| 不可堆叠 / 耐久上限 | `setMaxStackSize(1)`、`getMaxDamage` | `Item.Settings#maxCount` / `#maxDamage` | ✅ 已移植，见 §4 |
| 稀有度 | `getForgeRarity` → `EnumRarity.EPIC` | `Item.Settings#rarity` | ✅ 已移植，见 §4 |
| SS 级发光 | `hasEffect` | `Item#hasGlint` | ✅ 已移植，见 §4 |
| 蓄力技能流程 | `onItemUseFinish` / `onItemRightClick` | `finishUsing` / `use` / `getMaxUseTime` / `getUseAction` | ✅ 已移植，见 §5、§13 |
| 被攻击「伤害转耐久」 | `onHit(LivingHurtEvent)` | `ServerLivingEntityEvents.ALLOW_DAMAGE` | ✅ 已移植，见 §1.6 |
| 耐久耗尽不消失 + 损坏标记 | `setDamage` 覆写夹断 + NBT `is_broken` | `damageDurability(...)` 夹断 + 自定义组件 `seraph_broken` | ✅ 已移植，见 §1.6 |
| 六维属性 / 强化 / 突破加成 | `RegisterAttr` + `SeraphAttrData` + `SeraphBoostUnit` + `getAttributeModifiers` | 属性注册表 + `AttributeContainerMixin` + `ATTRIBUTE_MODIFIERS` 组件 | ✅ 已移植，见 §12 |
| 属性提示框 | `DescForSeraph` 的 `attr_desc` 行 + `HideFlags` | `appendTooltip` 的同一套文案 + `withShowInTooltip(false)` | ✅ 已移植，见 §12.4 |
| 技能次数 / 等级 / 使用计数 | NBT `usage_N` / `sLv_N` | 6 个整数组件 | ✅ 已移植，见 §13.2 |
| 技能伤害 / 治疗 / 复活 / 眩晕 | `CombatUtil` + `ModConfig.COMBAT` | `CombatUtil` + `CombatConfig` | ✅ 已移植，见 §13 |
| 炮类连射与散射 | `ItemSeraphCannonBase` + `EntityHBRProjectile` | 同名类 + 1.21.1 弹丸实体 | ✅ 已移植，见 §13.5 |
| 攻击力上升 BUFF 消耗 | `RegisterEffects.SKILL_ATK_UP*` + `calcAtkBuffSkill` | 同名效果 + `calcAtkBuffSkill` | ✅ 已移植，见 §13.4 |
| 冷却加速 | `fasterCooldown` | 同名方法 | ✅ 已移植，见 §13.3 |
| 对实体右键施法 | `itemInteractionForEntity` | `Item#useOnEntity` | ✅ 已移植，见 §13.6 |
| 创造栏满级/满突破变体 | `getSubItems` 三个条目 | `creativeVariants(...)` + 条目注册 | ✅ 已移植，见 §14 |
| 抽卡券 | `ItemLottery` | `LotteryItem` | ✅ 已移植，见 §15 |
| 分解配方 | `SeraphDecomp` | `SeraphDecompRecipe` | ✅ 已移植，见 §11.5 |
| 等级 / 强化 / 突破（数据、配方与升阶） | `SeraphUtil` + `RegisterRecipes` 的自定义配方 | `SeraphUtil` + 4 个成长组件 + `SpecialCraftingRecipe` | ✅ 已移植，见 §10、§11 |
| DP（护盾式耐久条）与 HUD | `DesignPlayerDamageRework` / `RenderDP` / `DpService` / `DpBarRenderer` | ✅ 已移植，见 §16 与 [dp-system.md](dp-system.md) |

相关源码：

- 📄 [ItemSeraphBase.java](../src/main/java/com/hbr_mc/item/seraph/ItemSeraphBase.java) — 物品基类（21 件 Seraph 物品共用）
- 📄 [SeraphItemSettings.java](../src/main/java/com/hbr_mc/item/seraph/SeraphItemSettings.java) — `Item.Settings` 工厂
- 📄 [ModComponents.java](../src/main/java/com/hbr_mc/component/ModComponents.java) — 自定义数据组件（`seraph_broken` 损坏标记 + 等级/经验/强化/突破）
- 📄 [SeraphTeleportControl.java](../src/main/java/com/hbr_mc/util/SeraphTeleportControl.java) — 传送校验与执行
- 📄 [SeraphTeleportState.java](../src/main/java/com/hbr_mc/util/SeraphTeleportState.java) — 传送开关的存档持久化（`PersistentState`）
- 📄 [SeraphTooltipStyles.java](../src/client/java/com/hbr_mc/client/tooltip/SeraphTooltipStyles.java) — 按稀有度的提示框配色

---

## 1. 命中实体不掉耐久（最容易移植错的一项）

### 1.1 需求

> 当 Seraph 物品命中实体时，不因命中动作产生额外的耐久损耗。

注意：`hitEntity` 只在"击中实体"时触发，**伤害本身不在这里计算**，这里只负责是否给武器扣耐久。

### 1.2 两版机制完全不同

**1.12.2（以本工程实际继承链为准）**：`ItemSeraphBase → ItemBase → net.minecraft.item.Item`。
`Item#hitEntity` 默认**什么都不做、返回 `false`**；真正"命中掉耐久"的是 `ItemSword` 之类的子类，
它们在自己的覆写里扣耐久：

```java
// ItemSword（1.12.2）—— 这才是 1.12.2 里"命中掉耐久"的真实来源
public boolean hitEntity(ItemStack stack, EntityLivingBase target, EntityLivingBase attacker) {
    stack.damageItem(1, attacker);
    return true;
}
```

> **修正**：对照 `D:\hbr_mc\HBR_MC-main` 源码后确认，`ItemSeraphBase.hitEntity` 那个
> `return true` 在这套继承链下**其实是空操作**——`Item` 基类本来就不扣耐久，所以它既没有
> 关闭任何行为，也不是必要实现；注释 `//don't drop durability` 表达的是作者意图。
> （之前本文件写成"1.12.2 靠这个覆写绕过了 ItemSword 的扣耐久"，对这份工程是不成立的。）
> "返回值本身不负责扣耐久"这个结论依然成立。

**1.21.1**：扣耐久被移到了 `postDamageEntity`，而 `postHit` 的返回值成了**开关**：

```
PlayerEntity#attack
  ├─ boolean bl6 = itemStack.postHit(target, this)        // → Item#postHit(...)  返回值决定下一步
  └─ if (bl6) itemStack.postDamageEntity(target, this)    // → Item#postDamageEntity(...)
                                                            //    SwordItem 在这里 stack.damage(1, attacker, MAINHAND)
```

`SwordItem` 的 1.21.1 实现正好是：

```java
@Override public boolean postHit(...) { return true; }                       // 只返回 true，不扣耐久
@Override public void postDamageEntity(...) { stack.damage(1, ...); }        // 真正扣耐久
```

**结论：在 1.21.1 里，"返回 true"是启动扣耐久链路，与 1.12.2 的意图正好相反。**

### 1.3 实现

📄 [ItemSeraphBase.java](../src/main/java/com/hbr_mc/item/seraph/ItemSeraphBase.java)

```java
@Override
public boolean postHit(ItemStack stack, LivingEntity target, LivingEntity attacker) {
    return false;          // 不触发后续 postDamageEntity
}

@Override
public void postDamageEntity(ItemStack stack, LivingEntity target, LivingEntity attacker) {
    // 刻意留空：不调用 stack.damage(...)
}
```

两处都写，是为了把「命中不掉耐久」变成**双保险**：

| 位置 | 作用 |
|---|---|
| `postHit` 返回 `false` | 根本不让 `postDamageEntity` 被调用 |
| `postDamageEntity` 留空 | 即便将来有人把 `postHit` 改成返回 `true`（例如为了累加 `Stats.USED`），也不会掉耐久 |

### 1.4 不变量与注意

- **不要**为了让命中记入统计而直接把 `postHit` 改成 `true` 就了事——那样虽然目前仍不会掉耐久（因为 `postDamageEntity` 是空的），但等于把安全性交给"另一个方法别被改"。
- 若将来 Seraph 物品改成继承 `SwordItem`（为了拿攻击力与组件），**必须保留**这两个覆写，否则会立刻退回"命中掉耐久"。
- 当前 `ItemSeraphBase extends Item`，而 `Item#postHit` 默认就返回 `false`、`postDamageEntity` 默认为空，所以**这两个覆写目前是"显式钉住既有行为"**，不是修 bug；它们的价值体现在将来换基类或加武器组件时。

### 1.5 验证方法

```bash
python build/tools/check_no_durability_on_hit.py
```

脚本做三件事（纯字节码分析，不加载游戏）：

1. `ItemSeraphBase#postHit` 末尾两条指令必须是 `iconst_0; ireturn`（即返回 false）；
2. `ItemSeraphBase#postDamageEntity` 方法体内 `ItemStack.damage(...)` 调用数必须为 **0**；
3. **对照组**：`net.minecraft.item.SwordItem#postDamageEntity` 必须检出 **1** 处 `ItemStack.damage(...)`，证明该检查确实能发现扣耐久代码。

预期输出：

```
== ItemSeraphBase#postHit ==
   返回 false: OK
== ItemSeraphBase#postDamageEntity ==
   OK：没有任何扣耐久调用
== 对照组 net.minecraft.item.SwordItem#postDamageEntity ==
   体内 ItemStack.damage 调用数: 1  OK（说明本检查有效）
RESULT OK: Seraph 物品命中实体不会损耗耐久
```

### 1.6 反向机制：被攻击时「伤害转耐久」

1.12.2 还有一条与 §1 方向相反的机制（`onHit(LivingHurtEvent)`，LOWEST 优先级）：

```java
ItemStack stack = entityLivingBase.getHeldItemMainhand();
if (stack.getItem() instanceof ItemSeraphBase) {
    float amount = event.getAmount();
    event.setAmount(0);                                            // 抵消伤害
    stack.setItemDamage((int) (stack.getItemDamage() + amount));    // 转成耐久
}
```

即：**主手持有 Seraph 物品时，受到的伤害不扣血，而是扣武器耐久**。

1.21.1 没有 Forge 式可取消的 `LivingHurtEvent`，改用 Fabric API 的
`ServerLivingEntityEvents.ALLOW_DAMAGE`（返回 `false` 即取消本次伤害）：

📄 [SeraphDamageAbsorb.java](../src/main/java/com/hbr_mc/event/SeraphDamageAbsorb.java)，在 `HBR_MC#onInitialize` 里注册一次。

```java
ServerLivingEntityEvents.ALLOW_DAMAGE.register(SeraphDamageAbsorb::allowDamage);

private static boolean allowDamage(LivingEntity entity, DamageSource source, float amount) {
    if (!(entity instanceof ServerPlayerEntity player)) return true;
    if (amount <= 0.0F) return true;

    ItemStack stack = player.getMainHandStack();          // 原版只看主手
    if (!(stack.getItem() instanceof ItemSeraphBase)) return true;

    absorb(stack, amount);                                // 耐久 += 伤害（夹到上限）
    return false;                                         // 抵消本次伤害
}
```

保留的 1.12.2 行为：

- **只看主手**（原版里"主副手都算"的写法是注释掉的）；
- **不检查是否已损坏**——耐久见底后仍然继续吸收（想改成损坏后不再吸收，加一行 `if (ItemSeraphBase.isBroken(stack)) return true;`）；
- 被吸收的量是**护甲减伤前的原始伤害**，与 1.12.2 的 `LivingHurtEvent` 时机一致。

与 1.12.2 的差异：

| 项 | 1.12.2 | 本项目 |
|---|---|---|
| 抵消方式 | `setAmount(0)`，流程带着 0 继续 | 直接取消，因此没有受击动画 / 击退 / 护甲损耗 |
| `damage()` 返回值 | 流程继续，通常为 `true` | 变为 `false`（表示"未造成伤害"） |

#### 耐久耗尽时物品不会消失（已对齐 1.12.2）

1.12.2 里 Seraph 物品的耐久只会在 `maxDamage` 处**夹断**，并打上 NBT 标记 `is_broken`，物品留在背包里等待复活/修理。
它依赖 Forge 的两处补丁：`ItemStack.setItemDamage` 改为委托 `Item.setDamage`，`attemptDamageItem` 改为
`getDamage() > getMaxDamage()` 才判定"该碎"。所以无论"被攻击转耐久"还是"传送扣耐久"，都**不会打碎物品**。

1.21.1 没有这层补丁，标准的 `ItemStack.damage(...)` 会在耐久归零时**销毁物品**，因此本项目改用统一的辅助方法
（📄 [ItemSeraphBase.java](../src/main/java/com/hbr_mc/item/seraph/ItemSeraphBase.java)）：

```java
/** 超过上限时夹到 maxDamage 并打损坏标记，永不销毁物品 */
public static boolean damageDurability(ItemStack stack, double amount) {
    int maxDamage = stack.getMaxDamage();
    if (maxDamage <= 0 || amount <= 0.0D) return isBroken(stack);

    double total = stack.getDamage() + amount;
    boolean exceeded = total > maxDamage;
    int newDamage = exceeded ? maxDamage : (int) total;

    if (exceeded) setBroken(stack);
    stack.setDamage(newDamage);
    return isBroken(stack);
}
```

- 传送收尾与"伤害转耐久"都走这个方法（不再调用 `stack.damage(...)`）；
- 损坏标记用一个**自定义强类型组件**承载：`hbr_mc:seraph_broken`（`ComponentType<Boolean>`，见
  📄 [ModComponents.java](../src/main/java/com/hbr_mc/component/ModComponents.java)），
  对应原版 NBT 的 `is_broken`。之所以不用 `CUSTOM_DATA` 塞 NBT：前者不污染物品通用 NBT、
  序列化/同步走官方组件通道（`codec` + `packetCodec`）、取值也是类型安全的 `Boolean`；
- `isBroken(stack)` 读的是**这个标记**，而不是比较 `damage` 与 `maxDamage` —— 与原版一致：
  耐久**刚好等于**上限时还不算损坏，再多 1 点才置标记；
- 另提供 `repairFully(stack)`（对应 `repairSeraphFully`）与 `revive(stack, amount)`（对应 `reviveSeraph`）用于清除标记。
- 原版 `onUpdate` 里「每天一次判定自动修复」那段已**原样注释**移植为 `inventoryTick`，
  修复概率仍是 `//todo`：见 [ItemSeraphBase.java](../src/main/java/com/hbr_mc/item/seraph/ItemSeraphBase.java#L197-L216)。

实测（真机自测，临时代码已删除）：

```
max=1220 初始broken=false/组件=false
| 恰好到上限: dmg=1220 broken=false 组件=false
| 再超 1 点:  dmg=1220 broken=true  组件=true
| copy() 保留标记=true
| NBT 往返（存档读写）保留标记=true
| repairFully: broken=false dmg=0
```

> NBT 往返那一行是用 `ItemStack.CODEC` + `RegistryOps` 真实编解码验证的，
> 说明这个自定义组件与 `is_broken` 一样能随存档持久化（并且会随物品同步到客户端）。

#### 实测验证与三个坑

真机自测（临时挂上 Seraph 物品、强制生存 + 普通难度后施加 5 点伤害），日志：

```
[诊断] 进入监听器 amount=5.0 物品=hbr_mc:rapid_fire_ss 当前耐久=0 上限=1220
[诊断] 吸收后 耐久=5 玩家主手耐久=5
[自测] damage()=false 生命 20.0 -> 20.0 耐久 0 -> 5 / max 1220
```

随后游戏里真实受到的 11 点伤害同样被吸收（耐久 5 → 16），说明实际游玩时也生效。
（自测代码已删除，仓库中不含临时代码。）

排查过程中踩到的三个坑，以后测同类功能可直接参考：

| 坑 | 现象 | 原因 |
|---|---|---|
| **进存档无敌** | `damage()` 返回 false、事件完全不触发 | 1.21.1 的 `ServerPlayerEntity` 有 `joinInvulnerabilityTicks = 60`，这 60 tick 内 `damage()` 在**进入 `LivingEntity#damage` 之前**就返回 false，`ALLOW_DAMAGE` 自然不触发 |
| **和平难度** | 同上 | `generic` 伤害按难度缩放，和平难度下 amount 被置 0，`PlayerEntity#damage` 在调 `super` 之前就返回 false |
| **创造模式无敌** | 同上 | `abilities.invulnerable` 与实体级 `invulnerable` 都需要清掉 |

> 这三点只影响**测试**，不影响正常玩法中的表现。

#### 与「DP 机制」的关系（重要）

这一段（`SeraphDamageAbsorb`）**不是**将来 DP 移植的障碍，它就是原版**玩家侧 DP 的实现**：

- 1.12.2 的 `DShieldUtil.getRemainDP(player)` 对"主手持有炽天使"的玩家返回
  `stack.getMaxDamage() - stack.getItemDamage() + player.getAbsorptionAmount()`，
  也就是把**武器剩余耐久**当作玩家 DP，吸收伤害的正是这里的 `onHit` → 本工程的 `SeraphDamageAbsorb`；
- 也就是说：玩家 DP 的"扣减/满/破碎"已经就位；HUD 与怪物侧壳规则已经在 DP 移植时补齐
  （见 [dp-system.md](dp-system.md)）；
- 但它返回 `false` 会**取消整次伤害**，而 1.21.1 的 `ALLOW_DAMAGE` 在护甲/吸收值之前触发。
  因此未来若把 DP 做成"吸收值（absorption）"或"护甲后结算"，这条监听器会抢先把伤害吃掉，
  导致 DP 永不掉。**具体顺序与改造方案见 §16.4。**

---

## 2. 耐久条动态颜色

### 2.1 钩子与公式

| | 1.12.2 | 1.21.1 |
|---|---|---|
| 方法 | `Item#getRGBDurabilityForDisplay` | `Item#getItemBarColor` |
| 默认公式 | `hsvToRGB((1 - d) / 3)` → 绿→红 | `hsvToRgb(剩余比例 / 3)` → 绿→红（等价） |

其中 `d = getDurabilityForDisplay(stack)` 在 1.12.2 的语义是**已损失比例**（0.0 = 崭新，1.0 = 完全损坏），
这一点由 Forge 把它改为默认调用自身时的 Javadoc 明确：
[Forge PR #3673](https://github.com/MinecraftForge/MinecraftForge/pull/3673/files) —
`@return 0.0 for 100% (no damage / full bar), 1.0 for 0% (fully damaged / empty bar)`。

### 2.2 实现

```java
@Override
public int getItemBarColor(ItemStack stack) {
    return MathHelper.hsvToRgb(durabilityHue(stack), 1.0F, 1.0F);
}

private static float durabilityHue(ItemStack stack) {
    int maxDamage = stack.getMaxDamage();
    float damageFraction = maxDamage <= 0 ? 0.0F : (float) stack.getDamage() / (float) maxDamage;
    return Math.max(0.0F, 1.5F + damageFraction) / 3.0F;
}
```

即沿用 1.12.2 的 `(1.5 + d) / 3`，因此渐变是 **青 → 蓝 → 紫 → 品红**：

| 已损失耐久 | 色相 | 颜色 |
|---|---|---|
| 0%（崭新） | 0.500 | `#00FFFF` 青 |
| 25% | 0.583 | `#007FFF` 蓝青 |
| 50% | 0.667 | `#0000FF` 蓝 |
| 75% | 0.750 | `#7F00FF` 紫 |
| 100%（损坏） | 0.833 | `#FF00FF` 品红 |

### 2.3 耐久条常显（1.12.2 的 `showDurabilityBar`）

1.12.2 的 `ItemSeraphBase` 覆写了 `showDurabilityBar` 并恒返回 `true` —— 也就是说**满耐久时也显示一条满格耐久条**
（配合上面的青色，崭新状态是一条完整青条）。1.21.1 的对应钩子是 `Item#isItemBarVisible`，
原版默认只在受损时显示（`stack.isDamaged()`）。已按原版意图覆写：

```java
@Override
public boolean isItemBarVisible(ItemStack stack) {
    return stack.getMaxDamage() > 0;   // 1.12.2 是恒 true；这里加保护，避免无耐久物品画出空槽
}
```

若你更想要"只有受损才显示"的原版观感，删掉这个覆写即可。

### 2.4 如何改渐变

- 想回到**原版绿→红**：把 `1.5F + damageFraction` 改成 `1.0F - damageFraction`。
- 想保持"青→品红"但方向反过来：改成 `1.5F + (1.0F - damageFraction)`。
- 只影响 `ItemSeraphBase` 的子类（21 件 Seraph 物品），其它物品仍是原版绿→红。
- 条的长度/可见性没有改动，仍由原版 `getItemBarStep`（剩余耐久按 13 格等分）与 `isItemBarVisible` 决定。

### 2.5 验证方法

```bash
python build/tools/check_bar_color.py
```

脚本按 1.21.1 `MathHelper.hsvToArgb` 的算法逐行复刻计算两套公式的实际颜色，
并检查编译产物里确实存在 `getItemBarColor` 覆写。

---

## 3. 右键传送

### 3.1 行为

| 情况 | 行为 |
|---|---|
| 点击**底面**（`DOWN`） | 不传送（`INVALID_FACE`），先于其它判定 |
| 点击**上表面**（`UP`） | 沿视线水平方向**冲刺**，距离 5 → 4 依次尝试；**潜行时反向**；目标高度为**原位置 +1**（与 1.12.2 的 `attemptTeleport(posX+…, posY+1, …)` 一致） |
| 点击侧面 | 从被点击方块向上搜索墙顶，最高到玩家 Y + 10，取第一个可站立位置 |
| 落点脚部/头部有碰撞 | 拒绝 |
| 落点脚/头/下方有流体 | 拒绝（防进水、防站水面） |
| 未开传送开关 / 冷却中 / 耐久已损坏 | 不传送 |

成功后：**5 tick 冷却**、按移动距离（整数）扣耐久、播放末影果传送音效。
找不到落点：播放发射器失败音效。

传送开关是**按玩家**存在世界存档里的（`PersistentState` → `<world>/data/hbr_mc_seraph_tp.dat`，主世界/下界/末地共用一条记录，
随世界保存与复制），用 `/seraphtp`（别名 `/srtp`、`/toggletp`）切换。

> 旧版写在存档目录之外的 `<gameDir>/saves/<维度>/hbr_mc/seraph_tp.json`，首次读取时会自动迁移并改名为 `*.imported`。

### 3.2 与 1.12.2 的差异（重要）

| | 1.12.2 | 本项目 |
|---|---|---|
| 落点合法性来源 | `EntityPlayerMP#attemptTeleport` 自带检测，失败返回 false | 1.21.1 的 `Entity#teleport` 只做 `refreshPositionAndAngles`，**不检测落点碰撞**，且除了"跨维度复制实体失败"这一种情况外都返回 `true`；因此在传送前用 `canTeleportTo` 自校验 |
| rough（非完整面）模式 | 玩家独立开关 `SERAPH_TELEPORT_ROUGH`，默认关闭；由命令 `/seraphtprough`（别名 `srtpr`、`seraphtpr`、`toggletpr`）切换 | **已移除该开关，默认允许非完整面**（台阶/地毯可直接传送），只校验落点是否站得住 |
| 开关存储 | 玩家持久 NBT（`IDLNBTUtil`，键 `srph_tp` / `srph_tp_r`） | 世界存档内的 `PersistentState`（`SeraphTeleportState`，`<world>/data/hbr_mc_seraph_tp.dat`，按 UUID 记录，全维度共用） |
| 同名类 | `designs/SeraphTeleportControl` 只存 NBT 键与 `canTeleport`/`setSeraphTeleport`，**不含传送执行** | 本工程的 `SeraphTeleportControl` 才是**传送执行**（同名、职责不同） |
| 流体检查 | 无 | 保留本项目原有实现的流体检查 |

> 也就是说：**完整面判定这一层已不存在**，`SeraphTeleportControl#trySeraphTeleport`
> 的签名里没有 rough 参数；想恢复"只允许完整面"需要重新引入判定。

### 3.3 验证方法

```bash
python build/tools/check_seraph_teleport.py
```

遍历父类链，确认 21 件 Seraph 物品的 `useOnBlock` 都声明在 `ItemSeraphBase`
（而不是回落到 `net.minecraft.item.Item` 的默认空实现），并附带一个普通物品作对照。

---

## 4. 稀有度 / 发光 / 堆叠 / 耐久

📄 [SeraphItemSettings.java](../src/main/java/com/hbr_mc/item/seraph/SeraphItemSettings.java) 统一了 Seraph 物品的 `Item.Settings`：

| 项 | 值 | 1.12.2 对应 |
|---|---|---|
| 最大堆叠 | 1 | `setMaxStackSize(1)` |
| 稀有度 | SS → `EPIC`，A/S → `RARE` | `getForgeRarity` → `EnumRarity.EPIC` |
| 耐久上限 | A = 789、S = 960、SS = 1231（默认 Lv.1） | `getMaxDamage`：`base * 倍率 + 加成`，`base = 600 + 7 * 等级` |

1.21.1 的耐久是 `DataComponentTypes.MAX_DAMAGE` 组件，不能像原版那样覆写 `getMaxDamage(ItemStack)` 实时计算。
这里的静态值按**默认等级 1** 代入公式，作为「尚未写入成长数据」时的兜底；等级变化时由 `SeraphUtil`
把按等级算出的上限写进物品堆的 `MAX_DAMAGE` 组件（见 §10），成长后会超过表中的值。

> §1.6 的自测记录（`max=1220` 等）产生于等级系统接入之前，当时默认按 level 0 的 `base = 600` 计算；
> 现在同样一件 SS 初始上限是 1231。

其它已移植的小项：

- **SS 级发光**：`hasGlint` 返回 `super.hasGlint(stack) || seraphRarity == SS`（对应 `hasEffect`）。
- **耐久条常显**：`isItemBarVisible` 在 `maxDamage > 0` 时恒真（对应 `showDurabilityBar` 恒 `true`），见 §2.3。
- **损坏判定**：`isBroken(stack)` 读取自定义组件 `ModComponents.SERAPH_BROKEN`（对应 `SeraphUtil.isBroken` 读 NBT），
  耐久变化统一走 `damageDurability(...)`（夹断 + 置标记，永不销毁物品），详见 §1.6。
- **自动登记**：实例在构造时登记到 `ItemSeraphBase.registeredItems()`，客户端据此按稀有度批量设置提示框配色。
  因此新增 Seraph 物品只需继承本类并给出稀有度，**不需要改提示框代码**。

#### 物品模型与手持姿态（`item/handheld`）

1.12.2 的 21 件武器模型全部是 Blockbench 导出的 **`item/handheld` + 逐件 `display` 变换**
（`thirdperson_*` / `firstperson_*` 的 rotation/translation/scale）。其中 19 件有自定义 `display`
（例如 `rapid_fire` 第三人称 `scale 1.8`、第一人称 `scale 1.3`，明显比原版工具大一号），
`fatal_null` / `fatal_null_ss` 没有 `display`，直接用原版 handheld 的默认姿态。

1.21.1 的 `assets/minecraft/models/item/handheld.json` 与 1.12.2 的数值**完全一致**，
所以移植时应当**原样照抄**原模型的 `display`：

```json
{
  "parent": "minecraft:item/handheld",
  "textures": { "layer0": "hbr_mc:item/<id>" },
  "display": { …照抄 1.12.2 的 display… }
}
```

> **踩过的坑**：第一轮移植时把 21 个模型统一生成成 `minecraft:item/generated`（只有 `layer0`），
> 结果手持时全部是"扁平纸片"、逐件的缩放/倾角全丢——`item/generated` 没有 `display`，
> 而 `item/handheld` 才有那套斜握变换。判断依据不是版本差异：两版 `item/handheld` 数值相同，
> 1.12.2 侧也没有 `isFull3D` / `ItemCameraTransforms` 之类的代码覆写（grep 0 命中）。
> 之后已按"照抄 display"重新生成 21 个模型。

搬运时只需要改两处：`parent` 的命名空间（`item/handheld` → `minecraft:item/handheld`），
以及 `textures.layer0` 的路径（1.12.2 的 `hbr_mc:items/seraph/<name>` → 本工程 `hbr_mc:item/<id>`）。
注意原工程贴图文件曾拼成 `superme_edge.png`（模型 id 是正确的 `supreme_edge`），移植版已改名对齐。

---

## 5. 技能流程（入口）

| 1.12.2 | 1.21.1 | 说明 |
|---|---|---|
| `onItemRightClick` | `use(...)` | 检查 `canUseSkills` 与冷却后开始蓄力 |
| `getMaxItemUseDuration` = 20 | `getMaxUseTime` = 20 | |
| `getItemUseAction` = `EnumAction.BOW` | `getUseAction` = `UseAction.BOW` | |
| `onItemUseFinish` | `finishUsing(...)` | 潜行 → `castSkillSneak`，否则 → `castSkillNonSneak` |
| `canUseSkills`（无 `SELF_RECOIL` 反伤） | 查 `ModPotion.SELF_RECOIL` 状态效果 | 1.21.1 的 `hasStatusEffect` 需要 `RegistryEntry` |

`castSkillNonSneak` / `castSkillSneak` 在基类里是**空实现**，由具体武器覆写（与 1.12.2 一致）；
完整的技能系统（次数、等级、结算收尾、BUFF 消耗、连射/散射、对实体施法）见 §13。

---

## 6. 移植状态与仍然缺的部分

### 6.1 本轮补齐的能力（原 §6 清单）

| 原能力 | 现在的实现 | 说明 |
|---|---|---|
| `getAttributeModifiers` / `addToMap` | [SeraphAttributes.java](../src/main/java/com/hbr_mc/item/seraph/SeraphAttributes.java) | 写 `ATTRIBUTE_MODIFIERS` 组件，见 §12 |
| `getAttrValue` / `getAttrValuePercent` | [ItemSeraphBase.java](../src/main/java/com/hbr_mc/item/seraph/ItemSeraphBase.java) | 公式与"缺 break"的原行为都保留 |
| `SeraphAttrData` / `SeraphBoostUnit` / `SeraphBoostConst` | `item/seraph` 下同名类 | 数值逐条照抄 |
| 六维与 DP 属性注册 | [ModAttributes.java](../src/main/java/com/hbr_mc/attribute/ModAttributes.java) + `AttributeContainerMixin` | 1.21.1 需要 mixin 才能给所有生物追加属性 |
| `getSkillLimit/Level/LevelMax/Left`、`canUseSkill`、`getMaxSkillSlot`、`skillUseMark` | `ItemSeraphBase` 同名方法 + 6 个整数组件 | 见 §13.2 |
| `itemInteractionForEntity` → `castSkillFriend/Enemy` | `Item#useOnEntity` | 见 §13.6 |
| `getSubItems` 的创造栏变体 | `ItemSeraphBase#creativeVariants` + `ModItemGroups` | 见 §14 |
| `fasterCooldown` | `ItemSeraphBase#fasterCooldown` | 见 §13.3 |
| `SeraphDecomp` | `SeraphDecompRecipe` | 见 §11.5 |
| `ItemLottery` | `LotteryItem` | 见 §15 |
| DP（护盾式耐久条）+ 头顶 HUD | `DpService` / `EntityCancer` 壳 / `DpBarRenderer` | 见 §16、[dp-system.md](dp-system.md) |
| 普通近战走六维公式 | `SeraphAttackRework` | 见 [dp-system.md](dp-system.md) §2.6 |

### 6.2 仍然没有移植的部分

| 原能力 | 依赖 | 备注 |
|---|---|---|
| `EntityNPC` / `ItemSeraphForNPC` 与 NPC 的施法分支 | NPC 实体整体未移植 | `useOnEntity` 里"友方"目前只判 `PlayerEntity` |
| `SeraphRetrieve`（死亡时保住主手武器） | 玩家持久数据 | 未移植；1.21.1 可改用 `ServerPlayerEntity` 的死亡/重生事件 |
| Cancer 的六维数值 | 原 `set6Attr` / `boostAttr` | ✅ 已移植（含雪地/沙漠加成），见 [cancer-entity.md](cancer-entity.md) §2.1 |
| 技能升级 | 击杀星癌体时 1% 随机升一个可用槽位 | ✅ 已移植（`EntityCancer.trySkillLevelUp`，见 [cancer-entity.md](cancer-entity.md) §2.7）；`/seraph skill` 保留作调试 |
| 技能次数恢复 | 治疗补给箱 `BlockHealStash`（满修 + `usage_N` 清零） | ✅ 已移植 `heal_stash` / `heal_stash_perma`；生存来源＝时钟塔结构，见 [clock-tower.md](clock-tower.md) |
| 治疗总开关（`BAN_HEAL`，默认开） | `DesignBanHeal`：取消玩家经 `heal` 的治疗，仅补给箱放行 | ✅ 已移植（`BanHeal` + `LivingEntityHealMixin` + 配置/命令/Cloth 界面），见 [ban-heal.md](ban-heal.md) |
| 护甲/饰品的属性加成 | `ItemArmorCancer` 的随机属性 | 星癌体套装在 1.21.1 只是普通盔甲 |
| `eraseAttrDesc`（HideFlags） | Forge 专有 | 已等价实现：`withShowInTooltip(false)`（§12.4） |
| `shouldCauseReequipAnimation` / `doesSneakBypassUse` / `canItemEditBlocks` / `getHasSubtypes` | Forge 专有钩子 | 1.21.1 无对应 API（不影响现有行为） |

---

## 7. 验证脚本

均位于 `build/tools/`（**不参与打包**，且会被 `gradlew clean` 删除；路径是写死的绝对路径，换机器需改）。

| 脚本 | 作用 |
|---|---|
| `check_no_durability_on_hit.py` | §1：确认命中不掉耐久，并用原版 `SwordItem` 作对照 |
| `check_bar_color.py` | §2：复刻 `hsvToArgb` 计算实际渐变色，并确认覆写存在 |
| `check_seraph_teleport.py` | §3：确认全部物品都继承 `useOnBlock` |
| `verify_mixin.py` | 提示框 Mixin 的注入点/签名校验（见 [tooltip-style.md](tooltip-style.md)） |
| `classfile.py` | 上述脚本共用的 class 文件解析器 |

另外有一条**真机链路自检**（启动服务端 → 108 项检查 → 自动关服）：

```bash
$env:HBR_MC_SELFTEST="true"; .\gradlew.bat runServer
```

覆盖属性 mixin / 属性组件 / 六维数值 / 耐久与夹断 / 技能次数 / 伤害公式 / 配方加载 / 弹丸 /
DP 壳与破壳规则 / BAN_HEAL 与补给箱 / 时钟塔，细节见 §17。

---

## 8. 维护提醒

1. **改 `postHit` 返回值前**先读 §1：在 1.21.1 里 `true` 会启动扣耐久链路。
2. **换物品基类**（如改继承 `SwordItem`）时，务必保留 §1 的两个覆写，并重跑 `check_no_durability_on_hit.py`。
3. **改耐久公式**时同步更新 `SeraphItemSettings` 与 §4 的数值表。
4. 新增 Seraph 物品只需继承 `ItemSeraphBase` 并给出稀有度；提示框配色、右键传送、属性组件、
   创造栏三变体与抽卡池登记都会**自动生效**；要带技能就覆写 `castSkill*` 与 `getSkillLimit`。
5. **移植/新增武器模型时，`parent` 必须是 `minecraft:item/handheld` 并照抄原模型的 `display`**
   ——写成 `item/generated` 会让武器在手持时变成扁平纸片、丢掉逐件的倾角与缩放（§4 末尾的踩坑记录）。

---

## 9. 与 1.12.2 源码的核对记录

核对对象：`D:\hbr_mc\HBR_MC-main`（1.12.2 工程，包名 `com.deeplake.hbr_mc`）——**只读检查，未做任何修改**。

| 项 | 核对结论 | 影响 |
|---|---|---|
| `ItemBase` 的父类 | `ItemBase extends Item`（**不是** `ItemSword`/`ItemTool`） | §1 的旧解释有误，已修正：那个 `hitEntity` 覆写在 1.12.2 是空操作 |
| `hitEntity` 默认行为 | `Item.hitEntity` 不扣耐久；只有 `ItemSword` 等子类扣 | 同上；"命中不掉耐久"在 1.12.2 本来就成立 |
| `getDurabilityForDisplay` | `ItemSeraphBase` **没有**覆写它，用的是 `Item` 默认（已损失比例 0→1） | 确认 §2 的 `(1.5 + d)/3` 公式与青→品红走向正确 |
| `showDurabilityBar` | 恒返回 `true`（满耐久也显示条） | 之前漏移植，已补 `isItemBarVisible`（§2.3） |
| `hasEffect` | `stack.isItemEnchanted() \|\| seraphRarity == SS` | 1.21.1 的 `Item#hasGlint` 默认即 `stack.hasEnchantments()`，现有覆写等价，无需改 |
| 冲刺目标高度 | 1.12.2 为 `attemptTeleport(x, posY + 1, z)` | 之前误写成"保持原高度"，已修正为 +1（§3.1） |
| rough 模式与命令 | 有 `/seraphtprough`（别名 `srtpr`、`seraphtpr`、`toggletpr`），开关存玩家 NBT `srph_tp_r` | 本项目按你的要求改为默认允许；若要恢复，可参照该命令与键名 |
| 传送开关存储 | 玩家持久 NBT（键 `srph_tp`），由 `designs/SeraphTeleportControl` 的 `canTeleport`/`setSeraphTeleport` 读写 | 本项目改为世界存档内的 `PersistentState`（`SeraphTeleportState`，主世界 `data/` 下，全维度共用）：同样跨维度生效，但作用域是**存档**而不是**玩家**（换存档不带走） |
| `getMaxDamage` | `base = 600 + 7 * level`；SS `×1.7+200`、S `×1.5+50`、A `×1.3` | 与 §4 的 1231 / 960 / 789（默认 Lv.1）一致；等级接入前按 level 0 算得 1220 / 950 / 780 |
| `getAttrValue` 的 switch | 确认**确实缺 `break`**：SS 先 +15 再落到 S 再 +5（合计 +20），S 为 +5，A 为 +0 | 已按原行为移植（§12.2）：SS=20 / S=5 / A=0；想改成互斥分支需同时改自测里的独立复算 |
| `getMaxSkillSlot` 的 switch | SS→2、S→`break`→末尾 `return 2`、A→1 | 即 SS=2、S=2、A=1 |
| `onItemUse` 的客户端提示 | 客户端分支**不看开关状态**，每个会话首次右键必提示一次，并会提示"非完整面需 rough" | 本项目只在未开启开关时提示、且不再提示 rough（有意改进） |
| `eraseAttrDesc`（HideFlags） | 靠 NBT `HideFlags` 隐藏属性行 | 已等价移植：组件 `withShowInTooltip(false)`（§12.4） |
| `shouldCauseReequipAnimation` / `doesSneakBypassUse` / `canItemEditBlocks` / `getHasSubtypes` | 1.12.2/Forge 专有钩子 | 1.21.1 无对应 API，未移植（不影响现有行为） |
| `setDamage` 覆写 / `is_broken` | 1.12.2 借 Forge 的 `Item.setDamage` 钩子夹断并写 NBT 标记，`isBroken` 读标记 | 1.21.1 无法覆写 `setDamage`：已改为 `damageDurability(...)` + 自定义组件 `seraph_broken`，语义一致（§1.6） |

> 总结：**没有发现需要回退的移植**。本轮修正了 2 处自身实现错误（冲刺高度、漏掉耐久条常显）
> 与 1 处文档错误（`hitEntity` 的解释）；并在核对源码后补上了「伤害转耐久」（§1.6），
> 以及把"耐久耗尽不消失 + 损坏标记"的语义对齐到 1.12.2。

---

## 10. 等级 / 强化 / 突破（`SeraphUtil`）

> 对应 1.12.2 的 `items/seraph/SeraphUtil`（等级/经验/突破/强化计数）与 `designs/SeraphBoostConst`（上限表）。
> 数据与上限在本书；强化/突破对属性的加成已经接上，见 §12。

### 10.1 数据与组件

| 项目 | 1.12.2 NBT | 1.21.1 组件 | 默认 | 范围 |
|---|---|---|---|---|
| 等级 | `lv_idl` | `hbr_mc:seraph_level` | 1 | `[1, 最大等级]` |
| 经验 | `lv_xp` | `hbr_mc:seraph_xp` | 0 | `>= 0` |
| 强化 | `boost_lvl` | `hbr_mc:seraph_boost` | 0 | `[0, 强化上限]` |
| 突破 | `brk_thru` | `hbr_mc:seraph_breakthrough` | 0 | `[0, 突破上限]` |

四个组件都是强类型 `Integer`，随物品序列化与网络同步，客户端提示框可直接读。

### 10.2 公式与上限

| 项目 | 规则 |
|---|---|
| 每级经验 | `等级 * 100` |
| 最大等级 | SS `120 + 突破*10`、S `110 + 突破*2`、A `100 + 突破` |
| 突破上限 | SS 4、S 10、A 20 |
| 强化上限 | SS 57、S 38、A 18 |
| 耐久 | `base = 600 + 7*等级`，SS `*1.7+200`、S `*1.5+50`、A `*1.3`，写入物品的 `MAX_DAMAGE` 组件 |

📄 [SeraphUtil.java](../src/main/java/com/hbr_mc/item/seraph/SeraphUtil.java)、
📄 [SeraphBoostConst.java](../src/main/java/com/hbr_mc/item/seraph/SeraphBoostConst.java)、
📄 [CommandSeraph.java](../src/main/java/com/hbr_mc/command/CommandSeraph.java)。

### 10.3 命令

需要权限等级 2，作用于主手：

```
/seraph info
/seraph level <等级>
/seraph xp <数量>
/seraph boost <次数>
/seraph breakthrough <次数>
```

### 10.4 已验证（`runServer` 自测）

```
init lv=1 xp=0 max=789 calc=789
| +250xp -> lv=3 xp=50 max=807 calc=807
| bt=2 maxLv=102 lv=3
| lv999 -> lv=102 max=1708
| boost999 -> 18  boost-3 -> 0
| damage clamps to 789/789
| copy lv=1 copy boost=0
| cmd=true
```

（`max` 是物品堆上的 `MAX_DAMAGE`，`calc` 是按等级公式算出的值；两者一致说明写入链路生效。）

### 10.5 已知差异 / TODO

- **经验来源**：经验书已移植（报告书 I 500、II 2000，见 §11）；击杀 Cancer 也会给手持炽天使加
  `等级×10 + 5×STR` 点经验（`EntityCancer#onDeath`，见 [cancer-entity.md](cancer-entity.md)）。
  Cancer 的 AI / 自然生成 / 渲染均已移植；`/seraph xp` 保留作调试入口。
- **强化/突破的属性加成**：已接上（§12）——固定值走 `ADD_VALUE`、百分比走 `ADD_MULTIPLIED_TOTAL`，
  每次突破再按 `SeraphBoostConst.attrPercentagePerBreak` 加百分比。
- **升级扣费曲线**：原版循环用起始等级 `getXPForLevel(level)` 判定（一次加大量经验时每级同价），
  这里保持原样并在 `SeraphUtil#addXP` 注释了改法。
- **提示框**：等级/强化/突破三行已加到 `ItemSeraphBase#appendTooltip`，文案键与 1.12.2 的
  `desc.hbr_mc.seraph.*` 对齐；`msg.hbr_mc.level_up` 用于升级提示。

---

## 11. 升级 / 强化 / 突破的合成配方

> 对应 1.12.2 `init/RegisterRecipes` 里注册的自定义配方类：`RecipeXpBookUp`、`RecipeSeraphBoost`、
> `RecipeSeraphBoost2`、`SeraphBreakThroughBySame`、`SeraphBreakThroughByShard`、`SeraphRankUp`。
> 这些配方要读写输入物品的成长数据，无法用原版 JSON 配方表达，因此用 `SpecialCraftingRecipe` 实现。

### 11.1 配方一览

| 配方 ID | 输入 | 结果 | 1.12.2 对应 |
|---|---|---|---|
| `hbr_mc:seraph_xp_book` | 1 把炽天使 + 1 本经验书 | 复制武器，加经验（书 I 500 / II 2000） | `RecipeXpBookUp` |
| `hbr_mc:seraph_boost_shell` | 1 把炽天使 + 5 个癌壳 | 强化 +1，仅在 `boost < 8` 时匹配 | `RecipeSeraphBoost` |
| `hbr_mc:seraph_boost_material` | 1 把炽天使 + 1 个诺瓦原水 | 强化 +1，仅在 `boost >= 8` 时匹配 | `RecipeSeraphBoost2` |
| `hbr_mc:seraph_breakthrough_same` | 2 把同名炽天使（第二把突破为 0） | 第一把突破 +1 | `SeraphBreakThroughBySame` |
| `hbr_mc:seraph_breakthrough_shard` | 3×3：中心 SS 武器 + 8 个 SS 碎片 | 突破 +1 | `SeraphBreakThroughByShard` |
| `hbr_mc:seraph_rank_up` | 3×3：中心 A 级武器 + 8 个 SS 碎片 | 对应 SS 武器，保留成长数据 | `SeraphRankUp` |
| `hbr_mc:seraph_decomp` | 1 把任意炽天使 | SS 万能碎片（A 得 1、SS 得 4），见 §11.5 | `SeraphDecomp` |

配方 JSON 只有 `type` + `category`（例如 `data/hbr_mc/recipe/seraph_xp_book.json`），匹配与产物全部在代码里。

### 11.2 实现

- 📄 [ModRecipes.java](../src/main/java/com/hbr_mc/recipe/ModRecipes.java) — 注册 7 个
  `SpecialRecipeSerializer`（`hbr_mc:seraph_*`），在 `HBR_MC#onInitialize` 里调用；
- 📄 [recipe 包](../src/main/java/com/hbr_mc/recipe) — 7 个配方类，均继承 `SpecialCraftingRecipe`；
- 📄 [XpBookItem.java](../src/main/java/com/hbr_mc/item/XpBookItem.java) — 经验书携带经验值（500/2000），
  `ModItems` 里的 `XP_ITEM_1/2` 已改成这个类；
- 📄 [SeraphUtil.java](../src/main/java/com/hbr_mc/item/seraph/SeraphUtil.java) — 新增
  `copyProgression(from, to)`，用于升阶时复制等级/经验/强化/突破/损坏标记，并按目标稀有度重算耐久。

几个实现细节：

- **突破同名判定**：按槽位顺序把第一个炽天使当「本体」，第二个必须是同名物品且突破次数为 0；
  输入里只要出现非炽天使物品就不匹配（最初漏了这一步，导致「武器 + 经验书」被突破配方抢走，已修）；
- **强化门槛**：0–8 次用癌壳（一次 5 个），第 9 次起用强化材料；上限由
  `SeraphBoostConst.getMaxBoost` 决定（SS 57 / S 38 / A 18），`addBoost` 会夹断；
- **碎片突破上限**：1.12.2 注册时写的是 5，但 SS 的实际上限是 4，这里按 `getMaxBreakThrough` 判定，
  避免第 4 次后还匹配成功、白耗 8 个碎片；
- **升阶映射**：1.12.2 为每一对 A/SS 注册一条配方，但会跳过 SS 仍是 `ItemWIP` 占位的族；
  本工程同样只映射 6 对（`BRAVE_BLUE` / `RAPID_FIRE` / `CLAVIS` / `GLITTER_SHADOW` /
  `PHANTOM_WEAVER` / `FATAL_NULL`），写死在 `SeraphRankUpRecipe#rankUpTarget`；
  `supreme_edge` 的 SS 是占位物品（原版即如此），所以**不**给升阶；
- **配方书**：`SpecialCraftingRecipe` 默认 `isIgnoredInRecipeBook()`，所以这 7 条不会出现在配方书里，
  和 1.12.2 的自定义配方一致，需要手动摆格子。

### 11.3 实测（`runServer`）

```
xp_book            -> seraph_xp_book            brave_blue     lv=6  xp=0  boost=0 bt=0
boost_shell        -> seraph_boost_shell        brave_blue     lv=1  xp=0  boost=1 bt=0
boost_material     -> seraph_boost_material     brave_blue     lv=1  xp=0  boost=9 bt=0
breakthrough_same  -> seraph_breakthrough_same  brave_blue     lv=1  xp=0  boost=0 bt=1
breakthrough_shard -> seraph_breakthrough_shard brave_blue_ss  lv=1  xp=0  boost=0 bt=1
rank_up            -> seraph_rank_up            brave_blue_ss  lv=3  xp=0  boost=2 bt=0
```

（`xp_book` 用 500 经验从 1 级升到 6 级；`rank_up` 的输入是 3 级、2 强化的 A 武器，
产物保持了等级与强化，说明 `copyProgression` 生效。）

### 11.4 差异 / 现状

- **属性加成已接上**：强化/突破现在会通过属性组件生效（见 §12）；
- **强化材料不区分类别**：原版按武器类型（斩/突/打）要求对应材料，但多数炽天使物品的
  `seraphType` 仍是占位值，无法判断，所以三种材料通用；
- **分解已移植**（见 §11.5）；
- 击杀 Cancer 给经验已经接上（见 [cancer-entity.md](cancer-entity.md)），但 Cancer 暂无 AI/生成/渲染。

### 11.5 分解配方（`SeraphDecomp`）

| 项目 | 1.12.2 | 本项目 |
|---|---|---|
| 配方形态 | 每把武器一条 1×1 `ShapedRecipes` | 一条 `SpecialCraftingRecipe`（`hbr_mc:seraph_decomp`） |
| 匹配条件 | 输入格子只有该武器 | 输入格子**只有一件炽天使** |
| 产物 | A → 1 个 SS 碎片；SS → 4 个 | 同左 |
| 成长数据 | 不保留（武器本身被消耗） | 同左 |

📄 [SeraphDecompRecipe.java](../src/main/java/com/hbr_mc/recipe/SeraphDecompRecipe.java) +
[seraph_decomp.json](../src/main/resources/data/hbr_mc/recipe/seraph_decomp.json)。

> 与原版"每个物品一条配方"的差别：这里靠稀有度决定产物数量，因此新增炽天使武器时**不需要**再补配方，
> 代价是无法给某一件武器单独配不同的分解数量（原版也没这么用）。

---

## 12. 六维属性与加成（`ModAttributes` / `SeraphAttrData` / `SeraphAttributes`）

### 12.1 属性和它们的注册

对应 1.12.2 `init/RegisterAttr`。8 个属性，基值都是 0：

| 键 | 含义 | 1.12.2 字段 |
|---|---|---|
| `hbr_mc:str` | 力量 | `STR` |
| `hbr_mc:dex` | 灵巧 | `DEX` |
| `hbr_mc:end` | 耐久 | `END` |
| `hbr_mc:men` | 精神 | `MEN` |
| `hbr_mc:int` | 智力 | `INT` |
| `hbr_mc:luc` | 幸运 | `LUC` |
| `hbr_mc:dpmax` | DP 上限 | `DP_MAX` |
| `hbr_mc:dpsync` | DP 已损失 | `DP_LOSS_SYNC` |

**1.21.1 的难点**：属性是注册表对象（`Registries.ATTRIBUTE`），而每个生物的属性实例表来自
该实体类型的 `DefaultAttributeContainer`。Fabric 只能"整体替换某实体类型的属性表"
（`FabricDefaultAttributeRegistry`），没有"给所有生物追加一个属性"的 API。

因此本工程用 `AttributeContainerMixin` 在**每个 `AttributeContainer` 构造末尾**把这 8 个属性塞进
内部的 `custom` 表——语义等价于 1.12.2 在 `EntityConstructing` 里对所有 `EntityLivingBase`
调 `getAttributeMap().registerAttribute(attr)`。

> 为什么必须进 `custom` 表：`AttributeContainer#getCustomInstance` 查不到时会去 `fallback`
> （`DefaultAttributeContainer`）找，再查不到就 `return null`。所以"只在物品上加修饰符"是无效的
> ——实体身上必须先有这个属性实例。

### 12.2 固定值加成（`getAttrValue`）

```
base = 等级 + 7
switch (稀有度) {
    case SS: base += 15;     // ← 原版这里没有 break
    case S:  base += 5;
    default: ;
}
遍历前「强化次数」条强化，把 FIXED 项累加（属性相同，或该条的 attr 为 null 也算）
```

**原版 switch 缺 break 是确认过的现状**（§9），效果是 SS 合计 +20、S +5、A +0。
更需要注意的是 `attr == null` 的"全局"条目：它们会**对每个属性都加一次**，
所以 SS 强化表里那些 `//global` 的 `+1` 实际是"六维各 +1"。

### 12.3 百分比加成（`getAttrValuePercent`）

```
起点 = SeraphAttrData 里 [稀有度 + 职业] 查到的那张表
逐条累加强化里的 PERCENT 项（attr 相同或为 null）
再 += SeraphBoostConst.attrPercentagePerBreak(稀有度) × 突破次数
```

- 表在 [SeraphAttrData.java](../src/main/java/com/hbr_mc/item/seraph/SeraphAttrData.java)，
  数值逐条照抄；A 级是"0.30 - 0.20"这类原写法换算后的结果（注释里保留了原式）；
- **S 级不分职业**：原版 `getData` 对 S 一律返回 `fighterA`，本移植用三份相同的表保留该行为；
- 突破系数：SS 10% / S 3% / A 1%（每突破一次）。

### 12.4 组件与提示框

1.21.1 的属性修饰符是物品堆组件，`Item` 没有"按堆实时计算"的覆写点。本工程的做法：

| 时机 | 动作 |
|---|---|
| 等级 / 强化 / 突破变化（`SeraphUtil` 的 setter） | 调 `SeraphAttributes.refresh(stack)` 重写组件 |
| 创造栏变体、配方产物 | 生成时写一次 |
| 旧存档 / 其它来源的物品 | `ItemSeraphBase#inventoryTick` 每秒兜底刷新（内容相同则不写） |

组件内容（共 14 条，全部 `MAINHAND`）：

- 攻击力 `等级 + 3`（`ADD_VALUE`）、攻击速度 `-2.4`（`ADD_VALUE`）；
- 六维各两条：固定值（`ADD_VALUE`）+ 百分比（`ADD_MULTIPLIED_TOTAL`）。

`withShowInTooltip(false)` 关掉原版属性行（等价于原版用 `HideFlags` 隐藏），
改由 `appendTooltip` 输出同样的说明：
`desc.hbr_mc.seraph.attr_desc`（`§d%s §b+%s +%s%%`），顺序为 力量/灵巧/耐久/精神/智力/幸运。

### 12.5 自测结果（`HBR_MC_SELFTEST=true gradlew runServer`）

A 级 BraveBlue，Lv.10 / 强化 18 / 突破 5（职业 FIGHTER）：

```
[自测] OK   ATTRIBUTE_MODIFIERS 组件存在
[自测] OK   属性修饰符条目数 = 14（实际 14）
[自测] OK   属性 str 期望 28.750 实际 28.750
[自测] OK   属性 dex 期望 23.100 实际 23.100
[自测] OK   属性 end 期望 27.500 实际 27.500
[自测] OK   属性 men 期望 26.400 实际 26.400
[自测] OK   属性 int 期望 23.100 实际 23.100
[自测] OK   属性 luc 期望 26.400 实际 26.400
```

（期望值是自检里**独立复算**的：固定值 × (1 + 百分比)，与物品组件的实际叠加结果比对。）

---

## 13. 技能系统

### 13.1 数据：6 个组件

1.12.2 用三对 NBT 键 `sLv_1..3` / `usage_1..3`，1.21.1 的组件没有数组形态，因此拆成 6 个强类型组件：

| 1.12.2 | 本项目组件 | 默认 | 范围 |
|---|---|---|---|
| `sLv_N` | `hbr_mc:seraph_skill_level_N` | 1 | [1, 10] |
| `usage_N` | `hbr_mc:seraph_skill_usage_N` | 0 | ≥ 0 |

### 13.2 次数与等级（`ItemSeraphBase`）

| 方法 | 语义 |
|---|---|
| `getSkillLimit(stack, slot)` | 该槽位可用次数；`-1` = 没配置（默认实现） |
| `getSkillLevel/Max` | 技能等级（1..10） |
| `getSkillLeft` | `limit - usage` |
| `canUseSkill` | `limit > 0 && left > 0` |
| `getMaxSkillSlot` | SS=2、S=2、A=1（原版 switch 的落空行为照抄） |
| `skillUseMark` | 使用次数 +1 |

各武器的 `getSkillLimit` 都按原版公式：`uses + clamp(等级-1, 0, usesGrowth)`，
其中 `uses / usesGrowth` 来自 `CombatConfig` 里对应的 `SkillConf`。

> **次数恢复的来源**：1.12.2 靠治疗补给箱 `BlockHealStash` 右键触发
> `recoverSeraphSkill`（满修 + 所有 `usage_N` 清零）。本工程已移植该方块：
> `hbr_mc:heal_stash`（一次性、回 5）与 `hbr_mc:heal_stash_perma`（不可破坏、回 99），
> 逻辑在 `HealStashBlock#onUse`（音效 → 回血 → 满修并清次数 → 200 tick 物品冷却 → 一次性版本移除方块）。
> 生存里能拿到的是 **`heal_stash_perma`，来自时钟塔结构**（`clock_tower`，主世界约 0.5%/区块，
> 见 [clock-tower.md](clock-tower.md)）；一次性 `heal_stash` 和原版一样没有获取途径（创造限定）。
> **`BAN_HEAL` 默认开启时，补给箱是唯一被放行的玩家回血方式**；它的满修、清次数、上冷却流程
> 不经过 `player.heal`，因此不受禁疗影响（`BanHeal.withHealingAllowed` 只包住 `player.heal(...)`）。
> 详见 [ban-heal.md](ban-heal.md)。
> **技能等级**的获取途径也已接上：击杀星癌体时按 `CombatConfig.SKILL_UP_CHANCE`（1%）随机挑一个可用槽位 +1 级
> （`EntityCancer.trySkillLevelUp`，判定规则与 1.12.2 `dropLoot` 一致：32 格内每个手持炽天使的玩家各判定一次，
> 槽位范围取 `getMaxSkillSlot`，上限 10）。`/seraph skill` 仍保留作调试入口。

### 13.3 结算收尾（`postCastSkill`）与冷却加速

```
currentBuffRateTotal = 0                 // 无论用没用 BUFF 都重置
swingHand + 统计 USED + 播音效
cd = SP * 20 tick
if (!创造模式 && fasterCooldown(stack)) cd = cd * 0.67
else if (创造模式) cd = 20
setCoolDown(cd)
```

`fasterCooldown`：**除 BraveBlue SS 以外**的 SS 级武器、且突破过（`bt > 0`）时成立。

### 13.4 攻击力上升的消耗（`calcAtkBuffSkill`）

对应 1.12.2 `RegisterEffects.SKILL_ATK_UP_*` 三个"纯标记"效果：

| 效果 | 每层威力 |
|---|---|
| `hbr_mc:skill_atk_up_3`（GREATER） | +90% |
| `hbr_mc:skill_atk_up_2` | +65% |
| `hbr_mc:skill_atk_up_1`（LESSER） | +50% |

最多消耗 2 层，优先级 GREAT → 普通 → LESSER。结果写进静态字段
`ItemSeraphBase.currentBuffRateTotal`；弹丸生成时**快照**它（原版 `EntityHBRProjectile#atkUpRate`）。

> 原版这把累计值其实没有进入伤害公式（`CombatUtil` 不读它），本移植保留同样的"快照 + 结算时替换"
> 流程，但不额外发明用法——数值目前只用于日志/后续扩展。

### 13.5 弹丸、连射与散射

| 1.12.2 | 本项目 |
|---|---|
| `EntityHBRProjectile`（继承 `EntityIdlProjectile`） | [EntityHBRProjectile.java](../src/main/java/com/hbr_mc/entity/projectile/EntityHBRProjectile.java)（继承 `Entity`） |
| `ItemSeraphCannonBase.volleyAttack / spreadAttack / rotate` | 同名方法，`getMaxUseTime = 60`、松手开火 |
| 命中音效 | `BLOCK_LAVA_EXTINGUISH` |
| 渲染 | [HBRProjectileRenderer.java](../src/client/java/com/hbr_mc/client/renderer/HBRProjectileRenderer.java)（广告牌四边形） |

- 直线飞行、每 tick ×0.99、上限 100 tick；
- 方块碰撞用 `World#raycast`，生物碰撞用"射线 × 包围盒"取最近目标；
- 命中伤害按 `attackType` 走 `CombatUtil.HPAttack / DPAttack / attackAsHBR`。

### 13.6 对实体右键（`useOnEntity`）

对应原版 `itemInteractionForEntity`：

| 目标 | 1.12.2 | 本项目 |
|---|---|---|
| `EntityPlayer` / `EntityNPC` | `castSkillFriend` | `PlayerEntity`（NPC 未移植） |
| `IMob` / `EntityCancer` | `castSkillEnemy` | `HostileEntity`（星癌体继承它） |
| 其它（船、羊…） | 什么都不做 | 同左 |

冷却中直接 `PASS`；无论是否施法成功都返回 `PASS`（让后续的 `use`/`useOnBlock` 仍可能生效），与原版一致。

### 13.7 伤害公式（`CombatUtil`）

公式与 1.12.2 逐行一致（详见类的 Javadoc）：攻击侧按 `STANDARD / STR_FOCUS / DEX_FOCUS / INT_FOCUS`
计算 `refAttr`，防御侧按 `MEN / END` 计算 `enemyAttr`，暴击（幸运）先给 `enemyAttr - 50`，
再分段换算成"最低伤害的 0.01 ~ 5 倍"，最后乘 0.9~1.1 的随机浮动。

与 1.12.2 的实现差异只有两处：

1. 伤害来源用 1.21.1 的原版类型：`playerAttack` / `mobAttack` / `thrown(projectile, owner)`
   （原版是 `causePlayerDamage` / `causeMobDamage` / `causeIndirectDamage(...).setProjectile()`，语义对应）；
2. 多段伤害前把 `Entity#timeUntilRegen` 清零（原版是 `hurtResistantTime = 0`）。

### 13.8 自测结果

```
[自测] OK   修复槽次数 = 7（实际 7）
[自测] OK   终极槽次数 = 3（实际 3）
[自测] OK   用掉 2 次后剩余 = 5（实际 5）
[自测] OK   未配置次数的槽位不可施放（limit=-1）
[自测] OK   概率 0 时技能不升级
[自测] OK   概率 1 时每次命中（实际 10/10）
[自测] OK   SS 升级落在 0/1 两个槽（等级和 = 12，应为 12）
[自测] OK   等级提升后可用次数同步（槽 0 limit=10）
[自测] OK   升级不消耗技能次数
[自测] OK   A 级只升槽 0（槽 0 = 10，槽 1 = 1）
[自测] OK   技能等级封顶 10
[自测] OK   非炽天使物品不会升级
[自测] OK   1% 概率量级正确（10000 次命中 93 次，预期约 100）
[自测] OK   伤害结算扣血（1000.000 -> 475.141）
[自测] OK   第二段仍然生效（475.141 -> 0.000）
```

---

## 14. 创造栏变体（`getSubItems`）

每个炽天使物品在创造栏里有 3 个条目，对应 1.12.2 `getSubItems`：
常规 / 满技能等级+满强化 / 再满突破。

- 生成逻辑集中在 `ItemSeraphBase#creativeVariants(Item)`；
- 顺序要点：**先写突破再设等级**（`setLevel` 会按 `getMaxLevel` 夹断），
  写强化要在刷新属性之前完成；
- 原版那三个条目都会调 `eraseAttrDesc`，本移植由 `withShowInTooltip(false)` 天然满足。

## 15. 抽卡券（`ItemLottery`）

| 项目 | 1.12.2 | 本项目 |
|---|---|---|
| 类 | `ItemLottery` | [LotteryItem.java](../src/main/java/com/hbr_mc/item/LotteryItem.java) |
| 池子 | `addA` / `addSS`，在 `ItemSeraphBase` 构造里登记 | 同左（构造时自动登记） |
| SS 概率 | `ModConfig.CONFIG.SS_CHANCE = 0.1` | `LotteryItem.SS_CHANCE = 0.1` |
| SS 表现 | 双音效 + 屏幕标题 `item.<id>.toast` | 同左（`TitleS2CPacket`） |
| 聊天播报 | 斜体武器名 | 同左 |
| 背包满 | 忽略 | 掉在脚下（避免抽到的东西消失） |
| 创造模式 | 照样消耗 | 不消耗 |

自测里已验证池子规模：**A 级 8 种、SS 级 7 种**（= 8 个 A 物品 + 7 个 SS 物品）。

## 16. DP（护盾式耐久条）

> **已移植**：实现、配置、与 1.12.2 的差异与游戏内验证清单见 [dp-system.md](dp-system.md)。
> 本节保留"原版结构 + 移植时确认过的约束"，作为以后维护/改规则时的背景说明。

### 16.1 原版的三层结构

1.12.2 的 DP 不是"一个数值"，而是三层拼起来的：

| 层 | 原版实现 | 关键点 |
|---|---|---|
| **玩家 DP** | `DShieldUtil.getRemainDP(player)`：主手持炽天使时返回 `maxDamage - damage + absorption` | 玩家 DP **就是武器耐久**（+ 吸收值）；扣减由 `ItemSeraphBase#onHit(LivingHurtEvent)` 完成 |
| **怪物 DP（壳）** | `EntityBase#setDPMax` → `setAbsorptionAmount`；`damageEntity` 先扣吸收值、壳未破不掉血；`isEntityInvulnerable` 让非炽天使伤害打不破壳 | `DP_MAX` 属性镜像上限，`DP_LOSS_SYNC = DP_MAX - absorption` 用于同步 |
| **HUD** | `RenderDP` 读 `DP_MAX` / `getRemainDP` 画头顶血条 | 客户端读 `DP_LOSS_SYNC` 属性（原版靠属性同步） |

另外 `DesignPlayerDamageRework` 在"目标是玩家 / 目标 `DP_MAX > 0`"时，把玩家的**普通近战**
替换成 `CombatUtil.attackAsHBR`（按六维公式、按 `type.hitCount` 分段）——它和 DP 属于同一批移植。

### 16.2 移植前的状态（历史）

移植前只有"玩家伤害转武器耐久"（`SeraphDamageAbsorb`）与星癌体的吸收值壳；怪物侧的破壳免疫、
`DP_MAX`/`DP_LOSS_SYNC` 镜像、头顶 DP 条、近战改造都缺。落地后的逐项对照见
[dp-system.md](dp-system.md) §0。

顺带说明：技能文案里的 `对DP+30%` 在原版是按 `getAbsorptionAmount() > 0` 判断的，
对"以武器耐久为 DP 的玩家"永远走无盾分支。移植 DP 后统一改成 `DpService.dp(target) > 0`，
现在带炽天使的玩家也会被算作"有 DP"（见 [dp-system.md](dp-system.md) §2.9）。

### 16.3 移植时确认过的四个约束（已按 §16.4 解决）

1. **`ALLOW_DAMAGE` 是"取消"而不是"置 0"**
   `SeraphDamageAbsorb` 返回 `false` 后，`LivingEntity#damage` 后续的护甲、吸收值、
   受击动画、击退、护甲损耗、死亡判定全部不执行。若 DP 挂在后面（例如走 absorption），
   伤害永远到不了 DP。
2. **时机错位**：`ALLOW_DAMAGE` 在**护甲前**，原版壳/DP 在**护甲后**（`damageEntity` 里
   `applyArmorCalculations` 之后）。两层都保留而不排序，等于同一伤害被扣两次（raw 值给耐久、
   减伤后给 DP）。
3. **`ALLOW_DAMAGE` 无法改 amount**：签名为 `boolean`，没有"扣掉一部分、剩余继续"的通道。
   最终做法：耐久只够吸一部分时，把溢出量<b>排到下一个服务端任务</b>里再 `damage` 一次——
   第二次进入监听器时武器已被置 `seraph_broken`，直接放行，因此不需要额外的防递归标记
   （见 [SeraphDamageAbsorb.java](../src/main/java/com/hbr_mc/event/SeraphDamageAbsorb.java)）。
4. **`DP_LOSS_SYNC` 同步通道被关掉了**：本工程把属性默认设成 `setTracked(false)`，
   若照搬 `RenderDP` 读属性，客户端会恒读 0。最终把 **`DP_MAX` 单独设为 tracked**
   （HUD 只需要"上限"，且它会被同步），当前值由 `DpService.dp()` 在客户端用
   "武器耐久 / absorption"直接算，不依赖 `DP_LOSS_SYNC`。

### 16.4 落地方式（已实施）

按下面顺序实现，具体文件与代码见 [dp-system.md](dp-system.md) §2：

1. 抽 `DpService`：`dpMax` / `dp` / `damageDp` / `isDepleted` / `canBreak`；
   玩家 = 主手炽天使 `maxDamage - damage`（+ absorption），怪物 = absorption；
2. `SeraphDamageAbsorb` 改为"DP 结算的第 0 层"：吸收量决定是否取消伤害，溢出量延迟结算；
3. 不额外 mixin `LivingEntity#damage`——实测"延迟一次 damage"已经能保留受击动画/护甲/击退，
   少一层注入更稳；
4. 破壳规则集中在 `DpService.canBreak`（炽天使持有者 / 本 mod 弹丸 / 虚空）+ `isBroken` 放行；
5. 来源过滤做成开关 `DpConfig.PLAYER_DP_FILTER_ENVIRONMENTAL`（默认关，保持原版行为）；
6. HUD 用 `DpService` 直接算并画四边形，不读 `DP_LOSS_SYNC`；
7. 新增 `SeraphAttackRework`（`AttackEntityCallback`）补上"普通近战走六维公式"。

### 16.5 仍需确认的设计取舍（当前默认值）

- **耐久 + 吸收是否相加**：原版 `getRemainDP` 是相加，当前照抄（`DpService.dp`）；
  想改成二选一，只改这一个方法。
- **破壳反馈**：已补（`SELF_RECOIL` 20t + 玻璃破碎音 + 蓝釉陶瓦粒子）。
- **虚空/摔落是否仍被武器耐久吸收**：原版会，当前默认保留；
  打开 `DpConfig.PLAYER_DP_FILTER_ENVIRONMENTAL` 可改为"只吃战斗伤害"。

## 17. 验证方式

```bash
# 纯静态（不需要启动游戏）
python build/tools/check_no_durability_on_hit.py
python build/tools/check_bar_color.py
python build/tools/check_seraph_teleport.py

# 真机链路自检：启动服务端 → 跑 108 项检查 → 自动关服
$env:HBR_MC_SELFTEST="true"; .\gradlew.bat runServer
```

自检覆盖：物品/抽卡池登记、8 个属性实例、14 条属性修饰符、六维最终数值、耐久与夹断、
强化/突破上限、技能次数换算、伤害公式（含多段）、7 条配方加载、弹丸生成/命中/消失、
DP 壳（上限/免疫/破壳反馈/扣减/损失同步，见 [dp-system.md](dp-system.md) §4）、
BAN_HEAL 与治疗补给箱（见 [ban-heal.md](ban-heal.md) §6.2）、时钟塔结构。
结果全部打进日志（`[自测] OK/FAIL`），并输出一行 `RESULT OK` 或 `RESULT FAILED`。

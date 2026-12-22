# 进度系统移植说明（1.12.2 Forge → 1.21.1 Fabric）

> 这里说的“进度”是 Minecraft 的 advancement（1.12.2 中文译名“进度”）。
> 1.12.2 版共有 3 个进度，全部是代码授予 + `minecraft:impossible` 条件；
> 本工程把它们改成 1.21.1 的数据驱动格式，并保留进服送根进度、炽天使 PvP 触发、完成奖励石英的逻辑。

---

## 1. 1.12.2 的进度

| 进度 | 标题 | 条件 | 父进度 | 图标 |
|---|---|---|---|---|
| `hbr_mc:main/root` | 红烧天堂 / Heaven Burns Red | 玩家进服自动完成 | 无（根） | `hbr_mc:shard_ss` |
| `hbr_mc:main/kulu_baka` | 你脑子有洞是吗！ | 主手持炽天使打中另一名玩家 | root | `hbr_mc:brave_blue` |
| `hbr_mc:main/kula` | 藏！ | 主手持炽天使杀死另一名玩家，且 `ALLOW_SPOILERS` | root | `hbr_mc:brave_blue` |

三个进度的 criteria 都是 `minecraft:impossible`，由代码 `AdvancementUtil.giveAdvancement` 直接完成；
`kulu_baka` / `kula` 都是隐藏的 `goal` 进度，`show_toast`、`announce_to_chat` 为 true。

完成任意进度时，`EventsAdvancements#onAdv` 按 frame 发 `crystal_lottery`：

| frame | 1.12.2 配置 | 默认值 |
|---|---|---|
| task | `CRYSTAL_PER_TASK` | 0 |
| goal | `CRYSTAL_PER_GOAL` | 0 |
| challenge | `CRYSTAL_PER_CHALL` | 6 |

---

## 2. 1.21.1 的实现

### 2.1 数据文件

目录从 `assets/hbr_mc/advancements/` 改为 `data/hbr_mc/advancement/`（1.21 起为单数、且属于 data pack）：

- 📄 [root.json](../src/main/resources/data/hbr_mc/advancement/main/root.json)
- 📄 [kulu_baka.json](../src/main/resources/data/hbr_mc/advancement/main/kulu_baka.json)
- 📄 [kula.json](../src/main/resources/data/hbr_mc/advancement/main/kula.json)

JSON 格式变化：

| 1.12.2 | 1.21.1 |
|---|---|
| `display.icon.item` | `display.icon.id` |
| `background` 指向 `textures/blocks/...` | 指向 `textures/block/...`（1.21 贴图目录是单数） |
| 无 `requirements` / `sends_telemetry_event` | 补上 `requirements` 与 `sends_telemetry_event: false` |
| `criteria.impossible.trigger = minecraft:impossible` | 不变 |

> 根进度最初照原版根节点写了 `show_toast: false` / `announce_to_chat: false`，导致进服虽然完成了进度，
> 但既没有右上角 toast 也没有聊天栏公告；现已改成 `true`。`kulu_baka` / `kula` 一直是 `true`。

### 2.2 代码

| 文件 | 作用 |
|---|---|
| [AdvancementIds.java](../src/main/java/com/hbr_mc/advancement/AdvancementIds.java) | 三个进度 ID 常量（对应 `RegisterAdvancement`） |
| [AdvancementUtil.java](../src/main/java/com/hbr_mc/advancement/AdvancementUtil.java) | `grant` / `has`，对应 1.12.2 `AdvancementUtil` |
| [AdvancementEvents.java](../src/main/java/com/hbr_mc/advancement/AdvancementEvents.java) | 进服、PvP 命中、PvP 击杀三个触发点 |
| [AdvancementRewards.java](../src/main/java/com/hbr_mc/advancement/AdvancementRewards.java) | 按 frame 发石英，对应 `EventsAdvancements#onAdv` |
| [AdvancementConfig.java](../src/main/java/com/hbr_mc/advancement/AdvancementConfig.java) | 石英奖励默认值（运行时值见 `HbrCommonConfig`） |
| [HbrCommonConfig.java](../src/main/java/com/hbr_mc/config/HbrCommonConfig.java) | 通用配置：`ALLOW_SPOILERS` + 三项奖励石英数 + 规则类开关（`STRICT_SHELL` / `PLAYER_DP_FILTER_ENVIRONMENTAL` / `BAN_HEAL`）；文件 + 命令 + Cloth 界面，规则见 [dp-system.md](dp-system.md) §7 |
| [PlayerAdvancementTrackerMixin.java](../src/main/java/com/hbr_mc/mixin/PlayerAdvancementTrackerMixin.java) | 1.21.1 没有 `AdvancementEvent`，挂在 `grantCriterion` 完成时发奖励 |

注册在 [HBR_MC.java](../src/main/java/com/hbr_mc/HBR_MC.java)：

```java
com.hbr_mc.advancement.AdvancementEvents.register();
```

### 2.3 触发点

| 触发 | 1.12.2 | 1.21.1 |
|---|---|---|
| 进服给根进度 | `PlayerLoggedInEvent` | `ServerPlayerEvents.JOIN`，延后一 tick 授予（等客户端完成初始进度同步，toast 才会显示） |
| 炽天使命中玩家 | `LivingHurtEvent` | `ServerLivingEntityEvents.ALLOW_DAMAGE`（伤害结算前，DP 吸收也能触发） |
| 炽天使击杀玩家 | `LivingDeathEvent` | `ServerLivingEntityEvents.AFTER_DEATH` |
| 进度完成发奖 | `AdvancementEvent` | `PlayerAdvancementTracker#grantCriterion` 的 Mixin |

### 2.4 奖励

- 物品：`hbr_mc:crystal_lottery`（1.12.2 的 `GEM_LOTTERY`）；
- 数量：按 `HbrCommonConfig` 的 `crystalPerTask / crystalPerGoal / crystalPerChallenge`
  （默认值来自 `AdvancementConfig`，运行时可改，见 §4）；
- 提示：`hbr_mc.msg.bonus_for_advancements`（“获得了%s免费石英” / “Obtained %s crystal(s)”）。

默认值完全照 1.12.2：task=0、goal=0、challenge=6，所以本 mod 的 3 个进度默认**不会**发石英，
只有挑战型进度（含原版挑战）才发 6 个；在配置界面或 `/hbr_mc rewards` 里可以改。

---

## 3. 验证记录

无头服务端（`gradlew runServer`）实测：

```
ADVTEST loaded root=true kulu=true kula=true
ADVTEST reward crystals=6 expected=6
```

- 三个进度 JSON 都能被 `ServerAdvancementLoader` 加载（否则会是 `false`，或启动时报解析错误）；
- 奖励函数给挑战进度发了 6 个 `crystal_lottery`，与配置一致；
- `compileJava` 通过。

> 如果玩家**已经**完成过根进度，改 `show_toast` 不会补发提示；需要新世界/新玩家，或先执行
> `/advancement revoke @s only hbr_mc:main/root` 再重新进服测试。

**未验证的部分**：无头环境里用 `FakePlayer` 调用 `grantCriterion` 始终返回 false（假人没有完整的
PlayerManager/network 状态），所以“进服自动给根进度 / PvP 触发”需要真实客户端连接才能实测。
代码用的是原版 `/advancement grant` 同款 API，正常玩家进服后由 `JOIN` 回调授予。

游戏内手动验证：

```
/advancement grant @s only hbr_mc:main/root
/advancement grant @s only hbr_mc:main/kulu_baka
/advancement grant @s only hbr_mc:main/kula
```

- 根进度进服应自动完成：
- 两人 PvP，攻击方主手持任意炽天使，命中即给被攻击方 `kulu_baka`；
- 把 `ALLOW_SPOILERS` 打开后（配置界面 / `/hbr_mc spoilers true`），击杀被攻击方给 `kula`。

---

## 4. 配置：剧透与奖励

原版是 Forge 配置文件里的四个可调项：`ALLOW_SPOILERS` 与 `CRYSTAL_PER_TASK / GOAL / CHALL`。
1.21.1 全部改成运行时可改：

| 配置 | 默认 | Cloth 界面分类与名称 | 服务端命令 | `common.json` 键 |
|---|---|---|---|---|
| 剧透内容 | `false` | **规则** → 允许剧透内容 | `/hbr_mc spoilers [true\|false]` | `allowSpoilers` |
| 普通进度奖励石英 | `0` | **进度** → 石英奖励：普通进度（task） | `/hbr_mc rewards task [count]` | `crystalPerTask` |
| 目标进度奖励石英 | `0` | **进度** → 石英奖励：目标进度（goal） | `/hbr_mc rewards goal [count]` | `crystalPerGoal` |
| 挑战进度奖励石英 | `6` | **进度** → 石英奖励：挑战进度（challenge） | `/hbr_mc rewards challenge [count]` | `crystalPerChallenge` |

- 界面入口：默认按键 `K`，或 `/hbrconfig`、`/dpconfig`（`/dpconfig` 为旧名）；
- 奖励数量范围 0 ~ 999（`HbrCommonConfig.MAX_CRYSTAL_REWARD`），手改 JSON 也会被夹断；
- 单人游戏里客户端和服务端共用 `config/hbr_mc/common.json`，界面里保存后立即生效；
- 专用服务器以服务器上的 `common.json` 为准，用 `/hbr_mc` 命令在线切换；
- 定义在 [HbrCommonConfig.java](../src/main/java/com/hbr_mc/config/HbrCommonConfig.java)，
  `AdvancementEvents#afterDeath` 与 `AdvancementRewards#onCompleted` 每次实时读取，不需要重启。
- `allowSpoilers` 还会控制普通史莱姆死亡 10% 掉落花环（`LeafCircletEvents`）以及剧透物品提示框去混淆
  （`ItemDescTooltips.registerSpoilerFilter`），因此已归入 Cloth 界面的 **规则** 分类。
- 同一份 `common.json` 还存放规则类开关（`strictShell` / `playerDpFilterEnvironmental` / `banHeal`），
  见 [dp-system.md](dp-system.md) §7 与 [ban-heal.md](ban-heal.md)；本节只涉及其中的剧透与三项奖励字段。

---

## 5. 差异 / TODO

| 项 | 1.12.2 | 当前 1.21.1 |
|---|---|---|
| 进度定义 | JSON + 代码授予 | JSON 数据驱动，条件仍是 `impossible` + 代码授予 |
| 完成事件 | Forge `AdvancementEvent` | Mixin 到 `PlayerAdvancementTracker#grantCriterion` |
| 奖励配置 | Forge config 文件 | ✅ 运行时配置（Cloth 界面 / `/hbr_mc rewards` / `common.json`，默认 0/0/6） |
| 剧透内容 | `ALLOW_SPOILERS` 默认 false | ✅ 运行时配置（Cloth 界面 → 规则 / `/hbr_mc spoilers` / `common.json`） |
| 进度树背景 | `textures/blocks/cancer_carpet.png` | `textures/block/cancer_carpet.png` |
| 测试 | — | 真实玩家触发尚未实测（见上） |

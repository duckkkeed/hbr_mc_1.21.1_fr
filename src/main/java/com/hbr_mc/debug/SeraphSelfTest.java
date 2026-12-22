package com.hbr_mc.debug;

import com.hbr_mc.HBR_MC;
import com.hbr_mc.advancement.AdvancementConfig;
import com.mojang.authlib.GameProfile;
import com.hbr_mc.attribute.ModAttributes;
import com.hbr_mc.block.ModBlocks;
import com.hbr_mc.combat.CombatConfig;
import com.hbr_mc.combat.CombatUtil;
import com.hbr_mc.combat.DpConfig;
import com.hbr_mc.config.HbrCommonConfig;
import com.hbr_mc.combat.DpService;
import com.hbr_mc.entity.EntityCancer;
import com.hbr_mc.entity.EntityNabiSlime;
import com.hbr_mc.entity.EntitySmallHopper;
import com.hbr_mc.entity.ModEntities;
import com.hbr_mc.entity.projectile.EntityHBRProjectile;
import com.hbr_mc.event.BanHeal;
import com.hbr_mc.event.LeafCircletEvents;
import com.hbr_mc.item.AccurateSpawnerItem;
import com.hbr_mc.item.ISpoiler;
import com.hbr_mc.item.LotteryItem;
import com.hbr_mc.item.ModItems;
import com.hbr_mc.item.seraph.EnumBoostType;
import com.hbr_mc.item.seraph.EnumSeraphClass;
import com.hbr_mc.item.seraph.EnumSeraphRarity;
import com.hbr_mc.item.seraph.ItemSeraphBase;
import com.hbr_mc.item.seraph.SeraphAttrData;
import com.hbr_mc.item.seraph.SeraphBoostUnit;
import com.hbr_mc.item.seraph.SeraphUtil;
import com.hbr_mc.potion.EffectUtil;
import com.hbr_mc.potion.ModPotion;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.AttributeModifiersComponent;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.SpawnLocationTypes;
import net.minecraft.entity.SpawnRestriction;
import net.minecraft.entity.attribute.EntityAttribute;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.player.ItemCooldownManager;
import net.minecraft.item.Equipment;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.item.Items;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.loot.LootTable;
import net.minecraft.network.packet.c2s.common.SyncedClientOptions;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.EntityTypeTags;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerItemCooldownManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.structure.StructurePlacementData;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;
import net.minecraft.world.biome.SpawnSettings;
import net.minecraft.world.gen.structure.Structure;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 开发期自检：用一条命令验证"属性 / 成长 / 技能 / 伤害 / 配方 / 弹丸"整条链路是否真的通。
 *
 * <h2>用法</h2>
 * <pre>
 * Windows:  $env:HBR_MC_SELFTEST="true"; .\gradlew.bat runServer
 * Linux:    HBR_MC_SELFTEST=true ./gradlew runServer
 * </pre>
 * 服务端启动完成后会自动跑一遍检查、把结果打进日志，然后<b>自动关服</b>，
 * 所以不需要手动输入 {@code stop}，也不会留下需要清理的"卡住的服务端"。
 *
 * <p>没有设置环境变量时本类什么都不做（不注册事件、不产生任何运行时开销）。
 *
 * <h2>为什么需要它</h2>
 * 属性在 1.21.1 是"注册表对象 + 物品堆组件"两层结构，任何一层接错都只在特定时机才炸
 * （例如"组件写对了但实体上没有这个属性"）。这些检查把整条链路在无界面环境里跑一遍：
 * <ol>
 *   <li>实体身上确实存在 8 个自定义属性（验证 {@code AttributeContainerMixin}）；</li>
 *   <li>炽天使物品的 {@code ATTRIBUTE_MODIFIERS} 组件条目数与数值正确（验证 {@code SeraphAttributes}）；</li>
 *   <li>把组件修饰符套到实体上后，最终属性值 = 固定值 × (1 + 百分比)（验证整套属性换算）；</li>
 *   <li>等级 / 强化 / 突破 / 耐久的夹断与组件联动；</li>
 *   <li>技能次数与已用次数的换算；</li>
 *   <li>伤害公式真的能扣血（且多段伤害不吃无敌帧）；</li>
 *   <li>7 条炽天使配方都被数据包加载；</li>
 *   <li>弹丸实体能生成、推进、命中并消失。</li>
 * </ol>
 */
public final class SeraphSelfTest {

    /** 环境变量名：设为 {@code true} 时启用自检。 */
    private static final String ENV_FLAG = "HBR_MC_SELFTEST";

    private static final List<String> FAILURES = new ArrayList<>();
    private static int checks = 0;
    /** 测试区域只在第一次计算时打一条日志，避免每次取坐标都刷屏。 */
    private static boolean areaLogged = false;

    private SeraphSelfTest() {
    }

    /** 在 {@code HBR_MC#onInitialize} 里调用一次。 */
    public static void register() {
        if (!"true".equalsIgnoreCase(System.getenv(ENV_FLAG))) {
            return;
        }
        HBR_MC.LOGGER.info("[自测] 检测到 {}，服务端启动后将执行 Seraph 自检", ENV_FLAG);
        ServerLifecycleEvents.SERVER_STARTED.register(SeraphSelfTest::run);
    }

    private static void run(MinecraftServer server) {
        HBR_MC.LOGGER.info("[自测] ===== Seraph 自检开始 =====");
        try {
            checkRegistry();
            checkAttributesOnEntity(server);
            checkItemAttributes(server);
            checkGrowth(server);
            checkSkills();
            checkSkillUpgrade();
            checkCommonConfig(server);
            checkDamage(server);
            checkRecipes(server);
            checkProjectile(server);
            checkDp(server);
            checkCancerSixAttr(server);
            checkCancerDrop(server);
            checkCancerSpawns(server);
            checkRealSpawner(server);
            checkCancerAttack(server);
            checkBanHeal(server);
            checkHealStash(server);
            checkClockTower(server);
            checkLeafCirclet(server);
            checkAccurateSpawner(server);
            checkEnergyOre(server);
        } catch (Throwable t) {
            FAILURES.add("自检过程抛异常: " + t);
            HBR_MC.LOGGER.error("[自测] 自检过程抛异常", t);
        } finally {
            HBR_MC.LOGGER.info("[自测] ===== 结束：{} 项检查，{} 项失败 =====", checks, FAILURES.size());
            for (String failure : FAILURES) {
                HBR_MC.LOGGER.error("[自测] FAIL: {}", failure);
            }
            if (FAILURES.isEmpty()) {
                HBR_MC.LOGGER.info("[自测] RESULT OK: Seraph 属性/成长/技能/伤害/配方/弹丸 链路全部通过");
            } else {
                HBR_MC.LOGGER.error("[自测] RESULT FAILED");
            }
            server.stop(false);
        }
    }

    // ------------------------------------------------------------- 各项检查 --

    private static void checkRegistry() {
        int size = ItemSeraphBase.registeredItems().size();
        check("已登记炽天使物品 = 21（实际 " + size + "）", size == 21);
        check("抽卡池 A=" + LotteryItem.aPoolSize() + " SS=" + LotteryItem.ssPoolSize(),
                LotteryItem.aPoolSize() > 0 && LotteryItem.ssPoolSize() > 0);

        // 刷怪蛋：5 个星癌体变体都能从刷怪蛋反查到实体类型
        Item[] eggs = {
                ModItems.C_SLASHER_SPAWN_EGG, ModItems.C_CREST_HOPPER_SPAWN_EGG,
                ModItems.C_SMALL_HOPPER_SPAWN_EGG, ModItems.C_DOLL_SPAWN_EGG,
                ModItems.C_MARIONETTE_SPAWN_EGG};
        int eggCount = 0;
        for (Item egg : eggs) {
            if (egg instanceof SpawnEggItem) {
                eggCount++;
            }
        }
        check("刷怪蛋 5/5 已注册为 SpawnEggItem（实际 " + eggCount + "）", eggCount == 5);
        check("刷怪蛋能反查到实体类型",
                SpawnEggItem.forEntity(ModEntities.C_SLASHER) == ModItems.C_SLASHER_SPAWN_EGG
                        && SpawnEggItem.forEntity(ModEntities.C_CREST_HOPPER) == ModItems.C_CREST_HOPPER_SPAWN_EGG
                        && SpawnEggItem.forEntity(ModEntities.C_SMALL_HOPPER) == ModItems.C_SMALL_HOPPER_SPAWN_EGG
                        && SpawnEggItem.forEntity(ModEntities.C_DOLL) == ModItems.C_DOLL_SPAWN_EGG
                        && SpawnEggItem.forEntity(ModEntities.C_MARIONETTE) == ModItems.C_MARIONETTE_SPAWN_EGG);
    }

    /** 验证 mixin：任意生物身上都能取到 8 个自定义属性实例。 */
    private static void checkAttributesOnEntity(MinecraftServer server) {
        ZombieEntity zombie = spawnZombie(server, testPos(server, 0.0D));
        int found = 0;
        for (RegistryEntry<EntityAttribute> attribute : ModAttributes.all()) {
            if (zombie.getAttributeInstance(attribute) != null) {
                found++;
            }
        }
        check("生物身上存在 " + found + "/8 个自定义属性", found == 8);
        zombie.discard();
    }

    /** 验证物品组件：条目数、以及"固定值 × (1 + 百分比)"的最终属性。 */
    private static void checkItemAttributes(MinecraftServer server) {
        ItemStack stack = new ItemStack(ModItems.BRAVE_BLUE);
        SeraphUtil.setLevel(stack, 10);
        SeraphUtil.setBoost(stack, 18);
        SeraphUtil.setBreakThrough(stack, 5);

        AttributeModifiersComponent component = stack.get(DataComponentTypes.ATTRIBUTE_MODIFIERS);
        check("ATTRIBUTE_MODIFIERS 组件存在", component != null);
        if (component == null) {
            return;
        }
        // 2 条（攻击力/攻速）+ 6 属性 × 2 条（固定值/百分比）
        check("属性修饰符条目数 = 14（实际 " + component.modifiers().size() + "）",
                component.modifiers().size() == 14);
        check("属性行不在原版提示框里显示", !component.showInTooltip());

        ZombieEntity zombie = spawnZombie(server, testPos(server, 0.0D));
        stack.applyAttributeModifiers(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            var instance = zombie.getAttributeInstance(attribute);
            if (instance != null) {
                instance.addTemporaryModifier(modifier);
            }
        });

        for (RegistryEntry<EntityAttribute> attribute : ModAttributes.SIX) {
            double expectedFixed = expectedFixed(stack, attribute);
            double expectedPercent = expectedPercent(stack, attribute);
            double expected = expectedFixed * (1.0D + expectedPercent);
            double actual = ModAttributes.get(zombie, attribute);
            check("属性 " + shortName(attribute) + " 期望 " + round(expected) + " 实际 " + round(actual),
                    Math.abs(expected - actual) < 1.0E-4D);
        }
        zombie.discard();
    }

    private static void checkGrowth(MinecraftServer server) {
        ItemStack stack = new ItemStack(ModItems.BRAVE_BLUE);
        SeraphUtil.setLevel(stack, 10);
        int expectedMax = ((ItemSeraphBase) ModItems.BRAVE_BLUE).maxDamageForLevel(10);
        check("耐久上限随等级写入（" + stack.getMaxDamage() + " == " + expectedMax + "）",
                stack.getMaxDamage() == expectedMax);

        // 强化上限夹断
        SeraphUtil.setBoost(stack, 999);
        check("强化夹到上限 18（实际 " + SeraphUtil.getBoost(stack) + "）", SeraphUtil.getBoost(stack) == 18);
        // 突破上限夹断
        SeraphUtil.setBreakThrough(stack, 999);
        check("突破夹到上限 20（实际 " + SeraphUtil.getBreakThrough(stack) + "）",
                SeraphUtil.getBreakThrough(stack) == 20);

        // 耐久夹断 + 损坏标记 + 修复
        ItemStack durability = new ItemStack(ModItems.BRAVE_BLUE);
        SeraphUtil.setLevel(durability, 1);
        int max = durability.getMaxDamage();
        ItemSeraphBase.damageDurability(durability, max);
        check("耐久到上限不判定损坏", !ItemSeraphBase.isBroken(durability));
        ItemSeraphBase.damageDurability(durability, 1);
        check("再超 1 点判定损坏且耐久夹在上限",
                ItemSeraphBase.isBroken(durability) && durability.getDamage() == max);
        ItemSeraphBase.repairFully(durability);
        check("完全修复后标记清除", !ItemSeraphBase.isBroken(durability) && durability.getDamage() == 0);
    }

    private static void checkSkills() {
        ItemStack stack = new ItemStack(ModItems.BRAVE_BLUE_SS);
        SeraphUtil.setSkillLevel(stack, 0, 3);
        SeraphUtil.setSkillLevel(stack, 1, 2);
        ItemSeraphBase seraph = (ItemSeraphBase) stack.getItem();

        // 槽 0：5 + clamp(3-1,0,5) = 7；槽 1：2 + clamp(2-1,0,2) = 3
        check("修复槽次数 = 7（实际 " + seraph.getSkillLimit(stack, 0) + "）", seraph.getSkillLimit(stack, 0) == 7);
        check("终极槽次数 = 3（实际 " + seraph.getSkillLimit(stack, 1) + "）", seraph.getSkillLimit(stack, 1) == 3);

        seraph.skillUseMark(stack, 0);
        seraph.skillUseMark(stack, 0);
        check("用掉 2 次后剩余 = 5（实际 " + seraph.getSkillLeft(stack, 0) + "）",
                seraph.getSkillLeft(stack, 0) == 5);
        SeraphUtil.resetSkillUsage(stack);
        check("次数清零后剩余 = 7（实际 " + seraph.getSkillLeft(stack, 0) + "）",
                seraph.getSkillLeft(stack, 0) == 7);

        // 无技能配置的槽位：-1 表示不可用
        ItemStack plain = new ItemStack(ModItems.RAPID_FIRE_S);
        ItemSeraphBase plainSeraph = (ItemSeraphBase) plain.getItem();
        check("未配置次数的槽位不可施放（limit=" + plainSeraph.getSkillLimit(plain, 0) + "）",
                !plainSeraph.canUseSkill(plain, 0));
        check("S 级可显示 2 个技能槽（实际 " + plainSeraph.getMaxSkillSlot(plain) + "）",
                plainSeraph.getMaxSkillSlot(plain) == 2);
    }

    /**
     * 击杀触发的技能升级（对应 1.12.2 {@code EntityCancer#dropLoot} 里的 1% 分支）：
     * 概率门槛、随机槽位、A 级单槽、10 级封顶、非炽天使物品不受影响。
     */
    private static void checkSkillUpgrade() {
        Random random = Random.create(20240101L);

        // 概率 0：一次都不该命中
        ItemStack zero = new ItemStack(ModItems.BRAVE_BLUE_SS);
        boolean hit = false;
        for (int i = 0; i < 200; i++) {
            hit |= EntityCancer.trySkillLevelUp(zero, random, 0.0F);
        }
        check("概率 0 时技能不升级", !hit
                && SeraphUtil.getSkillLevel(zero, 0) == 1 && SeraphUtil.getSkillLevel(zero, 1) == 1);

        // 概率 1：每次命中，SS 的两个槽位随机升级
        ItemStack always = new ItemStack(ModItems.BRAVE_BLUE_SS);
        int hits = 0;
        for (int i = 0; i < 10; i++) {
            if (EntityCancer.trySkillLevelUp(always, random, 1.0F)) {
                hits++;
            }
        }
        int sum = SeraphUtil.getSkillLevel(always, 0) + SeraphUtil.getSkillLevel(always, 1);
        check("概率 1 时每次命中（实际 " + hits + "/10）", hits == 10);
        check("SS 升级落在 0/1 两个槽（等级和 = " + sum + "，应为 12）", sum == 12);
        check("等级提升后可用次数同步（槽 0 limit="
                + ((ItemSeraphBase) always.getItem()).getSkillLimit(always, 0) + "）",
                ((ItemSeraphBase) always.getItem()).getSkillLimit(always, 0)
                        > 5 + 0);  // 1 级时 5 次
        check("升级不消耗技能次数", SeraphUtil.getSkillUsage(always, 0) == 0
                && SeraphUtil.getSkillUsage(always, 1) == 0);

        // A 级只有槽 0：狂刷也不会动槽 1，且封顶 10
        ItemStack a = new ItemStack(ModItems.BRAVE_BLUE);
        for (int i = 0; i < 30; i++) {
            EntityCancer.trySkillLevelUp(a, random, 1.0F);
        }
        check("A 级只升槽 0（槽 0 = " + SeraphUtil.getSkillLevel(a, 0)
                + "，槽 1 = " + SeraphUtil.getSkillLevel(a, 1) + "）",
                SeraphUtil.getSkillLevel(a, 0) == SeraphUtil.SKILL_LEVEL_MAX
                        && SeraphUtil.getSkillLevel(a, 1) == 1);
        check("技能等级封顶 10", SeraphUtil.getSkillLevel(a, 0) == 10);

        // 非炽天使物品：即使命中概率也不升级
        check("非炽天使物品不会升级",
                !EntityCancer.trySkillLevelUp(new ItemStack(Items.STONE), random, 1.0F));

        // 真实 1% 概率的量级（固定种子，结果可复现）
        ItemStack many = new ItemStack(ModItems.BRAVE_BLUE_SS);
        int successes = 0;
        for (int i = 0; i < 10000; i++) {
            if (EntityCancer.trySkillLevelUp(many, random, CombatConfig.SKILL_UP_CHANCE)) {
                successes++;
            }
        }
        check("1% 概率量级正确（10000 次命中 " + successes + " 次，预期约 100）",
                successes > 50 && successes < 150);
    }

    /**
     * 通用配置：ALLOW_SPOILERS / STRICT_SHELL / PLAYER_DP_FILTER_ENVIRONMENTAL / BAN_HEAL
     * 与三项进度奖励石英数。
     * 验证默认常量、命令修改、文件往返（最后恢复原值）。
     */
    private static void checkCommonConfig(MinecraftServer server) {
        boolean spoilers = HbrCommonConfig.allowSpoilers();
        boolean strict = HbrCommonConfig.strictShell();
        boolean filter = HbrCommonConfig.playerDpFilterEnvironmental();
        boolean banHeal = HbrCommonConfig.banHeal();
        int task = HbrCommonConfig.crystalPerTask();
        int goal = HbrCommonConfig.crystalPerGoal();
        int challenge = HbrCommonConfig.crystalPerChallenge();
        try {
            check("DpConfig 默认值保持：严格壳 = true", DpConfig.STRICT_SHELL);
            check("DpConfig 默认值保持：环境伤害过滤 = false", !DpConfig.PLAYER_DP_FILTER_ENVIRONMENTAL);
            check("BanHeal 默认值保持：BAN_HEAL = true", BanHeal.DEFAULT_BAN_HEAL);
            check("AdvancementConfig 默认值保持：0 / 0 / 6",
                    AdvancementConfig.CRYSTAL_PER_TASK == 0
                            && AdvancementConfig.CRYSTAL_PER_GOAL == 0
                            && AdvancementConfig.CRYSTAL_PER_CHALLENGE == 6);

            server.getCommandManager().executeWithPrefix(server.getCommandSource(), "hbr_mc spoilers true");
            server.getCommandManager().executeWithPrefix(server.getCommandSource(), "hbr_mc strict_shell false");
            server.getCommandManager().executeWithPrefix(server.getCommandSource(), "hbr_mc env_filter true");
            server.getCommandManager().executeWithPrefix(server.getCommandSource(), "hbr_mc ban_heal false");
            check("四项规则命令生效",
                    HbrCommonConfig.allowSpoilers()
                            && !HbrCommonConfig.strictShell()
                            && HbrCommonConfig.playerDpFilterEnvironmental()
                            && !HbrCommonConfig.banHeal());

            server.getCommandManager().executeWithPrefix(server.getCommandSource(), "hbr_mc rewards task 2");
            server.getCommandManager().executeWithPrefix(server.getCommandSource(), "hbr_mc rewards goal 3");
            server.getCommandManager().executeWithPrefix(server.getCommandSource(), "hbr_mc rewards challenge 4");
            check("进度奖励命令生效（2 / 3 / 4）",
                    HbrCommonConfig.crystalPerTask() == 2
                            && HbrCommonConfig.crystalPerGoal() == 3
                            && HbrCommonConfig.crystalPerChallenge() == 4);

            HbrCommonConfig.load();
            check("四项规则 + 三项奖励都能从 common.json 重新加载",
                    HbrCommonConfig.allowSpoilers()
                            && !HbrCommonConfig.strictShell()
                            && HbrCommonConfig.playerDpFilterEnvironmental()
                            && !HbrCommonConfig.banHeal()
                            && HbrCommonConfig.crystalPerTask() == 2
                            && HbrCommonConfig.crystalPerGoal() == 3
                            && HbrCommonConfig.crystalPerChallenge() == 4);
        } finally {
            HbrCommonConfig.setAllowSpoilers(spoilers);
            HbrCommonConfig.setStrictShell(strict);
            HbrCommonConfig.setPlayerDpFilterEnvironmental(filter);
            HbrCommonConfig.setBanHeal(banHeal);
            HbrCommonConfig.setCrystalPerTask(task);
            HbrCommonConfig.setCrystalPerGoal(goal);
            HbrCommonConfig.setCrystalPerChallenge(challenge);
            HbrCommonConfig.save();
        }
    }

    private static void checkDamage(MinecraftServer server) {
        ZombieEntity attacker = spawnZombie(server, testPos(server, 0.0D));
        ZombieEntity target = spawnZombie(server, testPos(server, 2.0D));

        attacker.getAttributeInstance(ModAttributes.STR).setBaseValue(500);
        attacker.getAttributeInstance(ModAttributes.DEX).setBaseValue(500);
        attacker.getAttributeInstance(ModAttributes.LUC).setBaseValue(0);
        target.getAttributeInstance(ModAttributes.MEN).setBaseValue(100);
        target.getAttributeInstance(ModAttributes.END).setBaseValue(100);
        target.getAttributeInstance(net.minecraft.entity.attribute.EntityAttributes.GENERIC_MAX_HEALTH)
                .setBaseValue(1000);
        target.setHealth(1000);

        float before = target.getHealth();
        CombatUtil.attackAsHBR(attacker, target, CombatUtil.EnumAttrType.STR_FOCUS, CombatUtil.EnumDefType.END,
                100.0F, 120.0F);
        float after = target.getHealth();
        check("伤害结算扣血（" + round(before) + " -> " + round(after) + "）", after < before);

        // 多段：连续两次都应生效（原版会把无敌帧清零）
        float afterFirst = after;
        CombatUtil.attackAsHBR(attacker, target, CombatUtil.EnumAttrType.STR_FOCUS, CombatUtil.EnumDefType.END,
                100.0F, 120.0F);
        check("第二段仍然生效（" + round(afterFirst) + " -> " + round(target.getHealth()) + "）",
                target.getHealth() < afterFirst);

        attacker.discard();
        target.discard();
    }

    private static void checkRecipes(MinecraftServer server) {
        String[] ids = {"seraph_xp_book", "seraph_boost_shell", "seraph_boost_material",
                "seraph_breakthrough_same", "seraph_breakthrough_shard", "seraph_rank_up", "seraph_decomp"};
        int loaded = 0;
        for (String id : ids) {
            if (server.getRecipeManager().get(HBR_MC.id(id)).isPresent()) {
                loaded++;
            }
        }
        check("炽天使配方 " + loaded + "/7 已加载", loaded == ids.length);
    }

    private static void checkProjectile(MinecraftServer server) {
        ServerWorld world = server.getOverworld();
        // 用统一的安全高度与出生点附近的位置放测试实体：写死 y 或只取一列地表都可能落在
        // 山体里，弹丸第一 tick 就会被"撞方块"判定吃掉（自测里踩过两次）。
        double groundY = safeY(server);
        double baseX = baseX(server);
        double baseZ = baseZ(server);
        ZombieEntity shooter = spawnZombie(server, new Vec3d(baseX, groundY, baseZ));
        ZombieEntity target = spawnZombie(server, new Vec3d(baseX + 3.0D, groundY, baseZ));

        EntityHBRProjectile bullet = ModEntities.HBR_PROJECTILE.create(world);
        check("弹丸实体可创建", bullet != null);
        if (bullet == null) {
            shooter.discard();
            target.discard();
            return;
        }
        bullet.refreshPositionAndAngles(baseX, groundY + 1.0, baseZ, 0.0F, 0.0F);
        bullet.setVelocity(new Vec3d(1.0, 0.0, 0.0));
        bullet.minPotency = 20.0F;
        bullet.cap = 150.0F;
        bullet.shooter = shooter;
        world.spawnEntity(bullet);

        float healthBefore = target.getHealth();
        for (int i = 0; i < 40 && !bullet.isRemoved(); i++) {
            bullet.tick();
        }
        check("弹丸在 40 tick 内消失", bullet.isRemoved());
        check("弹丸命中目标并造成伤害（" + round(healthBefore) + " -> " + round(target.getHealth()) + "）",
                target.getHealth() < healthBefore);
        shooter.discard();
        target.discard();
    }

    /**
     * DP 系统：星癌体的壳（吸收值 = DP）、破壳规则、破壳反馈、DP 服务扣减与损失同步。
     *
     * <p>玩家侧的"武器耐久当 DP"走 {@code SeraphDamageAbsorb}，需要真实玩家才能触发，
     * 无头服务端测不了（进游戏后用 {@code /seraph} 或挨打即可验证）。
     */
    private static void checkDp(MinecraftServer server) {
        ServerWorld world = server.getOverworld();
        EntitySmallHopper cancer = ModEntities.C_SMALL_HOPPER.create(world);
        check("星癌体实体可创建", cancer != null);
        if (cancer == null) {
            return;
        }
        Vec3d pos = testPos(server, 6.0D);
        cancer.refreshPositionAndAngles(pos.x, pos.y, pos.z, 0.0F, 0.0F);
        world.spawnEntity(cancer);
        cancer.initialize(world, world.getLocalDifficulty(cancer.getBlockPos()),
                net.minecraft.entity.SpawnReason.COMMAND, null);

        check("壳 = DP，上限 20（实际 " + DpService.dpMax(cancer) + "）", DpService.dpMax(cancer) == 20.0F);
        check("壳 = DP，当前 20（实际 " + DpService.dp(cancer) + "）", DpService.dp(cancer) == 20.0F);

        ZombieEntity mob = spawnZombie(server, testPos(server, 8.0D));
        check("普通来源不能破壳", !DpService.canBreak(cancer.getDamageSources().mobAttack(mob)));
        check("虚空伤害可以破壳", DpService.canBreak(cancer.getDamageSources().outOfWorld()));

        boolean immune = cancer.isInvulnerableTo(cancer.getDamageSources().mobAttack(mob));
        check("壳未破时免疫普通来源", immune);

        float healthBefore = cancer.getHealth();
        boolean damaged = cancer.damage(cancer.getDamageSources().mobAttack(mob), 5.0F);
        check("普通来源被完全挡下（不扣壳不扣血）",
                !damaged && cancer.getHealth() == healthBefore && cancer.getAbsorptionAmount() == 20.0F);

        boolean broken = cancer.damage(cancer.getDamageSources().outOfWorld(), 25.0F);
        check("可破壳来源打穿壳（吸收归零）", broken && cancer.getAbsorptionAmount() == 0.0F);
        check("破壳后获得反作用力", EffectUtil.level(cancer, ModPotion.SELF_RECOIL) > 0);

        // DP 服务：扣减、剩余、损失同步
        cancer.setDpMax(20.0F);
        float absorbed = DpService.damageDp(cancer, 7.0F);
        check("damageDp 吸收 7（实际 " + absorbed + "）", Math.abs(absorbed - 7.0F) < 1.0E-4F);
        check("扣减后 DP = 13（实际 " + DpService.dp(cancer) + "）", Math.abs(DpService.dp(cancer) - 13.0F) < 1.0E-4F);
        check("DP_LOSS_SYNC = 7（实际 " + ModAttributes.get(cancer, ModAttributes.DP_LOSS_SYNC) + "）",
                Math.abs(ModAttributes.get(cancer, ModAttributes.DP_LOSS_SYNC) - 7.0D) < 1.0E-4D);

        // 壳破之后的普通伤害可以正常掉血（先把壳清掉、并清掉受击无敌帧）
        cancer.setDpMax(0.0F);
        cancer.timeUntilRegen = 0;
        float hpAfterBreak = cancer.getHealth();
        boolean hitAfterBreak = cancer.damage(cancer.getDamageSources().mobAttack(mob), 3.0F);
        check("壳破后普通伤害正常结算", hitAfterBreak && cancer.getHealth() < hpAfterBreak);

        mob.discard();
        cancer.discard();
    }

    /**
     * 验证星癌体六维（1.12.2 的 {@code set6Attr}）：五个变体的六项都等于各自的值。
     *
     * <p>同时验证 {@code AttributeContainerMixin} 没有把默认容器里的基值盖成 0
     * （mixin 会跳过 fallback 里已有的属性）。
     */
    private static void checkCancerSixAttr(MinecraftServer server) {
        checkCancerSix(server, "c_slasher", ModEntities.C_SLASHER, 50.0D);
        checkCancerSix(server, "c_crest_hopper", ModEntities.C_CREST_HOPPER, 40.0D);
        checkCancerSix(server, "c_small_hopper", ModEntities.C_SMALL_HOPPER, 20.0D);
        checkCancerSix(server, "c_doll", ModEntities.C_DOLL, 10.0D);
        checkCancerSix(server, "c_marionette", ModEntities.C_MARIONETTE, 3.0D);
    }

    private static void checkCancerSix(MinecraftServer server, String name,
                                       EntityType<? extends EntityCancer> type, double expected) {
        EntityCancer cancer = type.create(server.getOverworld());
        if (cancer == null) {
            check(name + " 六维：实体可创建", false);
            return;
        }
        StringBuilder actual = new StringBuilder();
        boolean ok = true;
        for (RegistryEntry<EntityAttribute> attribute : ModAttributes.SIX) {
            double value = ModAttributes.get(cancer, attribute);
            ok &= Math.abs(value - expected) < 1.0E-4D;
            if (actual.length() > 0) {
                actual.append(' ');
            }
            actual.append(shortName(attribute)).append('=').append(Math.round(value));
        }
        check(name + " 六维全为 " + (int) expected + "（实际 " + actual + "）", ok);
        cancer.discard();
    }

    /**
     * 验证"掉落按 STR 生成"这条链路：STR=250 时癌壳应至少 2 个（原版 {@code advancedDrop}：整数部分必掉）。
     *
     * <p>顺带验证 {@code EntityCancer#getLootTableId()} 覆写成 {@code minecraft:empty} 后
     * 不会走数据包战利品表、也不会崩。
     */
    private static void checkCancerDrop(MinecraftServer server) {
        ServerWorld world = server.getOverworld();
        Vec3d pos = testPos(server, 10.0D);
        Box area = Box.of(pos, 8.0D, 8.0D, 8.0D);

        // 清掉测试区里残留的掉落物，避免"新掉落合并进旧堆"导致计数偏小
        for (ItemEntity item : world.getEntitiesByClass(ItemEntity.class, area, item -> true)) {
            item.discard();
        }

        EntityCancer cancer = ModEntities.C_SLASHER.create(world);
        if (cancer == null) {
            check("星癌体掉落：实体可创建", false);
            return;
        }
        cancer.refreshPositionAndAngles(pos.x, pos.y, pos.z, 0.0F, 0.0F);
        world.spawnEntity(cancer);
        cancer.initialize(world, world.getLocalDifficulty(cancer.getBlockPos()),
                net.minecraft.entity.SpawnReason.COMMAND, null);
        var str = cancer.getAttributeInstance(ModAttributes.STR);
        if (str == null) {
            check("星癌体掉落：STR 属性实例存在", false);
            cancer.discard();
            return;
        }
        str.setBaseValue(250.0D);

        // 实际 STR 可能已经被群系加成（雪地/沙漠）；掉率 = STR/100，整数部分必掉、余数按概率
        int guaranteed = (int) (ModAttributes.get(cancer, ModAttributes.STR) / 100.0D);
        cancer.damage(cancer.getDamageSources().outOfWorld(), 1000.0F);

        int shellCount = world.getEntitiesByClass(ItemEntity.class, area,
                        item -> item.getStack().isOf(ModItems.CANCER_SHELL))
                .stream().mapToInt(item -> item.getStack().getCount()).sum();
        int extraCount = world.getEntitiesByClass(ItemEntity.class, area,
                        item -> item.getStack().isOf(ModItems.BOOST_1_B))
                .stream().mapToInt(item -> item.getStack().getCount()).sum();
        check("STR=" + (int) ModAttributes.get(cancer, ModAttributes.STR) + " 掉癌壳 ≥ " + guaranteed
                + "（实际 " + shellCount + "）", shellCount >= guaranteed);
        check("STR=" + (int) ModAttributes.get(cancer, ModAttributes.STR) + " 掉诺瓦原水 B ≥ " + guaranteed
                + "（实际 " + extraCount + "）", extraCount >= guaranteed);
        check("单次掉落不超过整数部分 +1（" + shellCount + " / " + guaranteed + "）", shellCount <= guaranteed + 1);

        for (ItemEntity item : world.getEntitiesByClass(ItemEntity.class, area, item -> true)) {
            item.discard();
        }
        cancer.discard();
    }

    /**
     * 验证近战走的是六维公式（{@code CombatUtil.attackAsHBR}）而不是原版攻击力直扣：
     * STR/DEX 拉到很低时几乎打不动（原版 20 攻击力会直接打死 20 血的僵尸），拉高后一击必杀。
     */
    private static void checkCancerAttack(MinecraftServer server) {
        ServerWorld world = server.getOverworld();
        EntityCancer slasher = ModEntities.C_SLASHER.create(world);
        ZombieEntity zombie = spawnZombie(server, testPos(server, 14.0D));
        if (slasher == null) {
            check("星癌体近战：实体可创建", false);
            zombie.discard();
            return;
        }
        Vec3d pos = testPos(server, 12.0D);
        slasher.refreshPositionAndAngles(pos.x, pos.y, pos.z, 0.0F, 0.0F);
        world.spawnEntity(slasher);

        setAttr(slasher, ModAttributes.STR, -100.0D);
        setAttr(slasher, ModAttributes.DEX, -100.0D);
        setAttr(slasher, ModAttributes.LUC, 0.0D);
        boolean hit = slasher.tryAttack(zombie);
        check("六维极低时仍算命中", hit);
        check("六维极低时几乎打不动（实际 HP=" + round(zombie.getHealth()) + "）", zombie.getHealth() > 19.0D);

        setAttr(slasher, ModAttributes.STR, 500.0D);
        setAttr(slasher, ModAttributes.DEX, 500.0D);
        slasher.tryAttack(zombie);
        check("六维拉满时一击必杀", zombie.isDead() || zombie.getHealth() <= 0.0F);

        slasher.discard();
        zombie.discard();
    }

    private static void setAttr(LivingEntity entity, RegistryEntry<EntityAttribute> attribute, double value) {
        var instance = entity.getAttributeInstance(attribute);
        if (instance != null) {
            instance.setBaseValue(value);
        }
    }


    /**
     * 验证自然生成注册（对应 1.12.2 {@code RegisterSpawn}）：
     * 五条生成项都在主世界群系的 MONSTER 池里、每次 1~3 只，落点规则是 {@code ON_GROUND}；
     * 并且"头顶不见天"的位置会被 {@link EntityCancer#canSpawn} 拒绝。
     */
    private static void checkCancerSpawns(MinecraftServer server) {
        ServerWorld world = server.getOverworld();
        List<SpawnSettings.SpawnEntry> entries = world.getBiome(world.getSpawnPos()).value()
                .getSpawnSettings().getSpawnEntries(SpawnGroup.MONSTER).getEntries();

        checkCancerSpawnEntry("c_slasher", ModEntities.C_SLASHER, entries);
        checkCancerSpawnEntry("c_crest_hopper", ModEntities.C_CREST_HOPPER, entries);
        checkCancerSpawnEntry("c_small_hopper", ModEntities.C_SMALL_HOPPER, entries);
        checkCancerSpawnEntry("c_doll", ModEntities.C_DOLL, entries);
        checkCancerSpawnEntry("c_marionette", ModEntities.C_MARIONETTE, entries);

        check("星癌体落点规则 = ON_GROUND",
                SpawnRestriction.getLocation(ModEntities.C_SLASHER) == SpawnLocationTypes.ON_GROUND);
        check("星癌体水下不窒息（can_breathe_under_water 标签）",
                ModEntities.C_SLASHER.isIn(EntityTypeTags.CAN_BREATHE_UNDER_WATER));

        BlockPos spawn = world.getSpawnPos();
        BlockPos underground = new BlockPos(spawn.getX(),
                world.getTopY(Heightmap.Type.WORLD_SURFACE, spawn.getX(), spawn.getZ()) - 10, spawn.getZ());
        check("头顶不见天的位置不能自然生成",
                !EntityCancer.canSpawn(ModEntities.C_SLASHER, world, net.minecraft.entity.SpawnReason.NATURAL,
                        underground, world.getRandom()));

        // 1.12.2 的星癌体没有继承 EntityMob，因此没有"怪物只在暗处生成"的光照检查：
        // 正午露天也必须允许生成（作为对照，同一位置的原版僵尸会被拦住）。
        // 用一块临时泥土在露天空域构造落点，避免出生点地形（水面/台阶/树叶）影响判定。
        BlockPos probe = new BlockPos(spawn.getX(), 300, spawn.getZ());
        BlockState oldState = world.getBlockState(probe);
        world.setBlockState(probe, Blocks.DIRT.getDefaultState());
        long timeBefore = world.getTimeOfDay();
        world.setTimeOfDay(6000L); // 正午
        BlockPos feet = probe.up();
        boolean cancerAtNoon = EntityCancer.canSpawn(ModEntities.C_SLASHER, world,
                net.minecraft.entity.SpawnReason.NATURAL, feet, world.getRandom());
        boolean zombieAtNoon = HostileEntity.canSpawnInDark(EntityType.ZOMBIE, world,
                net.minecraft.entity.SpawnReason.NATURAL, feet, world.getRandom());
        world.setTimeOfDay(timeBefore);
        world.setBlockState(probe, oldState);

        check("正午露天允许星癌体自然生成", cancerAtNoon);
        check("对照：同一位置原版僵尸正午被光照拦住", !zombieAtNoon);

        // 在真实地形上扫一圈，逐项检查 spawner 的门槛（正午）：
        // 脚下方块允许生成 → ON_GROUND 落点 → 空间足够 → 本 mod 的谓词
        long noon = world.getTimeOfDay();
        world.setTimeOfDay(6000L);
        int candidates = 0;
        int allowed = 0;
        int space = 0;
        int predicate = 0;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                int x = spawn.getX() + dx * 6;
                int z = spawn.getZ() + dz * 6;
                int top = world.getTopY(Heightmap.Type.WORLD_SURFACE, x, z);
                for (int y = top; y > top - 4; y--) {
                    BlockPos feetPos = new BlockPos(x, y, z);
                    if (!world.getBlockState(feetPos.down())
                            .allowsSpawning(world, feetPos.down(), ModEntities.C_SLASHER)) {
                        continue;
                    }
                    if (!world.getBlockState(feetPos).isAir() || !world.getBlockState(feetPos.up()).isAir()) {
                        continue;
                    }
                    candidates++;
                    if (!SpawnRestriction.isSpawnPosAllowed(ModEntities.C_SLASHER, world, feetPos)) {
                        continue;
                    }
                    allowed++;
                    if (!world.isSpaceEmpty(ModEntities.C_SLASHER
                            .getSpawnBox(feetPos.getX() + 0.5, feetPos.getY(), feetPos.getZ() + 0.5))) {
                        continue;
                    }
                    space++;
                    if (EntityCancer.canSpawn(ModEntities.C_SLASHER, world,
                            net.minecraft.entity.SpawnReason.NATURAL, feetPos, world.getRandom())) {
                        predicate++;
                        if (predicate == 1) {
                            HBR_MC.LOGGER.info("[自测] 首个可通过的落点：{}（下方 {}）",
                                    feetPos, world.getBlockState(feetPos.down()));
                        }
                    }
                }
            }
        }
        world.setTimeOfDay(noon);
        HBR_MC.LOGGER.info("[自测] 真实地表正午：候选 {}，落点允许 {}，空间 {}，谓词通过 {}",
                candidates, allowed, space, predicate);
        check("真实地表正午存在可通过的生成点（谓词通过 " + predicate + "）", predicate > 0);
    }

    /**
     * 用假玩家 + 真实 {@code SpawnHelper} 走一遍自然生成流程（正午），确认星癌体真的能刷出来。
     *
     * <p>这条检查是踩坑后加的：只验证 {@code SpawnRestriction} 谓词是不够的 ——
     * {@code PathAwareEntity#canSpawn} 还会用 {@code getPathfindingFavor} 做第二道趋光判断，
     * 白天（亮度 1.0 → favor -0.5）会直接拦掉。1.21.1 的 {@code HostileEntity} 把"趋暗"写在这里，
     * 而 1.12.2 的星癌体继承 {@code EntityCreature} 时拿到的 {@code getBlockPathWeight} 是 0。
     */
    private static void checkRealSpawner(MinecraftServer server) {
        ServerWorld world = server.getOverworld();
        BlockPos spawn = world.getSpawnPos();
        long timeBefore = world.getTimeOfDay();
        world.setTimeOfDay(6000L); // 正午
        // 出生点 24 格内 SpawnHelper 不允许刷怪，所以先在 32~48 格范围内找一个谓词能过的落点，
        // 避免出生点旁边恰好是海洋/树冠导致整块区块刷不出东西（旧版固定用 +40 会偶发 0 只）。
        BlockPos surface = findSpawnableColumn(world, spawn);
        world.setTimeOfDay(timeBefore);
        if (surface == null) {
            check("真实刷怪流程：32~48 格内找到可生成落点", false);
            return;
        }
        // 假玩家：SpawnHelper 需要"24 格外有玩家"才允许生成，放在 32 格外留出抖动余量
        ServerPlayerEntity fake = addFakePlayer(server, world,
                new Vec3d(surface.getX() + 32, surface.getY(), surface.getZ()));
        world.setTimeOfDay(6000L); // 正午
        try {
            for (int i = 0; i < 300; i++) {
                net.minecraft.world.SpawnHelper.spawnEntitiesInChunk(SpawnGroup.MONSTER, world, surface);
            }
        } finally {
            world.setTimeOfDay(timeBefore);
            world.getPlayers().remove(fake);
        }
        Box box = Box.of(new Vec3d(surface.getX() + 0.5, surface.getY() + 0.5, surface.getZ() + 0.5), 48.0, 48.0, 48.0);
        List<EntityCancer> spawned = world.getEntitiesByClass(EntityCancer.class, box, entity -> true);
        HBR_MC.LOGGER.info("[自测] 真实刷怪流程（正午，落点 {}）生成 {} 只星癌体", surface, spawned.size());
        check("正午用真实 SpawnHelper 能刷出星癌体（实际 " + spawned.size() + " 只）", !spawned.isEmpty());
        for (EntityCancer cancer : spawned) {
            cancer.discard();
        }
    }

    /** 在出生点 32~48 格外的网格里找一个当前条件下能生成星癌体的地表落点。 */
    private static BlockPos findSpawnableColumn(ServerWorld world, BlockPos spawn) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                if (dx * dx + dz * dz < 4) {
                    continue; // 距离 < 32 格，SpawnHelper 会因"出生点 24 格内"拒绝
                }
                int x = spawn.getX() + dx * 16;
                int z = spawn.getZ() + dz * 16;
                int y = world.getTopY(SpawnRestriction.getHeightmapType(ModEntities.C_SLASHER), x, z);
                BlockPos feet = new BlockPos(x, y, z);
                if (EntityCancer.canSpawn(ModEntities.C_SLASHER, world,
                        net.minecraft.entity.SpawnReason.NATURAL, feet, world.getRandom())) {
                    HBR_MC.LOGGER.info("[自测] 真实刷怪测试落点：{}", feet);
                    return feet;
                }
            }
        }
        return null;
    }

    /**
     * BAN_HEAL（玩家禁疗）行为检查，对应 1.12.2 {@code DesignBanHeal}：
     * 开启时拦掉直接 {@code heal}、再生效果与瞬间治疗；临时放行窗口内允许治疗；
     * 放行窗口结束/嵌套结束/异常退出都能正确恢复；关闭开关后恢复原版回血；非玩家实体不受影响。
     */
    private static void checkBanHeal(MinecraftServer server) {
        ServerWorld world = server.getOverworld();
        boolean originalBanHeal = HbrCommonConfig.banHeal();
        ServerPlayerEntity fake = addFakePlayer(server, world, Vec3d.ofCenter(world.getSpawnPos()));
        ZombieEntity zombie = null;
        try {
            // 开启 BAN_HEAL：直接 heal、再生、瞬间治疗都不应回血
            HbrCommonConfig.setBanHeal(true);
            fake.setHealth(5.0F);
            fake.heal(6.0F);
            check("BAN_HEAL 开启时直接 heal 被拦截（5.0 → " + fake.getHealth() + "）",
                    fake.getHealth() == 5.0F);

            StatusEffects.REGENERATION.value().applyUpdateEffect(fake, 0);
            check("BAN_HEAL 开启时再生效果不回血（5.0 → " + fake.getHealth() + "）",
                    fake.getHealth() == 5.0F);

            StatusEffects.INSTANT_HEALTH.value().applyInstantEffect(null, null, fake, 0, 1.0D);
            check("BAN_HEAL 开启时瞬间治疗不回血（5.0 → " + fake.getHealth() + "）",
                    fake.getHealth() == 5.0F);

            // 临时放行：只允许窗口内的 heal，窗口结束立刻恢复拦截
            BanHeal.withHealingAllowed(() -> fake.heal(2.0F));
            check("临时放行窗口内 heal 生效（5.0 → " + fake.getHealth() + "）",
                    fake.getHealth() == 7.0F);
            fake.heal(2.0F);
            check("临时放行窗口结束后恢复拦截（7.0 → " + fake.getHealth() + "）",
                    fake.getHealth() == 7.0F);

            // 放行窗口内抛异常：finally 仍须把放行状态恢复，之后 heal 继续被拦
            boolean thrown = false;
            try {
                BanHeal.withHealingAllowed(() -> {
                    throw new IllegalStateException("selftest");
                });
            } catch (IllegalStateException expected) {
                thrown = true;
            }
            fake.heal(2.0F);
            check("放行窗口抛异常后仍恢复拦截（7.0 → " + fake.getHealth() + "）",
                    thrown && fake.getHealth() == 7.0F);

            // 嵌套放行：内层结束后外层仍然放行
            BanHeal.withHealingAllowed(() -> {
                BanHeal.withHealingAllowed(() -> fake.heal(1.0F));
                fake.heal(1.0F);
            });
            check("嵌套放行窗口正常叠加（7.0 → " + fake.getHealth() + "）",
                    fake.getHealth() == 9.0F);

            // 关闭 BAN_HEAL：恢复原版回血
            HbrCommonConfig.setBanHeal(false);
            fake.setHealth(5.0F);
            fake.heal(2.0F);
            check("关闭 BAN_HEAL 后 heal 生效（5.0 → " + fake.getHealth() + "）",
                    fake.getHealth() == 7.0F);

            // 非玩家实体不受 BAN_HEAL 影响
            HbrCommonConfig.setBanHeal(true);
            zombie = spawnZombie(server, testPos(server, 6.0D));
            zombie.setHealth(5.0F);
            zombie.heal(2.0F);
            check("BAN_HEAL 开启时非玩家实体仍可回血（5.0 → " + zombie.getHealth() + "）",
                    zombie.getHealth() == 7.0F);
        } finally {
            HbrCommonConfig.setBanHeal(originalBanHeal);
            if (zombie != null) {
                zombie.discard();
            }
            world.getPlayers().remove(fake);
        }
    }

    /**
     * 治疗补给箱（{@code heal_stash} / {@code heal_stash_perma}）的行为检查，对应 1.12.2 {@code BlockHealStash}：
     * 回血（{@code BAN_HEAL} 开启时也能靠临时放行绕过）、满修炽天使、清空技能次数、上 200 tick 冷却；
     * 一次性版本用后消失，无限版本保留。
     */
    private static void checkHealStash(MinecraftServer server) {
        ServerWorld world = server.getOverworld();
        BlockPos spawn = world.getSpawnPos();
        BlockPos pos = new BlockPos(spawn.getX() + 3,
                world.getTopY(Heightmap.Type.WORLD_SURFACE, spawn.getX() + 3, spawn.getZ() + 3), spawn.getZ() + 3);
        BlockState oldState = world.getBlockState(pos);
        boolean originalBanHeal = HbrCommonConfig.banHeal();
        ServerPlayerEntity fake = addFakePlayer(server, world, Vec3d.ofCenter(pos));
        try {
            // 强制开启禁疗：补给箱必须靠临时放行才能回血，避免 run/config 中的自定义值让这项检查失真
            HbrCommonConfig.setBanHeal(true);
            // 一次性补给箱
            world.setBlockState(pos, ModBlocks.HEAL_STASH.getDefaultState());
            fake.setHealth(5.0F);
            ItemStack seraph = new ItemStack(ModItems.BRAVE_BLUE);
            seraph.setDamage(100);
            SeraphUtil.setSkillLevel(seraph, 0, 3);
            SeraphUtil.markSkillUsed(seraph, 0);
            SeraphUtil.markSkillUsed(seraph, 0);
            fake.setStackInHand(Hand.MAIN_HAND, seraph);

            world.getBlockState(pos).onUse(world, fake,
                    new BlockHitResult(Vec3d.ofCenter(pos), Direction.UP, pos, false));

            check("补给箱回复生命（5.0 → " + fake.getHealth() + "）", fake.getHealth() > 5.0F);
            check("补给箱满修炽天使（damage=" + seraph.getDamage() + "）", seraph.getDamage() == 0);
            check("补给箱清空技能次数（usage=" + SeraphUtil.getSkillUsage(seraph, 0) + "）",
                    SeraphUtil.getSkillUsage(seraph, 0) == 0);
            check("补给箱给炽天使上 200 tick 冷却", fake.getItemCooldownManager().isCoolingDown(seraph.getItem()));
            check("一次性补给箱用后消失", world.getBlockState(pos).isAir());

            // 无限补给箱
            world.setBlockState(pos, ModBlocks.HEAL_STASH_PERMA.getDefaultState());
            fake.setHealth(5.0F);
            world.getBlockState(pos).onUse(world, fake,
                    new BlockHitResult(Vec3d.ofCenter(pos), Direction.UP, pos, false));
            check("无限补给箱可重复使用（方块保留）", !world.getBlockState(pos).isAir());
            check("无限补给箱回复生命（5.0 → " + fake.getHealth() + "）", fake.getHealth() > 5.0F);
        } finally {
            HbrCommonConfig.setBanHeal(originalBanHeal);
            world.setBlockState(pos, oldState);
            world.getPlayers().remove(fake);
        }
    }

    /**
     * 时钟塔结构（{@code clock_tower}）：1.12.2 里治疗补给箱的唯一来源。
     *
     * <p>检查结构文件能被加载（1.12.2 的 NBT 要经过 DataFixer）、尺寸对得上、
     * structure / structure_set / template_pool 三份 JSON 都进了注册表，
     * 并实摆一遍确认调色板里的 {@code hbr_mc:heal_stash_perma} 没在修复过程中丢失。
     */
    private static void checkClockTower(MinecraftServer server) {
        Identifier id = Identifier.of("hbr_mc", "clock_tower");
        var template = server.getStructureTemplateManager().getTemplate(id);
        check("时钟塔结构文件可加载", template.isPresent());
        if (template.isEmpty()) {
            return;
        }

        var size = template.get().getSize();
        check("时钟塔尺寸 = 7×32×7（实际 " + size.getX() + "×" + size.getY() + "×" + size.getZ() + "）",
                size.getX() == 7 && size.getY() == 32 && size.getZ() == 7);

        var registries = server.getRegistryManager();
        check("时钟塔 structure 已注册", registries.get(RegistryKeys.STRUCTURE).containsId(id));
        check("时钟塔 structure_set 已注册", registries.get(RegistryKeys.STRUCTURE_SET).containsId(id));
        check("时钟塔 template_pool 已注册", registries.get(RegistryKeys.TEMPLATE_POOL).containsId(id));

        ServerWorld world = server.getOverworld();
        BlockPos pos = new BlockPos(world.getSpawnPos().getX() + 8, 250, world.getSpawnPos().getZ() + 8);
        boolean placed = template.get().place(world, pos, pos,
                new StructurePlacementData().setIgnoreEntities(true), world.getRandom(), Block.NOTIFY_LISTENERS);
        check("时钟塔模板可以摆放", placed);

        List<BlockPos> box = new ArrayList<>();
        int shells = 0;
        int nonAir = 0;
        for (BlockPos p : BlockPos.iterate(pos, pos.add(size.getX() - 1, size.getY() - 1, size.getZ() - 1))) {
            BlockPos immutable = p.toImmutable();
            box.add(immutable);
            if (!world.getBlockState(immutable).isAir()) {
                nonAir++;
            }
            if (world.getBlockState(immutable).isOf(ModBlocks.HEAL_STASH_PERMA)) {
                shells++;
            }
        }
        HBR_MC.LOGGER.info("[自测] 时钟塔实摆：非空气方块 {}，治疗补给箱 {}", nonAir, shells);
        check("时钟塔内含治疗补给箱（实际 " + shells + " 个）", shells > 0);

        // 还原测试区域（原本是高空空气）
        for (BlockPos p : box) {
            world.setBlockState(p, Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS);
        }

        // 真正的世界生成：在主世界找一个时钟塔（structure_set 的随机分布要在跑）
        TagKey<Structure> tag = TagKey.of(RegistryKeys.STRUCTURE, id);
        BlockPos located = world.locateStructure(tag, world.getSpawnPos(), 100, false);
        HBR_MC.LOGGER.info("[自测] 时钟塔定位结果：{}", located);
        check("时钟塔能通过 locateStructure 在主世界找到", located != null);
    }

    /** 花环（leaf_circlet）与纳比史莱姆（nabi）：装备槽、幸运加成、剧透接口、死亡生成及静音/不消失。 */
    private static void checkLeafCirclet(MinecraftServer server) {
        Item item = ModItems.LEAF_CIRCLET;
        check("花环实现 Equipment（HEAD）与 ISpoiler",
                item instanceof Equipment eq && eq.getSlotType() == EquipmentSlot.HEAD && item instanceof ISpoiler);

        ItemStack stack = new ItemStack(item);
        AttributeModifiersComponent mods = stack.get(DataComponentTypes.ATTRIBUTE_MODIFIERS);
        boolean hasHeadLuck = mods != null && mods.modifiers().stream().anyMatch(entry ->
                entry.attribute().equals(EntityAttributes.GENERIC_LUCK)
                        && entry.slot().matches(EquipmentSlot.HEAD)
                        && entry.modifier().value() == 1.0D);
        boolean hasOffhandLuck = mods != null && mods.modifiers().stream().anyMatch(entry ->
                entry.attribute().equals(EntityAttributes.GENERIC_LUCK)
                        && entry.slot().matches(EquipmentSlot.OFFHAND)
                        && entry.modifier().value() == 1.0D);
        check("花环头部与副手槽位均提供 +1 幸运", hasHeadLuck && hasOffhandLuck);

        ServerWorld world = server.getOverworld();
        Vec3d pos = testPos(server, 18.0D);
        ServerPlayerEntity fake = addFakePlayer(server, world, pos);
        try {
            ItemStack custom = new ItemStack(item, 2);
            custom.set(DataComponentTypes.CUSTOM_NAME, Text.literal("TestCirclet"));
            fake.setStackInHand(Hand.OFF_HAND, custom);
            EntityNabiSlime slime = LeafCircletEvents.trySpawnNabiOnDeath(fake);
            check("副手佩戴花环触发生成 EntityNabiSlime", slime != null);
            check("触发后只消耗 1 个花环（剩余 " + fake.getOffHandStack().getCount() + "）",
                    fake.getOffHandStack().isOf(item) && fake.getOffHandStack().getCount() == 1);
            if (slime != null) {
                check("EntityNabiSlime 继承自定义名称且不会自然消失",
                        slime.hasCustomName()
                                && "TestCirclet".equals(slime.getCustomName().getString())
                                && !slime.canImmediatelyDespawn(10000.0D));
                // 验证屏蔽音效不会因 null 抛异常
                slime.playSound(SoundEvents.ENTITY_SLIME_JUMP_SMALL, 1.0F, 1.0F);
                slime.playSound(SoundEvents.ENTITY_SLIME_SQUISH_SMALL, 1.0F, 1.0F);
                slime.discard();
            }

            // 头部兜底触发
            fake.setStackInHand(Hand.OFF_HAND, ItemStack.EMPTY);
            fake.equipStack(EquipmentSlot.HEAD, new ItemStack(item));
            EntityNabiSlime headSlime = LeafCircletEvents.trySpawnNabiOnDeath(fake);
            check("头部佩戴花环也可触发生成 EntityNabiSlime", headSlime != null && fake.getEquippedStack(EquipmentSlot.HEAD).isEmpty());
            if (headSlime != null) {
                headSlime.discard();
            }

            // 确认纳比史莱姆不会被史莱姆掉落判定视为普通史莱姆（只做类型校验）
            EntityNabiSlime probe = ModEntities.NABI.create(world);
            check("EntityNabiSlime 属于 SlimeEntity 子类（独立类型）",
                    probe instanceof SlimeEntity && probe instanceof EntityNabiSlime);
            if (probe != null) {
                probe.discard();
            }
        } finally {
            world.getPlayers().remove(fake);
        }
    }

    /** 准确刷怪蛋（accurate_spawner）：不覆盖原版刷怪蛋、45 个变体、指定六维生成、刷怪笼改写。 */
    private static void checkAccurateSpawner(MinecraftServer server) {
        check("accurate_spawner 未继承 SpawnEggItem（不污染 SPAWN_EGGS）",
                !(ModItems.ACCURATE_SPAWNER instanceof SpawnEggItem)
                        && SpawnEggItem.forEntity(ModEntities.C_SLASHER) == ModItems.C_SLASHER_SPAWN_EGG);

        List<ItemStack> variants = AccurateSpawnerItem.creativeVariants();
        check("accurate_spawner 创造栏变体 = 45（实际 " + variants.size() + "）", variants.size() == 45);

        ServerWorld world = server.getOverworld();
        BlockPos base = BlockPos.ofFloored(testPos(server, 24.0D));
        BlockPos spawnerPos = base.up(2);
        BlockState oldBase = world.getBlockState(base);
        BlockState oldSpawner = world.getBlockState(spawnerPos);
        ServerPlayerEntity fake = addFakePlayer(server, world, Vec3d.ofCenter(base.up()));
        try {
            world.setBlockState(base, Blocks.STONE.getDefaultState(), Block.NOTIFY_LISTENERS);
            ItemStack egg = AccurateSpawnerItem.createStack(ModEntities.C_SLASHER, 250);
            check("accurate_spawner 读写组件正确",
                    AccurateSpawnerItem.getEntityType(egg) == ModEntities.C_SLASHER
                            && AccurateSpawnerItem.getAttr(egg) == 250);

            fake.setStackInHand(Hand.MAIN_HAND, egg);
            BlockHitResult hitGround = new BlockHitResult(Vec3d.ofCenter(base).add(0.0, 0.5, 0.0), Direction.UP, base, false);
            Box searchBox = Box.of(Vec3d.ofCenter(base.up()), 4.0, 4.0, 4.0);
            for (EntityCancer existing : world.getEntitiesByClass(EntityCancer.class, searchBox, e -> true)) {
                existing.discard();
            }

            ActionResult spawnResult = egg.useOnBlock(new ItemUsageContext(fake, Hand.MAIN_HAND, hitGround));
            List<EntityCancer> spawned = world.getEntitiesByClass(EntityCancer.class, searchBox,
                    e -> e.getType() == ModEntities.C_SLASHER);
            check("accurate_spawner 成功生成 Slasher（result=" + spawnResult + ", count=" + spawned.size() + "）",
                    spawnResult.isAccepted() && spawned.size() == 1);
            if (!spawned.isEmpty()) {
                EntityCancer cancer = spawned.getFirst();
                boolean sixOk = true;
                for (RegistryEntry<EntityAttribute> attr : ModAttributes.SIX) {
                    var inst = cancer.getAttributeInstance(attr);
                    sixOk &= inst != null && Math.abs(inst.getBaseValue() - 250.0D) < 1.0E-4D;
                }
                check("accurate_spawner 生成实体六维基值均为 250", sixOk);
                for (EntityCancer c : spawned) {
                    c.discard();
                }
            }

            // 刷怪笼改写测试
            world.setBlockState(spawnerPos, Blocks.SPAWNER.getDefaultState(), Block.NOTIFY_LISTENERS);
            ItemStack egg2 = AccurateSpawnerItem.createStack(ModEntities.C_DOLL, 150);
            fake.setStackInHand(Hand.MAIN_HAND, egg2);
            BlockHitResult hitSpawner = new BlockHitResult(Vec3d.ofCenter(spawnerPos), Direction.UP, spawnerPos, false);
            ActionResult spawnerResult = egg2.useOnBlock(new ItemUsageContext(fake, Hand.MAIN_HAND, hitSpawner));
            check("accurate_spawner 可改写刷怪笼（result=" + spawnerResult + "）", spawnerResult.isAccepted());
        } finally {
            world.setBlockState(spawnerPos, oldSpawner, Block.NOTIFY_LISTENERS);
            world.setBlockState(base, oldBase, Block.NOTIFY_LISTENERS);
            world.getPlayers().remove(fake);
        }
    }

    /** 体力矿石（energy_ore）：方块与物品注册、硬度/抗性、铁镐标签、掉落表。 */
    private static void checkEnergyOre(MinecraftServer server) {
        ServerWorld world = server.getOverworld();
        BlockState state = ModBlocks.ENERGY_ORE.getDefaultState();
        check("energy_ore 已注册方块物品", ModBlocks.ENERGY_ORE.asItem() != Items.AIR);
        check("energy_ore 硬度=15 抗性=75",
                state.getHardness(world, world.getSpawnPos()) == 15.0F
                        && ModBlocks.ENERGY_ORE.getBlastResistance() == 75.0F);
        check("energy_ore 工具标签：镐 + 铁镐等级（非钻石）",
                state.isIn(BlockTags.PICKAXE_MINEABLE)
                        && state.isIn(BlockTags.NEEDS_IRON_TOOL)
                        && !state.isIn(BlockTags.NEEDS_DIAMOND_TOOL));
        LootTable loot = server.getReloadableRegistries().getLootTable(ModBlocks.ENERGY_ORE.getLootTableKey());
        check("energy_ore 战利品表已加载", loot != LootTable.EMPTY);
    }

    /** 造一个只用于自检的假玩家（不进实体列表，只进 playerEntities 供"最近玩家"等判定用）。 */
    private static ServerPlayerEntity addFakePlayer(MinecraftServer server, ServerWorld world, Vec3d pos) {
        GameProfile profile = new GameProfile(UUID.randomUUID(), "selftest_probe");
        // 假玩家没有 networkHandler，默认的 ServerItemCooldownManager 发包会 NPE；
        // 这里换成"不同步"的冷却管理器，行为其余部分与真实玩家一致。
        ServerPlayerEntity fake = new ServerPlayerEntity(server, world, profile, SyncedClientOptions.createDefault()) {
            @Override
            protected ItemCooldownManager createCooldownManager() {
                return new SilentCooldownManager(this);
            }
        };
        fake.refreshPositionAndAngles(pos.x, pos.y, pos.z, 0.0F, 0.0F);
        world.getPlayers().add(fake);
        return fake;
    }

    private static final class SilentCooldownManager extends ServerItemCooldownManager {
        SilentCooldownManager(ServerPlayerEntity player) {
            super(player);
        }

        @Override
        protected void onCooldownUpdate(Item item, int duration) {
            // 假玩家没有网络处理器，不同步
        }

        @Override
        protected void onCooldownUpdate(Item item) {
        }
    }

    private static <T extends EntityCancer> void checkCancerSpawnEntry(String name, EntityType<T> type,
                                                                       List<SpawnSettings.SpawnEntry> entries) {
        boolean found = entries.stream().anyMatch(entry -> entry.type == type
                && entry.minGroupSize == 1
                && entry.maxGroupSize == 3
                && entry.getWeight().getValue() >= 1);
        check(name + " 已加入主世界 MONSTER 生成表（1~3 只）", found);
    }

    /** 测试实体的安全落点：世界出生点附近（保证区块已加载）、地表以上 6 格。 */
    private static Vec3d testPos(MinecraftServer server, double dx) {
        return new Vec3d(baseX(server) + dx, safeY(server), baseZ(server));
    }

    private static double baseX(MinecraftServer server) {
        return server.getOverworld().getSpawnPos().getX() + 0.5D;
    }

    private static double baseZ(MinecraftServer server) {
        return server.getOverworld().getSpawnPos().getZ() + 0.5D;
    }

    /**
     * 测试用安全高度。
     *
     * <p>两个坑：①写死 y（如 100）可能正好在山体里；②只在 (0,0) 取地表时，如果该区块没被加载，
     * {@code getTopY} 会返回世界底部，实体就生成在虚空/地下——所以这里取<b>世界出生点</b>附近
     * 一段走廊的最高地表，并用出生点 Y 兜底（自测里踩过两次）。
     */
    private static double safeY(MinecraftServer server) {
        ServerWorld world = server.getOverworld();
        net.minecraft.util.math.BlockPos spawn = world.getSpawnPos();
        int max = world.getBottomY();
        for (int dx = 0; dx <= 12; dx++) {
            max = Math.max(max, world.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING,
                    spawn.getX() + dx, spawn.getZ()));
        }
        double y = Math.max(max + 6.0D, spawn.getY() + 8.0D);
        if (!areaLogged) {
            areaLogged = true;
            HBR_MC.LOGGER.info("[自测] 测试区域：spawn={} 最高地表={} 使用 y={}", spawn, max, y);
        }
        return y;
    }

    private static ZombieEntity spawnZombie(MinecraftServer server, Vec3d pos) {        ServerWorld world = server.getOverworld();
        ZombieEntity zombie = EntityType.ZOMBIE.create(world);
        if (zombie == null) {
            throw new IllegalStateException("无法创建测试用僵尸");
        }
        zombie.refreshPositionAndAngles(pos.x, pos.y, pos.z, 0.0F, 0.0F);
        zombie.setPersistent();
        world.spawnEntity(zombie);
        return zombie;
    }

    /** 独立复算"固定值"部分（不调用被测方法，避免自证）。 */
    private static double expectedFixed(ItemStack stack, RegistryEntry<EntityAttribute> attribute) {
        ItemSeraphBase seraph = (ItemSeraphBase) stack.getItem();
        EnumSeraphRarity rarity = seraph.getSeraphRarity();
        double value = SeraphUtil.getLevel(stack) + 7;
        // 原版 switch 缺 break：SS 再吃一次 S 的 +5
        if (rarity == EnumSeraphRarity.SS) {
            value += 15;
        }
        if (rarity == EnumSeraphRarity.SS || rarity == EnumSeraphRarity.S) {
            value += 5;
        }
        int boost = SeraphUtil.getBoost(stack);
        EnumSeraphClass seraphClass = seraph.getSeraphClass();
        for (int i = 0; i < boost; i++) {
            SeraphBoostUnit unit = SeraphAttrData.boostUnitAt(seraphClass, i);
            if (unit == null) {
                break;
            }
            if (unit.attr() == attribute || unit.attr() == null) {
                if (unit.type() == EnumBoostType.FIXED) {
                    value += (int) unit.value();
                }
            }
        }
        return value;
    }

    /** 独立复算"百分比"部分。 */
    private static double expectedPercent(ItemStack stack, RegistryEntry<EntityAttribute> attribute) {
        ItemSeraphBase seraph = (ItemSeraphBase) stack.getItem();
        Float base = SeraphAttrData.getData(seraph.getSeraphRarity(), seraph.getSeraphClass()).get(attribute);
        double value = base == null ? 0.0D : base;
        int boost = SeraphUtil.getBoost(stack);
        for (int i = 0; i < boost; i++) {
            SeraphBoostUnit unit = SeraphAttrData.boostUnitAt(seraph.getSeraphClass(), i);
            if (unit == null) {
                break;
            }
            if (unit.attr() == attribute || unit.attr() == null) {
                if (unit.type() == EnumBoostType.PERCENT) {
                    value += unit.value();
                }
            }
        }
        value += com.hbr_mc.item.seraph.SeraphBoostConst.attrPercentagePerBreak(seraph.getSeraphRarity())
                * SeraphUtil.getBreakThrough(stack);
        return value;
    }

    private static String shortName(RegistryEntry<EntityAttribute> attribute) {
        return attribute.value().getTranslationKey().replace("attribute.hbr_mc.", "");
    }

    private static String round(double value) {
        return String.format("%.3f", value);
    }

    private static void check(String name, boolean ok) {
        checks++;
        if (ok) {
            HBR_MC.LOGGER.info("[自测] OK   {}", name);
        } else {
            FAILURES.add(name);
            HBR_MC.LOGGER.error("[自测] FAIL {}", name);
        }
    }

    /** 供 {@code /seraph} 调试时打印属性组件用。 */
    public static String describeComponent(ItemStack stack) {
        AttributeModifiersComponent component = stack.get(DataComponentTypes.ATTRIBUTE_MODIFIERS);
        if (component == null) {
            return "无属性组件";
        }
        StringBuilder sb = new StringBuilder();
        for (AttributeModifiersComponent.Entry entry : component.modifiers()) {
            sb.append(shortName(entry.attribute())).append(' ')
                    .append(entry.modifier().operation()).append(' ')
                    .append(round(entry.modifier().value())).append("; ");
        }
        return sb.toString();
    }
}

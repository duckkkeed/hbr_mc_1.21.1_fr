package com.hbr_mc.event;

import com.hbr_mc.config.HbrCommonConfig;
import com.hbr_mc.entity.EntityNabiSlime;
import com.hbr_mc.entity.ModEntities;
import com.hbr_mc.item.ModItems;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;

/**
 * {@code leaf_circlet}（花环）相关服务端事件，对应 1.12.2 的：
 * <ul>
 *   <li>{@code events/EventsDropHandler}：开启 {@code allowSpoilers} 时，普通史莱姆（非 {@link EntityNabiSlime}）
 *       死亡有 10% 概率掉落 1 个花环；</li>
 *   <li>{@code events/EventsPlayerDeath}：玩家死亡时若副手或头部佩戴花环（副手优先），消耗 1 个并在原地生成
 *       {@link EntityNabiSlime}，生命设为玩家上限（按实体当前 {@code GENERIC_MAX_HEALTH} 夹断），
 *       名字优先取花环自定义名，否则取玩家显示名。</li>
 * </ul>
 */
public final class LeafCircletEvents {

    private static final float SLIME_DROP_CHANCE = 0.1F;

    private LeafCircletEvents() {
    }

    /** 在 {@code HBR_MC#onInitialize} 里调用一次。 */
    public static void register() {
        ServerLivingEntityEvents.AFTER_DEATH.register(LeafCircletEvents::onEntityAfterDeath);
        ServerLivingEntityEvents.ALLOW_DEATH.register(LeafCircletEvents::onAllowDeath);
    }

    private static void onEntityAfterDeath(LivingEntity entity, DamageSource source) {
        if (!HbrCommonConfig.allowSpoilers()) {
            return;
        }
        if (entity instanceof SlimeEntity && !(entity instanceof EntityNabiSlime)) {
            if (entity.getRandom().nextFloat() < SLIME_DROP_CHANCE) {
                entity.dropStack(new ItemStack(ModItems.LEAF_CIRCLET));
            }
        }
    }

    private static boolean onAllowDeath(LivingEntity entity, DamageSource source, float damageAmount) {
        if (entity instanceof ServerPlayerEntity player) {
            trySpawnNabiOnDeath(player);
        }
        return true;
    }

    /** 供事件回调及自检复用：检查副手/头部花环，消耗 1 个并在原地生成 {@link EntityNabiSlime}。 */
    public static EntityNabiSlime trySpawnNabiOnDeath(ServerPlayerEntity player) {
        ItemStack consumed = consumeCirclet(player, EquipmentSlot.OFFHAND);
        if (consumed.isEmpty()) {
            consumed = consumeCirclet(player, EquipmentSlot.HEAD);
        }
        if (consumed.isEmpty()) {
            return null;
        }

        ServerWorld world = player.getServerWorld();
        EntityNabiSlime slime = ModEntities.NABI.create(world);
        if (slime == null) {
            return null;
        }
        slime.refreshPositionAndAngles(player.getX(), player.getY(), player.getZ(), player.getYaw(), player.getPitch());
        slime.setHealth(player.getMaxHealth());
        if (consumed.contains(DataComponentTypes.CUSTOM_NAME)) {
            slime.setCustomName(consumed.getName());
        } else {
            slime.setCustomName(player.getDisplayName());
        }
        world.spawnEntity(slime);
        return slime;
    }

    private static ItemStack consumeCirclet(ServerPlayerEntity player, EquipmentSlot slot) {
        ItemStack stack = player.getEquippedStack(slot);
        if (!stack.isOf(ModItems.LEAF_CIRCLET)) {
            return ItemStack.EMPTY;
        }
        ItemStack copy = stack.copyWithCount(1);
        stack.decrement(1);
        return copy;
    }
}

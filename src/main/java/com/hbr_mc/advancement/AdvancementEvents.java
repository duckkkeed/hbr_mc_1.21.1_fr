package com.hbr_mc.advancement;

import com.hbr_mc.item.seraph.SeraphUtil;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.server.network.ServerPlayerEntity;

/**
 * 进度触发事件，对应 1.12.2 的 {@code events/advancements/EventsAdvancement}：
 *
 * <ul>
 *   <li>玩家进服 → 自动完成根进度 {@code main/root}；</li>
 *   <li>玩家 A 主手持炽天使打中玩家 B → B 获得 {@code main/kulu_baka}；</li>
 *   <li>玩家 A 主手持炽天使杀死玩家 B，且 {@link com.hbr_mc.config.HbrCommonConfig#allowSpoilers()} →
 *       B 获得 {@code main/kula}（剧透进度，默认关闭；可在配置界面或 {@code /hbr_mc spoilers} 里开）。</li>
 * </ul>
 */
public final class AdvancementEvents {

    private AdvancementEvents() {
    }

    /** 在 {@code HBR_MC#onInitialize} 里调用一次。 */
    public static void register() {
        // 进服自动给根进度（1.12.2 PlayerLoggedInEvent）。
        // 延后一 tick 再授予：等客户端完成进服、拿到初始进度同步后再发，toast 才会显示。
        ServerPlayerEvents.JOIN.register(player -> player.getServer().execute(() -> {
            if (!player.isRemoved()) {
                AdvancementUtil.grant(player, AdvancementIds.ROOT);
            }
        }));

        // 1.12.2 LivingHurtEvent：伤害结算前触发，所以即使伤害被 DP 吸收也能拿到进度。
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            onSeraphHit(entity, source);
            return true;
        });

        // 1.12.2 LivingDeathEvent：致命一击
        ServerLivingEntityEvents.AFTER_DEATH.register(AdvancementEvents::afterDeath);
    }

    private static void onSeraphHit(LivingEntity entity, DamageSource source) {
        if (!(entity instanceof ServerPlayerEntity target)) {
            return;
        }
        if (!(source.getAttacker() instanceof ServerPlayerEntity attacker)) {
            return;
        }
        // 1.12.2 只判断主手物品 instanceof ItemSeraphBase，不要求未损坏
        if (SeraphUtil.isSeraph(attacker.getMainHandStack())) {
            AdvancementUtil.grant(target, AdvancementIds.KULU_BAKA);
        }
    }

    private static void afterDeath(LivingEntity entity, DamageSource source) {
        if (!com.hbr_mc.config.HbrCommonConfig.allowSpoilers()) {
            return;
        }
        if (!(entity instanceof ServerPlayerEntity target)) {
            return;
        }
        if (!(source.getAttacker() instanceof ServerPlayerEntity attacker)) {
            return;
        }
        if (SeraphUtil.isSeraph(attacker.getMainHandStack())) {
            AdvancementUtil.grant(target, AdvancementIds.KULA);
        }
    }
}

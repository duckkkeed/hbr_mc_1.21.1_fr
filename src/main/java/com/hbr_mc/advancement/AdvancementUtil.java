package com.hbr_mc.advancement;

import com.hbr_mc.HBR_MC;
import net.minecraft.advancement.AdvancementEntry;
import net.minecraft.advancement.AdvancementProgress;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

/** 进度授予/查询，对应 1.12.2 的 {@code init/util/AdvancementUtil}。 */
public final class AdvancementUtil {

    /** 进度 JSON 里的唯一 criteria 名。 */
    public static final String CRITERION = "impossible";

    private AdvancementUtil() {
    }

    /** 把某个进度直接完成；找不到进度或已经完成时返回 false。 */
    public static boolean grant(ServerPlayerEntity player, Identifier id) {
        AdvancementEntry entry = player.getServer().getAdvancementLoader().get(id);
        if (entry == null) {
            HBR_MC.LOGGER.warn("Cannot find advancement: {}", id);
            return false;
        }
        return grant(player, entry);
    }

    public static boolean grant(ServerPlayerEntity player, AdvancementEntry entry) {
        AdvancementProgress progress = player.getAdvancementTracker().getProgress(entry);
        if (progress.isDone()) {
            return false;
        }
        return player.getAdvancementTracker().grantCriterion(entry, CRITERION);
    }

    /** 查询玩家是否已经完成某个进度。 */
    public static boolean has(ServerPlayerEntity player, Identifier id) {
        AdvancementEntry entry = player.getServer().getAdvancementLoader().get(id);
        if (entry == null) {
            return false;
        }
        return player.getAdvancementTracker().getProgress(entry).isDone();
    }
}

package com.hbr_mc.advancement;

import com.hbr_mc.config.HbrCommonConfig;
import com.hbr_mc.item.ModItems;
import net.minecraft.advancement.AdvancementDisplay;
import net.minecraft.advancement.AdvancementEntry;
import net.minecraft.advancement.AdvancementFrame;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

/**
 * 进度完成奖励，对应 1.12.2 {@code EventsAdvancements#onAdv}：
 * 按进度的 frame 发 {@code crystal_lottery}，并给玩家发一条提示。
 *
 * <p>1.12.2 用 Forge 的 {@code AdvancementEvent}；1.21.1 没有对应事件，
 * 这里由 {@code PlayerAdvancementTrackerMixin} 在 {@code grantCriterion} 成功且进度完成时调用。
 */
public final class AdvancementRewards {

    private AdvancementRewards() {
    }

    public static void onCompleted(ServerPlayerEntity player, AdvancementEntry entry) {
        AdvancementDisplay display = entry.value().display().orElse(null);
        if (display == null) {
            return;
        }

        int count = switch (display.getFrame()) {
            case TASK -> HbrCommonConfig.crystalPerTask();
            case GOAL -> HbrCommonConfig.crystalPerGoal();
            case CHALLENGE -> HbrCommonConfig.crystalPerChallenge();
        };
        if (count <= 0) {
            return;
        }

        player.giveItemStack(new ItemStack(ModItems.CRYSTAL_LOTTERY, count));
        player.sendMessage(Text.translatable("hbr_mc.msg.bonus_for_advancements", count), true);
    }
}

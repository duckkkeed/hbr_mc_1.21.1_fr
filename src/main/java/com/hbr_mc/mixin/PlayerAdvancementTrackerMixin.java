package com.hbr_mc.mixin;

import com.hbr_mc.advancement.AdvancementRewards;
import net.minecraft.advancement.AdvancementEntry;
import net.minecraft.advancement.PlayerAdvancementTracker;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 1.12.2 用 Forge 的 {@code AdvancementEvent} 在任意进度完成时发奖励；
 * 1.21.1 没有对应事件，这里挂在 {@link PlayerAdvancementTracker#grantCriterion} 的返回值上：
 * 只有本次 criteria 授予成功、且该进度已经全部完成时才发奖。
 */
@Mixin(PlayerAdvancementTracker.class)
public abstract class PlayerAdvancementTrackerMixin {

    @Shadow
    private ServerPlayerEntity owner;

    @Inject(method = "grantCriterion", at = @At("RETURN"))
    private void hbr_mc$rewardOnAdvancement(AdvancementEntry advancement, String criterionName,
                                            CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() || owner == null) {
            return;
        }
        PlayerAdvancementTracker tracker = (PlayerAdvancementTracker) (Object) this;
        if (tracker.getProgress(advancement).isDone()) {
            AdvancementRewards.onCompleted(owner, advancement);
        }
    }
}

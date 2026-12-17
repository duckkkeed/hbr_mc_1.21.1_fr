package com.hbr_mc.mixin;

import com.hbr_mc.event.BanHeal;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 玩家禁疗（BAN_HEAL）：1.12.2 用 Forge 的可取消事件 {@code LivingHealEvent} 拦截
 * {@code EntityLivingBase#heal(float)}；1.21.1 / Fabric 没有等价事件，这里直接注入
 * {@link LivingEntity#heal(float)} 的入口并取消。
 *
 * <p>为什么挂在 {@link LivingEntity} 而不是 {@code PlayerEntity}：
 * <ul>
 *   <li>{@code PlayerEntity} 本身没有覆写 {@code heal}，直接 {@code @Mixin(PlayerEntity.class)}
 *       找不到目标方法；</li>
 *   <li>{@code ClientPlayerEntity} 覆写了 {@code heal} 但方法体为空，所以客户端玩家本来就不会
 *       因 {@code heal} 改血；服务端玩家（{@code ServerPlayerEntity}）会走这里的父类方法；</li>
 *   <li>自然恢复、饱和恢复、和平难度恢复、再生 / 瞬间治疗状态效果最终都会调用
 *       {@code LivingEntity#heal(float)}，在这里拦一次即可全部覆盖。</li>
 * </ul>
 *
 * <p>具体判定（是否玩家、是否服务端、开关、临时放行窗口）全部放在
 * {@link BanHeal#shouldBlockHeal(LivingEntity)}，本类只负责取消调用。
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityHealMixin {

    @Inject(method = "heal", at = @At("HEAD"), cancellable = true)
    private void hbr_mc$banPlayerHeal(float amount, CallbackInfo ci) {
        if (BanHeal.shouldBlockHeal((LivingEntity) (Object) this)) {
            ci.cancel();
        }
    }
}

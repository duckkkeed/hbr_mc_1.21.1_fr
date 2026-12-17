package com.hbr_mc.event;

import com.hbr_mc.config.HbrCommonConfig;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;

/**
 * 玩家禁疗开关（BAN_HEAL），对应 1.12.2 {@code events/DesignBanHeal}。
 *
 * <p>原版语义：1.12.2 的 {@code ModConfig.CONFIG.BAN_HEAL} 默认开启，Forge 的
 * {@code LivingHealEvent} 会取消玩家经 {@code EntityLivingBase#heal} 的治疗；只有治疗补给箱
 * （{@code BlockHealStash}）在调用 {@code EntityPlayer#heal} 前后临时把
 * {@code HEAL_ALLOWED} 置为 {@code true} 来放行。
 *
 * <p><b>覆盖边界</b>（与原版 {@code LivingHealEvent} 一致，详见 {@code docs/ban-heal.md}）：
 * <ul>
 *   <li>覆盖：自然/饱和恢复、和平难度恢复、再生 / 瞬间治疗效果、金苹果 / 信标等最终走
 *       {@code heal} 的效果，以及其它 mod 调用 {@code PlayerEntity#heal}；</li>
 *   <li>不覆盖：直接 {@code setHealth}（例如不死图腾先把血设为 1、死亡重生、NBT 载入、
 *       其它 mod 直接 {@code setHealth}）、吸收值、生命提升 / 最大生命属性、非玩家实体。</li>
 * </ul>
 * 因此这里的"禁疗"准确含义是"禁止经 {@code LivingEntity#heal} 的玩家回血"，而不是禁止一切加血手段。
 *
 * <p>本工程沿用同一套规则：
 * <ul>
 *   <li>开关值保存在 {@link HbrCommonConfig#banHeal()}（{@code config/hbr_mc/common.json} 的
 *       {@code banHeal}），默认 {@link #DEFAULT_BAN_HEAL} = {@code true}，与原版一致；</li>
 *   <li>真正拦截发生在 {@code LivingEntity#heal(float)} 的 Mixin 里
 *       （{@code com.hbr_mc.mixin.LivingEntityHealMixin}），见 {@link #shouldBlockHeal(LivingEntity)}；</li>
 *   <li>治疗补给箱等"本 mod 允许的回血方式"用 {@link #withHealingAllowed(Runnable)} 包住
 *       {@code player.heal(...)}，只有这段调用期间放行。</li>
 * </ul>
 *
 * <p>为什么放行状态放在这里而不是混在配置里：它是一次性的运行时上下文，需要
 * {@code try/finally} 保证异常时也会恢复，且用 {@link ThreadLocal} 避免不同线程互相影响。
 * 与原版的单个静态布尔变量相比，这里多了"嵌套深度"和"异常自动恢复"两层保护，正常玩法下行为一致。
 */
public final class BanHeal {

    /** 默认值，对应 1.12.2 {@code ModConfig.GeneralConf.BAN_HEAL = true}。 */
    public static final boolean DEFAULT_BAN_HEAL = true;

    /**
     * 当前线程的临时放行深度：0 = 未放行，> 0 = 正在执行 {@link #withHealingAllowed(Runnable)}。
     *
     * <p>用深度而不是布尔值，是为了支持嵌套调用：内层放行结束时只把深度减回外层，
     * 不会提前把外层的放行关掉。
     */
    private static final ThreadLocal<Integer> ALLOWED_DEPTH = ThreadLocal.withInitial(() -> 0);

    private BanHeal() {
    }

    /**
     * 这次 {@code LivingEntity#heal(float)} 是否应该被取消。
     *
     * <p>只拦"服务端世界里的玩家"：与原版 {@code DesignBanHeal} 的
     * {@code !world.isRemote && entity instanceof EntityPlayer} 判定一致。
     * 非玩家实体（星癌体、动物等）的治疗不受影响；客户端玩家由
     * {@code ClientPlayerEntity#heal} 自行空实现，且血量由服务端同步。
     *
     * <p>注意本方法不检查 {@code amount}：{@code LivingEntity#heal(float)} 的入口会被整体取消，
     * 包括 {@code amount <= 0} 的调用。1.12.2 在事件取消后也会让 heal 变成 0 而无效，
     * 所以 BAN_HEAL 开启时两边结果一致；本 mod 内也没有负值 {@code heal} 调用。
     */
    public static boolean shouldBlockHeal(LivingEntity entity) {
        if (!(entity instanceof PlayerEntity)) {
            return false;
        }
        // 原版事件在 world.isRemote 时直接 return；这里同样只处理服务端。
        if (entity.getWorld().isClient) {
            return false;
        }
        if (!HbrCommonConfig.banHeal()) {
            return false;
        }
        return ALLOWED_DEPTH.get() <= 0;
    }

    /**
     * 在"临时允许玩家治疗"的窗口内执行 {@code action}。
     *
     * <p>仅用于本 mod 明确允许的回血方式（当前是治疗补给箱）。窗口用
     * {@code try/finally} 收尾，即使 {@code action} 抛异常也不会让玩家永久处于可治疗状态。
     */
    public static void withHealingAllowed(Runnable action) {
        int depth = ALLOWED_DEPTH.get();
        ALLOWED_DEPTH.set(depth + 1);
        try {
            action.run();
        } finally {
            if (depth == 0) {
                ALLOWED_DEPTH.remove();
            } else {
                ALLOWED_DEPTH.set(depth);
            }
        }
    }
}

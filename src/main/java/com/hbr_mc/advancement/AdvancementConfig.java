package com.hbr_mc.advancement;

/**
 * 进度奖励配置，对应 1.12.2 {@code ModConfig.CONFIG} 里的
 * {@code CRYSTAL_PER_TASK / CRYSTAL_PER_GOAL / CRYSTAL_PER_CHALL} 与 {@code ALLOW_SPOILERS}。
 *
 * <p>原版默认值就是 task=0、goal=0、challenge=6，所以默认只有挑战型进度给 6 个石英；
 * 本工程三个进度都是 task/goal，默认不会发奖励，和 1.12.2 一致。
 */
public final class AdvancementConfig {

    private AdvancementConfig() {
    }

    /** 普通进度（frame=task）给的石英数。 */
    public static final int CRYSTAL_PER_TASK = 0;

    /** 目标进度（frame=goal）给的石英数。 */
    public static final int CRYSTAL_PER_GOAL = 0;

    /** 挑战进度（frame=challenge）给的石英数。 */
    public static final int CRYSTAL_PER_CHALLENGE = 6;

    /** 是否允许解锁剧透进度 {@code main/kula}（原版默认关闭）。 */
    public static final boolean ALLOW_SPOILERS = false;
}

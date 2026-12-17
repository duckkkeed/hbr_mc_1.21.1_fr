package com.hbr_mc.advancement;

/**
 * 进度奖励的默认值，对应 1.12.2 {@code ModConfig.CONFIG} 里的
 * {@code CRYSTAL_PER_TASK / CRYSTAL_PER_GOAL / CRYSTAL_PER_CHALL}。
 *
 * <p>原版默认值就是 task=0、goal=0、challenge=6，所以默认只有挑战型进度给 6 个免费石英；
 * 本工程三个进度都是 task/goal，默认不会发奖励，和 1.12.2 一致。
 *
 * <p>这里只保留默认值：运行时由 {@link com.hbr_mc.config.HbrCommonConfig} 覆盖，
 * 可以在 Cloth Config 的“HBR_MC 设置 → 进度”或 {@code /hbr_mc rewards} 命令里改，不用重新编译。
 * {@code ALLOW_SPOILERS} 同样在 {@link com.hbr_mc.config.HbrCommonConfig} 里。
 */
public final class AdvancementConfig {

    private AdvancementConfig() {
    }

    /** 普通进度（frame=task）给的石英数（默认值）。 */
    public static final int CRYSTAL_PER_TASK = 0;

    /** 目标进度（frame=goal）给的石英数（默认值）。 */
    public static final int CRYSTAL_PER_GOAL = 0;

    /** 挑战进度（frame=challenge）给的石英数（默认值）。 */
    public static final int CRYSTAL_PER_CHALLENGE = 6;
}

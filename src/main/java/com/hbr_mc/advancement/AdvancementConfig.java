package com.hbr_mc.advancement;

/**
 * 进度奖励配置，对应 1.12.2 {@code ModConfig.CONFIG} 里的
 * {@code CRYSTAL_PER_TASK / CRYSTAL_PER_GOAL / CRYSTAL_PER_CHALL}。
 *
 * <p>原版默认值就是 task=0、goal=0、challenge=6，所以默认只有挑战型进度给 6 个石英；
 * 本工程三个进度都是 task/goal，默认不会发奖励，和 1.12.2 一致。
 *
 * <p>{@code ALLOW_SPOILERS} 已移到 {@link com.hbr_mc.config.HbrCommonConfig}，
 * 可以在 Cloth Config 界面或 {@code /hbr_mc spoilers} 命令里改，不用重新编译。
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
}

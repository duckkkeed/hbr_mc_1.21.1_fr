package com.hbr_mc.client.config;

import com.hbr_mc.advancement.AdvancementConfig;
import com.hbr_mc.combat.DpConfig;
import com.hbr_mc.config.HbrCommonConfig;
import com.hbr_mc.event.BanHeal;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/**
 * HBR_MC 的配置界面（Cloth Config）。
 *
 * <p>三个分类：
 * <ul>
 *   <li><b>DP HUD</b>：对应 1.12.2 {@code GUI_CONF} 的四个字段
 *       （{@code RENDER_DP} / {@code GUI_Y} / {@code MAX_RENDER_HUD_DISTANCE} / {@code RENDER_HUD_SIZE}）；</li>
 *   <li><b>规则</b>：严格壳（{@code STRICT_SHELL}）、环境伤害过滤
 *       （{@code PLAYER_DP_FILTER_ENVIRONMENTAL}）、玩家禁疗（{@code BAN_HEAL}）与允许剧透内容
 *       （{@code ALLOW_SPOILERS}：隐藏进度 {@code main/kula}、史莱姆掉落花环、剧透物品提示框去混淆）；</li>
 *   <li><b>进度</b>：三项进度奖励石英数（{@code CRYSTAL_PER_TASK / GOAL / CHALLENGE}）。</li>
 * </ul>
 *
 * <p>入口见 {@code HBR_MCClient}：默认按键 {@code K}，或客户端命令 {@code /hbrconfig}（{@code /dpconfig} 也可）。
 */
public final class HbrConfigScreen {

    private HbrConfigScreen() {
    }

    public static Screen create(Screen parent) {
        DpClientConfig dp = DpClientConfig.get();

        ConfigBuilder builder = ConfigBuilder.create()
                .setParentScreen(parent)
                .setTitle(Text.translatable("text.hbr_mc.config.title"))
                .setSavingRunnable(() -> {
                    dp.save();
                    HbrCommonConfig.save();
                });
        ConfigEntryBuilder entries = builder.entryBuilder();

        // ------------------------------------------------------------ DP HUD --
        ConfigCategory hud = builder.getOrCreateCategory(Text.translatable("text.hbr_mc.config.category.hud"));
        hud.addEntry(entries
                .startBooleanToggle(Text.translatable("text.hbr_mc.dp.render_bars"), dp.renderBars)
                .setDefaultValue(DpConfig.RENDER_BARS)
                .setTooltip(Text.translatable("text.hbr_mc.dp.render_bars.tooltip"))
                .setSaveConsumer(value -> dp.renderBars = value)
                .build());
        hud.addEntry(entries
                .startFloatField(Text.translatable("text.hbr_mc.dp.height_offset"), dp.heightOffset)
                .setDefaultValue(DpConfig.HEIGHT_OFFSET)
                .setMin(0.0F)
                .setMax(5.0F)
                .setTooltip(Text.translatable("text.hbr_mc.dp.height_offset.tooltip"))
                .setSaveConsumer(value -> dp.heightOffset = value)
                .build());
        hud.addEntry(entries
                .startFloatField(Text.translatable("text.hbr_mc.dp.max_distance"), dp.maxRenderDistance)
                .setDefaultValue(DpConfig.MAX_RENDER_DISTANCE)
                .setMin(8.0F)
                .setMax(512.0F)
                .setTooltip(Text.translatable("text.hbr_mc.dp.max_distance.tooltip"))
                .setSaveConsumer(value -> dp.maxRenderDistance = value)
                .build());
        hud.addEntry(entries
                .startFloatField(Text.translatable("text.hbr_mc.dp.hud_size"), dp.hudSize)
                .setDefaultValue(DpConfig.HUD_SIZE)
                .setMin(4.0F)
                .setMax(128.0F)
                .setTooltip(Text.translatable("text.hbr_mc.dp.hud_size.tooltip"))
                .setSaveConsumer(value -> dp.hudSize = value)
                .build());

        // ------------------------------------------------------------ 规则 --
        ConfigCategory rules = builder.getOrCreateCategory(Text.translatable("text.hbr_mc.config.category.rules"));
        rules.addEntry(entries
                .startBooleanToggle(Text.translatable("text.hbr_mc.config.strict_shell"),
                        HbrCommonConfig.strictShell())
                .setDefaultValue(DpConfig.STRICT_SHELL)
                .setTooltip(Text.translatable("text.hbr_mc.config.strict_shell.tooltip"))
                .setSaveConsumer(HbrCommonConfig::setStrictShell)
                .build());
        rules.addEntry(entries
                .startBooleanToggle(Text.translatable("text.hbr_mc.config.env_filter"),
                        HbrCommonConfig.playerDpFilterEnvironmental())
                .setDefaultValue(DpConfig.PLAYER_DP_FILTER_ENVIRONMENTAL)
                .setTooltip(Text.translatable("text.hbr_mc.config.env_filter.tooltip"))
                .setSaveConsumer(HbrCommonConfig::setPlayerDpFilterEnvironmental)
                .build());
        rules.addEntry(entries
                .startBooleanToggle(Text.translatable("text.hbr_mc.config.ban_heal"),
                        HbrCommonConfig.banHeal())
                .setDefaultValue(BanHeal.DEFAULT_BAN_HEAL)
                .setTooltip(Text.translatable("text.hbr_mc.config.ban_heal.tooltip"))
                .setSaveConsumer(HbrCommonConfig::setBanHeal)
                .build());
        rules.addEntry(entries
                .startBooleanToggle(Text.translatable("text.hbr_mc.config.allow_spoilers"),
                        HbrCommonConfig.allowSpoilers())
                .setDefaultValue(false)
                .setTooltip(Text.translatable("text.hbr_mc.config.allow_spoilers.tooltip"))
                .setSaveConsumer(HbrCommonConfig::setAllowSpoilers)
                .build());

        // ------------------------------------------------------------ 进度 --
        ConfigCategory progression = builder.getOrCreateCategory(
                Text.translatable("text.hbr_mc.config.category.progression"));
        progression.addEntry(entries
                .startIntField(Text.translatable("text.hbr_mc.config.crystal_task"),
                        HbrCommonConfig.crystalPerTask())
                .setDefaultValue(AdvancementConfig.CRYSTAL_PER_TASK)
                .setMin(0)
                .setMax(HbrCommonConfig.MAX_CRYSTAL_REWARD)
                .setTooltip(Text.translatable("text.hbr_mc.config.crystal_rewards.tooltip"))
                .setSaveConsumer(HbrCommonConfig::setCrystalPerTask)
                .build());
        progression.addEntry(entries
                .startIntField(Text.translatable("text.hbr_mc.config.crystal_goal"),
                        HbrCommonConfig.crystalPerGoal())
                .setDefaultValue(AdvancementConfig.CRYSTAL_PER_GOAL)
                .setMin(0)
                .setMax(HbrCommonConfig.MAX_CRYSTAL_REWARD)
                .setTooltip(Text.translatable("text.hbr_mc.config.crystal_rewards.tooltip"))
                .setSaveConsumer(HbrCommonConfig::setCrystalPerGoal)
                .build());
        progression.addEntry(entries
                .startIntField(Text.translatable("text.hbr_mc.config.crystal_challenge"),
                        HbrCommonConfig.crystalPerChallenge())
                .setDefaultValue(AdvancementConfig.CRYSTAL_PER_CHALLENGE)
                .setMin(0)
                .setMax(HbrCommonConfig.MAX_CRYSTAL_REWARD)
                .setTooltip(Text.translatable("text.hbr_mc.config.crystal_rewards.tooltip"))
                .setSaveConsumer(HbrCommonConfig::setCrystalPerChallenge)
                .build());

        return builder.build();
    }
}

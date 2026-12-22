package com.hbr_mc.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hbr_mc.HBR_MC;
import com.hbr_mc.advancement.AdvancementConfig;
import com.hbr_mc.combat.DpConfig;
import com.hbr_mc.event.BanHeal;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 服务端/通用配置，对应 1.12.2 {@code ModConfig.CONFIG} 里的可调项。
 *
 * <p>目前包含：
 * <ul>
 *   <li>{@code ALLOW_SPOILERS}：全局剧透开关（隐藏进度 {@code main/kula}、史莱姆掉落花环、剧透物品提示框去混淆）；</li>
 *   <li>{@code CRYSTAL_PER_TASK / GOAL / CHALLENGE}：进度奖励的免费石英数量；</li>
 *   <li>{@code STRICT_SHELL}：星癌体壳是否严格免疫（原版默认 {@code true}）；</li>
 *   <li>{@code PLAYER_DP_FILTER_ENVIRONMENTAL}：玩家 DP 是否过滤环境伤害（原版默认 {@code false}）；</li>
 *   <li>{@code BAN_HEAL}：玩家禁疗总开关（原版默认 {@code true}，见 {@link BanHeal}）。</li>
 * </ul>
 *
 * <p>文件：{@code config/hbr_mc/common.json}，由 {@link #load()} 在模组初始化时读取；
 * 默认值取自 {@link AdvancementConfig} / {@link DpConfig} / {@link BanHeal} 里的同名常量，
 * 所以没有配置文件时行为与原版一致。
 *
 * <p>客户端可以在 Cloth Config 的“HBR_MC 设置”里改这几项；
 * 单人游戏里客户端和服务端共享同一份文件，改完立即生效。
 * 专用服务器以 **服务器上的文件** 为准（也可以用 {@code /hbr_mc} 下的命令在线修改）。
 */
public final class HbrCommonConfig {

    /** 进度奖励的免费石英上限（防止手改 JSON 写出离谱数值）。 */
    public static final int MAX_CRYSTAL_REWARD = 999;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir()
            .resolve("hbr_mc").resolve("common.json");

    private static boolean allowSpoilers = false;
    private static int crystalPerTask = AdvancementConfig.CRYSTAL_PER_TASK;
    private static int crystalPerGoal = AdvancementConfig.CRYSTAL_PER_GOAL;
    private static int crystalPerChallenge = AdvancementConfig.CRYSTAL_PER_CHALLENGE;
    private static boolean strictShell = DpConfig.STRICT_SHELL;
    private static boolean playerDpFilterEnvironmental = DpConfig.PLAYER_DP_FILTER_ENVIRONMENTAL;
    private static boolean banHeal = BanHeal.DEFAULT_BAN_HEAL;

    private HbrCommonConfig() {
    }

    /** 是否允许剧透内容（控制隐藏进度 {@code main/kula}、史莱姆掉落花环与剧透物品提示框混淆）。 */
    public static boolean allowSpoilers() {
        return allowSpoilers;
    }

    public static void setAllowSpoilers(boolean value) {
        allowSpoilers = value;
    }

    /** 普通进度（frame=task）奖励的免费石英数量；默认 0。 */
    public static int crystalPerTask() {
        return crystalPerTask;
    }

    public static void setCrystalPerTask(int value) {
        crystalPerTask = clampReward(value);
    }

    /** 目标进度（frame=goal）奖励的免费石英数量；默认 0。 */
    public static int crystalPerGoal() {
        return crystalPerGoal;
    }

    public static void setCrystalPerGoal(int value) {
        crystalPerGoal = clampReward(value);
    }

    /** 挑战进度（frame=challenge）奖励的免费石英数量；默认 6。 */
    public static int crystalPerChallenge() {
        return crystalPerChallenge;
    }

    public static void setCrystalPerChallenge(int value) {
        crystalPerChallenge = clampReward(value);
    }

    /** 星癌体的壳是否严格免疫（非破壳伤害完全挡掉）；默认 {@code true}。 */
    public static boolean strictShell() {
        return strictShell;
    }

    public static void setStrictShell(boolean value) {
        strictShell = value;
    }

    /** 玩家 DP 是否过滤环境伤害（摔落/虚空/窒息等）；默认 {@code false}（原版行为）。 */
    public static boolean playerDpFilterEnvironmental() {
        return playerDpFilterEnvironmental;
    }

    public static void setPlayerDpFilterEnvironmental(boolean value) {
        playerDpFilterEnvironmental = value;
    }

    /** 玩家禁疗总开关（原版 {@code BAN_HEAL}）；默认 {@code true}。 */
    public static boolean banHeal() {
        return banHeal;
    }

    public static void setBanHeal(boolean value) {
        banHeal = value;
    }

    public static void load() {
        if (!Files.isRegularFile(FILE)) {
            return;
        }
        try (Reader reader = Files.newBufferedReader(FILE)) {
            JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
            if (json.has("allowSpoilers")) {
                allowSpoilers = json.get("allowSpoilers").getAsBoolean();
            }
            if (json.has("crystalPerTask")) {
                crystalPerTask = clampReward(json.get("crystalPerTask").getAsInt());
            }
            if (json.has("crystalPerGoal")) {
                crystalPerGoal = clampReward(json.get("crystalPerGoal").getAsInt());
            }
            if (json.has("crystalPerChallenge")) {
                crystalPerChallenge = clampReward(json.get("crystalPerChallenge").getAsInt());
            }
            if (json.has("strictShell")) {
                strictShell = json.get("strictShell").getAsBoolean();
            }
            if (json.has("playerDpFilterEnvironmental")) {
                playerDpFilterEnvironmental = json.get("playerDpFilterEnvironmental").getAsBoolean();
            }
            if (json.has("banHeal")) {
                banHeal = json.get("banHeal").getAsBoolean();
            }
        } catch (Exception e) {
            HBR_MC.LOGGER.warn("[配置] 读取通用配置失败，使用默认值：{}", FILE, e);
        }
    }

    public static void save() {
        JsonObject json = new JsonObject();
        json.addProperty("allowSpoilers", allowSpoilers);
        json.addProperty("crystalPerTask", crystalPerTask);
        json.addProperty("crystalPerGoal", crystalPerGoal);
        json.addProperty("crystalPerChallenge", crystalPerChallenge);
        json.addProperty("strictShell", strictShell);
        json.addProperty("playerDpFilterEnvironmental", playerDpFilterEnvironmental);
        json.addProperty("banHeal", banHeal);
        try {
            Files.createDirectories(FILE.getParent());
            try (Writer writer = Files.newBufferedWriter(FILE)) {
                GSON.toJson(json, writer);
            }
        } catch (Exception e) {
            HBR_MC.LOGGER.warn("[配置] 写入通用配置失败：{}", FILE, e);
        }
    }

    private static int clampReward(int value) {
        return Math.max(0, Math.min(MAX_CRYSTAL_REWARD, value));
    }
}

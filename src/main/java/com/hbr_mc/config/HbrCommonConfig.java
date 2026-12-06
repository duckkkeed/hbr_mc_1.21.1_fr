package com.hbr_mc.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hbr_mc.HBR_MC;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 服务端/通用配置，对应 1.12.2 {@code ModConfig.CONFIG} 里的可调项。
 *
 * <p>目前只有 {@code ALLOW_SPOILERS}（进度系统的剧透开关）。
 * 文件：{@code config/hbr_mc/common.json}，由 {@link #load()} 在模组初始化时读取。
 *
 * <p>客户端也可以在 Cloth Config 的“HBR_MC 设置 → 进度”里改这一项；
 * 单人游戏里客户端和服务端共享同一份文件，改完立即生效。
 * 专用服务器以 **服务器上的文件** 为准（也可以用 {@code /hbr_mc spoilers <true|false>} 在线修改）。
 */
public final class HbrCommonConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir()
            .resolve("hbr_mc").resolve("common.json");

    private static boolean allowSpoilers = false;

    private HbrCommonConfig() {
    }

    /** 是否允许剧透内容（目前控制 PvP 击杀时授予隐藏进度 {@code main/kula}）。 */
    public static boolean allowSpoilers() {
        return allowSpoilers;
    }

    public static void setAllowSpoilers(boolean value) {
        allowSpoilers = value;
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
        } catch (Exception e) {
            HBR_MC.LOGGER.warn("[配置] 读取通用配置失败，使用默认值：{}", FILE, e);
        }
    }

    public static void save() {
        JsonObject json = new JsonObject();
        json.addProperty("allowSpoilers", allowSpoilers);
        try {
            Files.createDirectories(FILE.getParent());
            try (Writer writer = Files.newBufferedWriter(FILE)) {
                GSON.toJson(json, writer);
            }
        } catch (Exception e) {
            HBR_MC.LOGGER.warn("[配置] 写入通用配置失败：{}", FILE, e);
        }
    }
}

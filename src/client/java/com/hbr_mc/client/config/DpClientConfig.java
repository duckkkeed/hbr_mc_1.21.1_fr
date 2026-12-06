package com.hbr_mc.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hbr_mc.HBR_MC;
import com.hbr_mc.combat.DpConfig;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * DP HUD 的客户端配置（对应 1.12.2 {@code ModConfig.GUI_CONF} 的四个可调项）。
 *
 * <p>值保存在 {@code config/hbr_mc/dp-client.json}；界面在 {@link HbrConfigScreen}（Cloth Config）。
 * 默认值取自 {@link DpConfig} 里对应常量，所以不生成配置文件时行为与原版一致。
 */
public final class DpClientConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir()
            .resolve("hbr_mc").resolve("dp-client.json");

    private static DpClientConfig instance;

    /** 对应原版 {@code GUI_CONF.RENDER_DP}。 */
    public boolean renderBars = DpConfig.RENDER_BARS;

    /** 对应原版 {@code GUI_CONF.GUI_Y}：条相对实体头顶的偏移（格）。 */
    public float heightOffset = DpConfig.HEIGHT_OFFSET;

    /** 对应原版 {@code GUI_CONF.MAX_RENDER_HUD_DISTANCE}：超过这个距离不画。 */
    public float maxRenderDistance = DpConfig.MAX_RENDER_DISTANCE;

    /** 对应原版 {@code GUI_CONF.RENDER_HUD_SIZE}：条的半宽（HUD 单位）。 */
    public float hudSize = DpConfig.HUD_SIZE;

    private DpClientConfig() {
    }

    public static DpClientConfig get() {
        if (instance == null) {
            load();
        }
        return instance;
    }

    public static void load() {
        DpClientConfig config = new DpClientConfig();
        if (Files.isRegularFile(FILE)) {
            try (Reader reader = Files.newBufferedReader(FILE)) {
                JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                config.renderBars = readBoolean(json, "renderBars", config.renderBars);
                config.heightOffset = readFloat(json, "heightOffset", config.heightOffset);
                config.maxRenderDistance = readFloat(json, "maxRenderDistance", config.maxRenderDistance);
                config.hudSize = readFloat(json, "hudSize", config.hudSize);
            } catch (Exception e) {
                HBR_MC.LOGGER.warn("[DP] 读取客户端配置失败，使用默认值：{}", FILE, e);
            }
        }
        config.sanitize();
        instance = config;
    }

    /** 保存当前值（Cloth Config 的“保存并退出”会调用它）。 */
    public void save() {
        sanitize();
        JsonObject json = new JsonObject();
        json.addProperty("renderBars", renderBars);
        json.addProperty("heightOffset", heightOffset);
        json.addProperty("maxRenderDistance", maxRenderDistance);
        json.addProperty("hudSize", hudSize);
        try {
            Files.createDirectories(FILE.getParent());
            try (Writer writer = Files.newBufferedWriter(FILE)) {
                GSON.toJson(json, writer);
            }
        } catch (Exception e) {
            HBR_MC.LOGGER.warn("[DP] 写入客户端配置失败：{}", FILE, e);
        }
    }

    /** 把数值夹到界面允许的范围内，避免手改 JSON 后 HUD 出现异常尺寸。 */
    private void sanitize() {
        heightOffset = clamp(heightOffset, 0.0F, 5.0F);
        maxRenderDistance = clamp(maxRenderDistance, 8.0F, 512.0F);
        hudSize = clamp(hudSize, 4.0F, 128.0F);
    }

    private static float clamp(float value, float min, float max) {
        if (Float.isNaN(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }

    private static boolean readBoolean(JsonObject json, String key, boolean fallback) {
        return json.has(key) ? json.get(key).getAsBoolean() : fallback;
    }

    private static float readFloat(JsonObject json, String key, float fallback) {
        return json.has(key) ? json.get(key).getAsFloat() : fallback;
    }
}

package com.hbr_mc.client;

import com.hbr_mc.HBR_MC;
import com.hbr_mc.client.config.DpClientConfig;
import com.hbr_mc.client.config.HbrConfigScreen;
import com.hbr_mc.client.renderer.CancerRenderers;
import com.hbr_mc.client.renderer.DpBarRenderer;
import com.hbr_mc.client.renderer.HBRProjectileRenderer;
import com.hbr_mc.client.tooltip.ItemDescTooltips;
import com.hbr_mc.client.tooltip.SeraphTooltipStyles;
import com.hbr_mc.client.tooltip.TooltipStyleManager;
import com.hbr_mc.entity.ModEntities;
import com.hbr_mc.item.AccurateSpawnerItem;
import com.hbr_mc.item.ModItems;
import com.hbr_mc.item.seraph.EnumSeraphRarity;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.entity.SlimeEntityRenderer;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.EntityType;
import net.minecraft.item.Item;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.ColorHelper;
import org.lwjgl.glfw.GLFW;

public class HBR_MCClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        // Seraph 系物品按稀有度（A / S / SS）设置提示框配色，
        // 对应 1.12.2 Forge 版的 onToolTipColor(RenderTooltipEvent.Color)。
        SeraphTooltipStyles.register();

        // 通用物品说明行：语言文件里有 item.hbr_mc.<id>.desc 就会显示（对应 1.12.2 的 DescForNormal）。
        ItemDescTooltips.register();
        // 剧透物品混淆须在说明行之后注册（对应 1.12.2 DescForNormal#onSpoilerHandle 的 LOWEST 优先级）。
        ItemDescTooltips.registerSpoilerFilter();

        // 星癌体各变体渲染（对应 1.12.2 的 RenderSlasher / RenderCrestHopper / RenderSmallHopper /
        // RenderDoll / RenderMarionette）。
        EntityRendererRegistry.register(ModEntities.C_SLASHER, CancerRenderers.Slasher::new);
        EntityRendererRegistry.register(ModEntities.C_CREST_HOPPER, CancerRenderers.CrestHopper::new);
        EntityRendererRegistry.register(ModEntities.C_SMALL_HOPPER, CancerRenderers.SmallHopper::new);
        EntityRendererRegistry.register(ModEntities.C_DOLL, CancerRenderers.Doll::new);
        EntityRendererRegistry.register(ModEntities.C_MARIONETTE, CancerRenderers.Marionette::new);
        // 纳比史莱姆复用原版史莱姆渲染（与 1.12.2 一致）。
        EntityRendererRegistry.register(ModEntities.NABI, SlimeEntityRenderer::new);

        // 准确刷怪蛋复用目标实体的 SpawnEggItem 配色（需 fullAlpha，与原版 ItemColors 一致）。
        ColorProviderRegistry.ITEM.register((stack, tintIndex) -> {
            EntityType<?> entityType = AccurateSpawnerItem.getEntityType(stack);
            SpawnEggItem egg = SpawnEggItem.forEntity(entityType);
            int color = egg != null ? egg.getColor(tintIndex) : (tintIndex == 0 ? 0x000000 : 0xCCCCCC);
            return ColorHelper.Argb.fullAlpha(color);
        }, ModItems.ACCURATE_SPAWNER);

        // 炽天使弹丸（对应 1.12.2 RenderBullet）
        EntityRendererRegistry.register(ModEntities.HBR_PROJECTILE, HBRProjectileRenderer::new);

        // 头顶 DP 条（对应 1.12.2 RenderDP）
        DpBarRenderer.register();

        // DP HUD 客户端配置（Cloth Config）：读取 config/hbr_mc/dp-client.json，并注册打开界面的入口
        DpClientConfig.load();
        registerDpConfigEntry();

        // 其它物品沿用原版提示框外观。
        // 若想给"所有物品"统一换配色，去掉下面这行注释并改成你的颜色：
        // TooltipStyleManager.setStyle(TooltipStyle.ofSolidBorder(0xCC0B1A2A, 0xFF35D6FF));

        registerDebugOverrides();

        HBR_MC.LOGGER.info("Hello Fabric client!");
    }

    /**
     * 模组配置界面的入口（Cloth Config）：DP HUD + 进度（剧透开关）。
     *
     * <p>三种打开方式：默认按键 {@code K}（可在“控制”里改）、客户端命令 {@code /hbrconfig} 或 {@code /dpconfig}。
     */
    private static void registerDpConfigEntry() {
        KeyBinding openConfig = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.hbr_mc.config", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_K, "key.categories.hbr_mc"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openConfig.wasPressed()) {
                client.setScreen(HbrConfigScreen.create(client.currentScreen));
            }
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommandManager.literal("hbrconfig").executes(context -> {
                MinecraftClient client = MinecraftClient.getInstance();
                client.setScreen(HbrConfigScreen.create(client.currentScreen));
                return 1;
            }));
            // 旧名字保留，避免之前记成 /dpconfig 的玩家失效
            dispatcher.register(ClientCommandManager.literal("dpconfig").executes(context -> {
                MinecraftClient client = MinecraftClient.getInstance();
                client.setScreen(HbrConfigScreen.create(client.currentScreen));
                return 1;
            }));
        });
    }

    /**
     * 开发环境调试开关（正式打包不生效）：
     *
     * <pre>
     * gradlew runClient -DhbrMc.testItemStyle=minecraft:stone    # 让石头套用 SS 级配色
     * gradlew runClient -DhbrMc.testItemStyle=minecraft:stone -DhbrMc.testRarity=A
     * </pre>
     */
    private static void registerDebugOverrides() {
        String testItem = System.getProperty("hbrMc.testItemStyle");
        if (testItem == null || !FabricLoader.getInstance().isDevelopmentEnvironment()) {
            return;
        }

        Identifier id = Identifier.tryParse(testItem);
        Item item = id == null ? null : Registries.ITEM.get(id);
        if (item == null) {
            HBR_MC.LOGGER.warn("[调试] 未找到物品 {}，已忽略 hbrMc.testItemStyle", testItem);
            return;
        }

        String rarityName = System.getProperty("hbrMc.testRarity", "SS");
        EnumSeraphRarity rarity;
        try {
            rarity = EnumSeraphRarity.valueOf(rarityName);
        } catch (IllegalArgumentException e) {
            HBR_MC.LOGGER.warn("[调试] 未知稀有度 {}，改用 SS", rarityName);
            rarity = EnumSeraphRarity.SS;
        }

        TooltipStyleManager.setStyle(item, SeraphTooltipStyles.styleFor(rarity));
        HBR_MC.LOGGER.info("[调试] 已为 {} 套用 {} 级提示框配色", testItem, rarity);
    }
}

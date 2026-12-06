package com.hbr_mc.command;

import com.hbr_mc.config.HbrCommonConfig;
import com.mojang.brigadier.arguments.BoolArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.server.command.CommandManager;
import net.minecraft.text.Text;

/**
 * 服务端配置命令：{@code /hbr_mc spoilers [true|false]}。
 *
 * <p>权限等级 2（OP）。不带参数时只查询当前值；带参数时修改并写入
 * {@code config/hbr_mc/common.json}，专用服务器上用它在线切换，无需重启。
 */
public final class CommandHbrConfig {

    private CommandHbrConfig() {
    }

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(CommandManager.literal("hbr_mc")
                        .requires(source -> source.hasPermissionLevel(2))
                        .then(CommandManager.literal("spoilers")
                                .executes(context -> {
                                    boolean enabled = HbrCommonConfig.allowSpoilers();
                                    context.getSource().sendFeedback(
                                            () -> Text.translatable("command.hbr_mc.spoilers.query", enabled ? "on" : "off"),
                                            false);
                                    return 1;
                                })
                                .then(CommandManager.argument("enabled", BoolArgumentType.bool())
                                        .executes(context -> {
                                            boolean enabled = BoolArgumentType.getBool(context, "enabled");
                                            HbrCommonConfig.setAllowSpoilers(enabled);
                                            HbrCommonConfig.save();
                                            context.getSource().sendFeedback(
                                                    () -> Text.translatable("command.hbr_mc.spoilers.set", enabled ? "on" : "off"),
                                                    true);
                                            return 1;
                                        })))));
    }
}

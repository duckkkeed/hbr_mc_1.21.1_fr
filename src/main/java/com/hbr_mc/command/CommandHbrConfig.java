package com.hbr_mc.command;

import com.hbr_mc.config.HbrCommonConfig;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 服务端配置命令，权限等级 2（OP）：
 *
 * <pre>
 * /hbr_mc spoilers      [true|false]   # ALLOW_SPOILERS
 * /hbr_mc strict_shell  [true|false]   # STRICT_SHELL
 * /hbr_mc env_filter    [true|false]   # PLAYER_DP_FILTER_ENVIRONMENTAL
 * </pre>
 *
 * <p>不带参数时只查询当前值；带参数时修改并写入
 * {@code config/hbr_mc/common.json}，专用服务器上无需重启。
 */
public final class CommandHbrConfig {

    private CommandHbrConfig() {
    }

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(CommandManager.literal("hbr_mc")
                        .requires(source -> source.hasPermissionLevel(2))
                        .then(booleanOption("spoilers", "command.hbr_mc.spoilers",
                                HbrCommonConfig::allowSpoilers, HbrCommonConfig::setAllowSpoilers))
                        .then(booleanOption("strict_shell", "command.hbr_mc.strict_shell",
                                HbrCommonConfig::strictShell, HbrCommonConfig::setStrictShell))
                        .then(booleanOption("env_filter", "command.hbr_mc.env_filter",
                                HbrCommonConfig::playerDpFilterEnvironmental,
                                HbrCommonConfig::setPlayerDpFilterEnvironmental))));
    }

    /** 生成一个“查询 / 设置 + 落盘”的布尔选项子命令。 */
    private static LiteralArgumentBuilder<ServerCommandSource> booleanOption(
            String name, String translationKey, Supplier<Boolean> getter, Consumer<Boolean> setter) {
        return CommandManager.literal(name)
                .executes(context -> {
                    context.getSource().sendFeedback(
                            () -> Text.translatable(translationKey + ".query", onOff(getter.get())), false);
                    return 1;
                })
                .then(CommandManager.argument("enabled", BoolArgumentType.bool())
                        .executes(context -> {
                            boolean enabled = BoolArgumentType.getBool(context, "enabled");
                            setter.accept(enabled);
                            HbrCommonConfig.save();
                            context.getSource().sendFeedback(
                                    () -> Text.translatable(translationKey + ".set", onOff(enabled)), true);
                            return 1;
                        }));
    }

    private static String onOff(boolean value) {
        return value ? "on" : "off";
    }
}

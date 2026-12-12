package com.ansanr.info;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionLevel;

import java.util.List;

/**
 * /sanrvm —— 运行时动态修改 HotSpot 的 manageable -XX 参数。
 */
public final class SanrVmCommand implements ModInitializer {

    @Override
    public void onInitialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) -> {
            dispatcher.register(
                    Commands.literal("sanrvm")
                            .requires(source -> source.permissions().hasPermission(
                                    new Permission.HasCommandLevel(PermissionLevel.GAMEMASTERS)))
                            .then(Commands.literal("list").executes(ctx -> {
                                for (String line : VmOptions.list()) {
                                    ctx.getSource().sendSuccess(() -> Component.literal(line), false);
                                }
                                return 1;
                            }))
                            .then(Commands.literal("advise").executes(ctx -> {
                                for (String line : VmOptions.advise()) {
                                    ctx.getSource().sendSuccess(() -> Component.literal(line), false);
                                }
                                return 1;
                            }))
                            .then(Commands.literal("script").executes(ctx -> {
                                for (String line : LaunchScript.generate()) {
                                    ctx.getSource().sendSuccess(() -> Component.literal(line), false);
                                }
                                return 1;
                            }))
                            .then(Commands.literal("saved").executes(ctx -> {
                                for (String line : VmPersistence.listSaved()) {
                                    ctx.getSource().sendSuccess(() -> Component.literal(line), false);
                                }
                                return 1;
                            }))
                            .then(Commands.literal("set")
                                    .then(Commands.argument("name", StringArgumentType.word())
                                            .then(Commands.argument("value", StringArgumentType.greedyString())
                                                    .executes(ctx -> {
                                                        String name = StringArgumentType.getString(ctx, "name");
                                                        String value = StringArgumentType.getString(ctx, "value");
                                                        // 外星仔会休眠重启，set 即持久化，避免设置丢失
                                                        String result = VmPersistence.setAndSave(name, value);
                                                        ctx.getSource().sendSuccess(
                                                                () -> Component.literal(result), false);
                                                        return 1;
                                                    }))))
                            .then(Commands.literal("unsave")
                                    .then(Commands.argument("name", StringArgumentType.word())
                                            .executes(ctx -> {
                                                String name = StringArgumentType.getString(ctx, "name");
                                                String result = VmPersistence.unsave(name);
                                                ctx.getSource().sendSuccess(
                                                        () -> Component.literal(result), false);
                                                return 1;
                                            })))
            );
        });
        // 服务端启动 / 休眠唤醒后，自动重新应用已持久化的参数
        VmPersistence.applySaved();
    }
}

package com.ansanr.info;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionLevel;

import java.util.List;

/**
 * Sanr Info —— 服务端 JVM 参数与显卡型号查询。
 *
 * 只需装在服务端；开局域网时客户端与集成服务端同进程，
 * 读到的就是实际运行的服务端参数。
 */
public final class SanrInfo implements ModInitializer {

    @Override
    public void onInitialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) -> {
            dispatcher.register(
                    Commands.literal("sanrinfo")
                            .requires(source -> source.permissions().hasPermission(
                                    new Permission.HasCommandLevel(PermissionLevel.GAMEMASTERS)))
                            .executes(ctx -> {
                                List<String> lines = SystemInfo.collect();
                                for (String line : lines) {
                                    ctx.getSource().sendSuccess(() -> Component.literal(line), false);
                                }
                                return lines.size();
                            })
            );
        });
    }
}

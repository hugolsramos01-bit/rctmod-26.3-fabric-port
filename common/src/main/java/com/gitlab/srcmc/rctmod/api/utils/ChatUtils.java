/*
 * This file is part of Radical Cobblemon Trainers.
 * Copyright (c) 2026, HDainester, All rights reserved.
 * 
 * Radical Cobblemon Trainers can be redistributed and/or modified under the terms of the
 * Mod Community License (MCOML).
 * 
 * In short, you may share or modify the source code as you wish, as long as the
 * work stays under this license, and if you have modified the code, you must:
 * 
 *   (a) state your changes if you don't use an SVC like Git
 *   (b) list the original authors (as listed in the copyright at the top of
 *       this license)
 * 
 * When sharing binaries, you must adhere to a few more rules. Either:
 * 
 *   (a) your derivative work differs sufficiently from the original or
 *   (b) you have received written permission from all Project Owners
 * 
 * Radical Cobblemon Trainers is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the MCOML for more details.
 * 
 * You should have received a copy of the MCOML along with Radical Cobblemon Trainers.
 * If not, see <https://gitlab.com/srcmc/mcoml/-/blob/main/v1/license.txt>.
 */
package com.gitlab.srcmc.rctmod.api.utils;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

import com.gitlab.srcmc.rctapi.api.util.Text;
import com.gitlab.srcmc.rctmod.ModCommon;
import com.gitlab.srcmc.rctmod.api.RCTMod;
import com.gitlab.srcmc.rctmod.world.entities.TrainerMob;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.OutgoingChatMessage;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

public final class ChatUtils {
    private static Map<String, Text[]> defaultDialog = new HashMap<>();

    public static void initDefault(Map<String, Text[]> defaultDialog) {
        ChatUtils.defaultDialog = defaultDialog == null ? Map.of() : defaultDialog;
    }

    public static void reply(TrainerMob source, Player target, String... contexts) {
        var tmd = RCTMod.getInstance().getTrainerManager().getData(source);
        reply(source, target, context -> tmd.getDialog().get(context), contexts);
    }

    public static void reply(LivingEntity source, Player target, String... contexts) {
        reply(source, target, context -> ChatUtils.defaultDialog.get(context), contexts);
    }

    private static void reply(LivingEntity source, Player target, Function<String, Text[]> messagesFunc, String... contexts) {
        var config = RCTMod.getInstance().getServerConfig();

        for(var context : contexts) {
            var messages = messagesFunc.apply(context);

            if(messages != null) {
                if(messages.length > 0) {
                    if(source instanceof TrainerMob trainerMob) {
                        var text = messages[(target.getRandom().nextInt() & Integer.MAX_VALUE) % messages.length];
                        
                        if((config.showMessagesAsSpeechBubble() && trainerMob.addMessage(text.getTranslatable()) || (!config.showMessagesAsSpeechBubble() && config.showMessagesInChat()))) {
                            if(config.showMessagesInChat()) {
                                var message = PlayerChatMessage.system("").withUnsignedContent(text.getComponent());
                                if(target instanceof ServerPlayer player) {
                                    player.createCommandSourceStack().sendChatMessage(OutgoingChatMessage.create(message), false, ChatType.bind(ChatType.CHAT, source));
                                }
                            }
                        }
                    }

                    return;
                } else {
                    ModCommon.LOG.warn(String.format("Empty dialog context '%s'", context));
                    return;
                }
            }
        }

        ModCommon.LOG.warn(String.format("Invalid dialog contexts '%s'", String.valueOf(contexts)));
    }

    public static void replyRaw(LivingEntity source, Player target, Text text, Object... args) {
        var message = PlayerChatMessage.system("").withUnsignedContent(text.getComponent(args));
        if(target instanceof ServerPlayer player) {
            player.createCommandSourceStack().sendChatMessage(OutgoingChatMessage.create(message), false, ChatType.bind(ChatType.CHAT, source));
        }
    }

    public static void sendMessage(Player target, Text text, Object... args) {
        target.sendSystemMessage(text.getComponent(args));
    }

    public static void broadcastMessage(MinecraftServer server, Text text, int opLevel, Object... args) {
        server.getPlayerList().getPlayers().stream()
            .filter(pl -> hasPermissionLevel(pl.permissions(), opLevel))
            .forEach(pl -> sendMessage(pl, text, args));
    }

    public static void sendError(Player target, Text text, Object... args) {
        target.sendSystemMessage(text.getComponent(args).withStyle(ChatFormatting.RED));
    }

    public static void broadcastError(MinecraftServer server, Text text, int opLevel, Object... args) {
        server.getPlayerList().getPlayers().stream()
            .filter(pl -> hasPermissionLevel(pl.permissions(), opLevel))
            .forEach(pl -> sendError(pl, text, args));
    }

    public static void sendTitle(Player target, Text title, Text subtitle, Object... args) {
        if(target instanceof ServerPlayer player) {
            if(subtitle != null && !subtitle.isEmpty()) {
                player.connection.send(new ClientboundSetSubtitleTextPacket(subtitle.getComponent(args).withStyle(ChatFormatting.ITALIC)));
            }

            if(title == null) {
                title = Text.empty();
            }
            
            player.connection.send(new ClientboundSetTitleTextPacket(title.getComponent(args)));
        }
    }

    public static void sendActionbar(Player target, Text message, Object... args) {
        target.sendOverlayMessage(message.getComponent(args));
    }

    private static boolean hasPermissionLevel(PermissionSet permissions, int level) {
        return switch(level) {
            case 0 -> true;
            case 1 -> permissions.hasPermission(Permissions.COMMANDS_MODERATOR);
            case 2 -> permissions.hasPermission(Permissions.COMMANDS_GAMEMASTER);
            case 3 -> permissions.hasPermission(Permissions.COMMANDS_ADMIN);
            default -> permissions.hasPermission(Permissions.COMMANDS_OWNER);
        };
    }

    private ChatUtils() {}
}

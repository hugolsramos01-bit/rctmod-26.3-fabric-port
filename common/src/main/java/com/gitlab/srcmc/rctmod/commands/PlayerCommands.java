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
package com.gitlab.srcmc.rctmod.commands;

import java.io.ByteArrayOutputStream;
import java.net.MalformedURLException;
import java.net.URISyntaxException;
import java.net.URI;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import com.gitlab.srcmc.rctmod.ModCommon;
import com.gitlab.srcmc.rctmod.api.RCTMod;
import com.gitlab.srcmc.rctmod.api.data.pack.SeriesMetaData;
import com.gitlab.srcmc.rctmod.api.data.pack.TrainerType;
import com.gitlab.srcmc.rctmod.api.data.save.TrainerPlayerData;
import com.gitlab.srcmc.rctmod.api.data.sync.PlayerState;
import com.gitlab.srcmc.rctmod.api.service.SeriesManager;
import com.gitlab.srcmc.rctmod.api.utils.GraphUtils;
import com.gitlab.srcmc.rctmod.api.utils.LangKeys;
import com.gitlab.srcmc.rctmod.api.utils.GraphUtils.Format;
import com.gitlab.srcmc.rctmod.commands.arguments.TokenArgumentType;
import com.gitlab.srcmc.rctmod.commands.utils.SuggestionUtils;
import com.gitlab.srcmc.rctmod.network.BatchedPayloads;
import com.gitlab.srcmc.rctmod.network.utils.FileData;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mxgraph.util.mxXmlUtils;

import dev.architectury.networking.NetworkManager;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.player.Player;

public final class PlayerCommands {
    static Map<UUID, Thread> graphGenThreads = new HashMap<>(); // TODO: this will not reset until a server restart (in practice not really a concern)

    private PlayerCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(ModCommon.MOD_ID)
            .requires(css -> css.permissions().hasPermission(Permissions.COMMANDS_MODERATOR))
            .then(Commands.literal("player")
                .then(Commands.literal("get")
                    .then(Commands.literal("luck")
                        .executes(PlayerCommands::player_get_luck)
                        .then(Commands.argument("target", EntityArgument.player())
                            .executes(PlayerCommands::player_get_luck_target)))
                    .then(Commands.literal("series")
                        .executes(PlayerCommands::player_get_current_series)
                        .then(Commands.literal("completed")
                            .executes(PlayerCommands::player_get_completed_series))
                        .then(Commands.argument("target", EntityArgument.player())
                            .executes(PlayerCommands::player_get_current_series_target)
                            .then(Commands.literal("completed")
                                .executes(PlayerCommands::player_get_completed_series_target))))
                    .then(Commands.literal("progress")
                        .executes(PlayerCommands::player_get_progress)
                        .then(Commands.literal("graph")
                            .executes(PlayerCommands::player_get_progress_graph)
                            .then(Commands.argument("graph_flags", StringArgumentType.greedyString())
                                .suggests(SuggestionUtils::get_graph_flag_suggestions)
                                .executes(PlayerCommands::player_get_progress_graph)))
                        .then(Commands.argument("target", EntityArgument.player())
                            .executes(PlayerCommands::player_get_progress_target)
                            .then(Commands.literal("graph")
                                .executes(PlayerCommands::player_get_progress_graph)
                                .then(Commands.argument("graph_flags", StringArgumentType.greedyString())
                                    .suggests(SuggestionUtils::get_graph_flag_suggestions)
                                    .executes(PlayerCommands::player_get_progress_graph_target)))))
                    .then(Commands.literal("level_cap")
                        .executes(PlayerCommands::player_get_level_cap)
                        .then(Commands.argument("target", EntityArgument.player())
                            .executes(PlayerCommands::player_get_level_cap_target)))
                    .then(Commands.literal("defeats")
                        .then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("trainerId", StringArgumentType.string())
                            .suggests(SuggestionUtils::get_trainer_suggestions)
                            .executes(PlayerCommands::player_get_defeats)
                            .then(Commands.argument("target", EntityArgument.player())
                                .executes(PlayerCommands::player_get_defeats_target))))
                    .then(Commands.literal("type_defeats")
                        .then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("type", StringArgumentType.string())
                            .suggests(SuggestionUtils::get_type_suggestions)
                            .executes(PlayerCommands::player_get_type_defeats)
                            .then(Commands.argument("target", EntityArgument.player())
                                .executes(PlayerCommands::player_get_type_defeats_target)))))
                .then(Commands.literal("add")
                    .requires(css -> css.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                    .then(Commands.literal("progress")
                        .then(Commands.literal("before")
                            .then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("trainerId", StringArgumentType.string())
                                .suggests(SuggestionUtils::get_progress_trainer_suggestions)
                                .executes(PlayerCommands::player_add_progress_before)))
                        .then(Commands.literal("after")
                            .then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("trainerId", StringArgumentType.string())
                                .suggests(SuggestionUtils::get_progress_trainer_suggestions)
                                .executes(PlayerCommands::player_add_progress_after)))
                        .then(Commands.argument("targets", EntityArgument.players())
                            .then(Commands.literal("before")
                                .then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("trainerId", StringArgumentType.string())
                                    .suggests(SuggestionUtils::get_progress_trainer_suggestions)
                                    .executes(PlayerCommands::player_add_progress_targets_before)))
                            .then(Commands.literal("after")
                                .then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("trainerId", StringArgumentType.string())
                                    .suggests(SuggestionUtils::get_progress_trainer_suggestions)
                                    .executes(PlayerCommands::player_add_progress_targets_after))))))
                .then(Commands.literal("set")
                    .requires(css -> css.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                    .then(Commands.literal("series")
                        .then(Commands.argument("seriesId", TokenArgumentType.token())
                            .suggests(SuggestionUtils::get_series_suggestions)
                            .executes(PlayerCommands::player_set_current_series)
                            .then(Commands.literal("completed")
                                .then(Commands.argument("count", IntegerArgumentType.integer(0))
                                    .executes(PlayerCommands::player_set_completed_series)))
                            .then(Commands.argument("targets", EntityArgument.players())
                                .executes(PlayerCommands::player_set_current_series_targets)
                                .then(Commands.literal("completed")
                                    .then(Commands.argument("count", IntegerArgumentType.integer(0))
                                        .executes(PlayerCommands::player_set_completed_series_targets))))))
                    .then(Commands.literal("progress")
                        .then(Commands.literal("before")
                            .then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("trainerId", StringArgumentType.string())
                                .suggests(SuggestionUtils::get_progress_trainer_suggestions)
                                .executes(PlayerCommands::player_set_progress_before)))
                        .then(Commands.literal("after")
                            .then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("trainerId", StringArgumentType.string())
                                .suggests(SuggestionUtils::get_progress_trainer_suggestions)
                                .executes(PlayerCommands::player_set_progress_after)))
                        .then(Commands.argument("targets", EntityArgument.players())
                            .then(Commands.literal("before")
                                .then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("trainerId", StringArgumentType.string())
                                    .suggests(SuggestionUtils::get_progress_trainer_suggestions)
                                    .executes(PlayerCommands::player_set_progress_targets_before)))
                            .then(Commands.literal("after")
                                .then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("trainerId", StringArgumentType.string())
                                    .suggests(SuggestionUtils::get_progress_trainer_suggestions)
                                    .executes(PlayerCommands::player_set_progress_targets_after)))))
                    .then(Commands.literal("defeats")
                        .then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("trainerId", TokenArgumentType.token())
                            .suggests(SuggestionUtils::get_trainer_suggestions_bulk)
                            .then(Commands.argument("value", IntegerArgumentType.integer(0))
                                .executes(PlayerCommands::player_set_defeats_value))
                            .then(Commands.argument("targets", EntityArgument.players())
                                .then(Commands.argument("value", IntegerArgumentType.integer(0))
                                    .executes(PlayerCommands::player_set_defeats_targets_value)))))
                )));
    }

    private static int player_get_luck(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if(context.getSource().getEntity() instanceof Player player) {
            var bsw = getluck(player);
            context.getSource().sendSuccess(() -> Component.literal(bsw), false);
            return 0;
        }
        
        context.getSource().sendFailure(Component.translatable(LangKeys.COMMANDS_ERRORS_CALLER_NOT_A_PLAYER));
        return -1;
    }

    private static int player_get_luck_target(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var player = EntityArgument.getPlayer(context, "target");
        var bsw = getluck(player);
        context.getSource().sendSuccess(() -> Component.literal(bsw), false);
        return 0;
    }

    private static String getluck(Player player) {
        var tpd = RCTMod.getInstance().getTrainerManager().getData(player);
        var sm = RCTMod.getInstance().getSeriesManager();
        return String.format("%d/%.4f",
            tpd.getCompletedSeries().entrySet().stream().map(e -> sm.getGraph(e.getKey()).getMetaData().difficulty() * e.getValue()).reduce(0, (a, b) -> a + b),
            tpd.getBonusLuck((int)(player.getLuck() * SeriesMetaData.MAX_DIFFICULTY)));
    }

    private static int player_get_current_series_target(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var player = EntityArgument.getPlayer(context, "target");
        context.getSource().sendSuccess(() -> Component.literal(RCTMod.getInstance().getTrainerManager().getData(player).getCurrentSeries()), false);
        return 0;
    }

    public static int player_get_current_series(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if(context.getSource().getEntity() instanceof Player player) {
            context.getSource().sendSuccess(() -> Component.literal(RCTMod.getInstance().getTrainerManager().getData(player).getCurrentSeries()), false);
            return 0;
        }
        
        context.getSource().sendFailure(Component.translatable(LangKeys.COMMANDS_ERRORS_CALLER_NOT_A_PLAYER));
        return -1;
    }

    private static int player_get_completed_series(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if(context.getSource().getEntity() instanceof Player player) {
            var it = RCTMod.getInstance().getTrainerManager().getData(player).getCompletedSeries().entrySet().iterator();
            var sb = new StringBuilder();
            sb.append('[');
            
            if(it.hasNext()) {
                var e = it.next();
                sb.append(e.getKey()).append(':').append(e.getValue());
            }
            
            while(it.hasNext()) {
                var e = it.next();
                sb.append(", ").append(e.getKey()).append(':').append(e.getValue());
            }

            sb.append(']');
            context.getSource().sendSuccess(() -> Component.literal(String.valueOf(sb.toString())), false);
            return 0;
        }
        
        context.getSource().sendFailure(Component.translatable(LangKeys.COMMANDS_ERRORS_CALLER_NOT_A_PLAYER));
        return -1;
    }

    private static int player_get_completed_series_target(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var player = EntityArgument.getPlayer(context, "target");
        var it = RCTMod.getInstance().getTrainerManager().getData(player).getCompletedSeries().entrySet().iterator();
        var sb = new StringBuilder();
        sb.append('[');
        
        if(it.hasNext()) {
            var e = it.next();
            sb.append(e.getKey()).append(':').append(e.getValue());
        }
        
        while(it.hasNext()) {
            var e = it.next();
            sb.append(", ").append(e.getKey()).append(':').append(e.getValue());
        }

        sb.append(']');
        context.getSource().sendSuccess(() -> Component.literal(String.valueOf(sb.toString())), false);
        return 0;
    }

    private static int player_get_progress(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if(context.getSource().getEntity() instanceof Player player) {
            var it = RCTMod.getInstance().getTrainerManager().getData(player).getDefeatedTrainerIds().stream().iterator();
            var sb = new StringBuilder();
            sb.append('[');
            
            if(it.hasNext()) {
                sb.append(it.next());
            }
            
            while(it.hasNext()) {
                sb.append(", ").append(it.next());
            }

            sb.append(']');
            context.getSource().sendSuccess(() -> Component.literal(String.valueOf(sb.toString())), false);
            return 0;
        }
        
        context.getSource().sendFailure(Component.translatable(LangKeys.COMMANDS_ERRORS_CALLER_NOT_A_PLAYER));
        return -1;
    }

    private static int player_get_progress_target(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var player = EntityArgument.getPlayer(context, "target");
        var it = RCTMod.getInstance().getTrainerManager().getData(player).getDefeatedTrainerIds().stream().iterator();
        var sb = new StringBuilder();
        sb.append('[');
        
        if(it.hasNext()) {
            sb.append(it.next());
        }
        
        while(it.hasNext()) {
            sb.append(", ").append(it.next());
        }

        sb.append(']');
        context.getSource().sendSuccess(() -> Component.literal(String.valueOf(sb.toString())), false);
        return 0;
    }

    private static int player_get_progress_graph(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if(context.getSource().getEntity() instanceof Player player) {
            get_progress_graph(context, player);
            return 0;
        }
        
        context.getSource().sendFailure(Component.translatable(LangKeys.COMMANDS_ERRORS_CALLER_NOT_A_PLAYER));
        return -1;
    }

    private static int player_get_progress_graph_target(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        get_progress_graph(context, EntityArgument.getPlayer(context, "target"));
        return 0;
    }

    private static void get_progress_graph(CommandContext<CommandSourceStack> context, Player player) {
        var tpd = RCTMod.getInstance().getTrainerManager().getData(player);
        var flagStr = "";
        var flags = 0;

        try {
            flagStr = StringArgumentType.getString(context, "graph_flags");
        } catch(IllegalArgumentException e) {
            // ignore: default = "" 
        }

        if(!flagStr.isEmpty()) {
            flags = SuggestionUtils.getGraphFlags(flagStr);
        }
        
        var includeDefeated = (flags & SuggestionUtils.GF_DEFEATED_FALSE) == 0;
        var includeOptionals = (flags & SuggestionUtils.GF_OPTIONALS_FALSE) == 0;
        var includeSingles = (flags & SuggestionUtils.GF_SINGLES_FALSE) == 0 && (flags & SuggestionUtils.GF_SINGLES_TRUE) != 0;
        var format = (flags & SuggestionUtils.GF_FORMAT_PNG) != 0 ? Format.PNG : ((flags & SuggestionUtils.GF_FORMAT_SVG) != 0 ? Format.SVG : Format.UML);
        var graph = RCTMod.getInstance().getSeriesManager().getGraph(tpd.getCurrentSeries());
        var prevThread = graphGenThreads.get(player.getUUID());
        var nextThread = new Thread(() -> {
            try {
                if(prevThread != null) {
                    prevThread.interrupt();
                    prevThread.join();
                }
                
                player.level().getServer().execute(() -> context.getSource().sendSystemMessage(Component.translatable(LangKeys.COMMANDS_FEEDBACK_GENERATING_GRAPH)));

                var subGraph = includeDefeated
                    ? graph.getRemaining(includeOptionals, includeSingles)
                    : graph.getRemaining(tpd.getDefeatedTrainerIds(), includeOptionals, includeSingles);                

                switch (format) {
                    case PNG:
                        var img = GraphUtils.generateImage(PlayerState.get(player), subGraph, tpd.getCurrentSeries(), true);
                        var buf = new ByteArrayOutputStream();
                        ImageIO.write(img, "png", buf);
                        var pngBytes = buf.toByteArray();
                        var pngPls = BatchedPayloads.FILE_DOWNLOAD.payloads(new FileData(getPath(player, tpd, "png"), pngBytes).encode());
                        player.level().getServer().execute(() -> Stream.of(pngPls).forEach(p -> NetworkManager.sendToPlayer((ServerPlayer)player, p)));
                        break;
                    case SVG:
                        var docs = GraphUtils.generateSVG(PlayerState.get(player), subGraph, tpd.getCurrentSeries(), true);
                        var svgBytes = mxXmlUtils.getXml(docs).getBytes();
                        var svgPls = BatchedPayloads.FILE_DOWNLOAD.payloads(new FileData(getPath(player, tpd, "svg"), svgBytes).encode());
                        player.level().getServer().execute(() -> Stream.of(svgPls).forEach(p -> NetworkManager.sendToPlayer((ServerPlayer)player, p)));
                        break;
                    default: // UML
                        try  {
                            var uri = GraphUtils.generate((ServerPlayer)player, subGraph, Format.UML, true);
            
                            player.level().getServer().execute(() -> {
                                try {
                                    var url = uri.toURL();

                                    context.getSource().sendSuccess(() -> Component.translatable(LangKeys.COMMANDS_FEEDBACK_SERIES_GRAPH, player.getDisplayName().getString(), graph.getMetaData().title().getComponent().getString())
                                        .append(Component.literal(" "))
                                        .append(Component.literal(uri.getPath()).setStyle(Style.EMPTY
                                            .applyFormats(ChatFormatting.UNDERLINE, ChatFormatting.GREEN)
                                            .withHoverEvent(new HoverEvent.ShowText(Component.translatable(LangKeys.COMMANDS_FEEDBACK_CLICK_LINK)))
                                            .withClickEvent(new ClickEvent.OpenUrl(URI.create(url.toString()))))), false);
                                } catch(MalformedURLException | IllegalArgumentException e) {
                                    ModCommon.LOG.error(e.getMessage(), e);
                                    context.getSource().sendFailure(Component.literal(e.getMessage()));
                                }
                            });
                        } catch(URISyntaxException e) {
                            ModCommon.LOG.error(e.getMessage(), e);
                            context.getSource().sendFailure(Component.literal(e.getMessage()));
                        }

                        break;
                }
            } catch(InterruptedException e) {
                if(prevThread != null) {
                    prevThread.interrupt();

                    try {
                        prevThread.join();
                    } catch (InterruptedException _e) {
                        // no op
                    }
                }

                player.level().getServer().execute(() -> context.getSource().sendFailure(Component.translatable(LangKeys.COMMANDS_ERRORS_DOWNLOAD_INTERRUPTED)));
            } catch(Exception e) {
                player.level().getServer().execute(() -> {
                    ModCommon.LOG.error(e.getMessage(), e);
                    context.getSource().sendFailure(Component.literal(e.getMessage()));
                });
            }
        });

        graphGenThreads.put(player.getUUID(), nextThread);
        nextThread.start();
    }
    
    private static String getPath(Player player, TrainerPlayerData tpd, String suffix) {
        return String.format("%s-graphs/%s-%s-%s.%s", ModCommon.MOD_ID, player.getName().getString().toLowerCase().replace(" ", "_"), tpd.getCurrentSeries(), LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")), suffix);
    }

    private static int player_get_level_cap(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if(context.getSource().getEntity() instanceof Player player) {
            var level_cap = RCTMod.getInstance().getTrainerManager().getData(player).getLevelCap();
            context.getSource().sendSuccess(() -> Component.literal(String.valueOf(level_cap)), false);
            return level_cap;
        }
        
        context.getSource().sendFailure(Component.translatable(LangKeys.COMMANDS_ERRORS_CALLER_NOT_A_PLAYER));
        return -1;
    }

    private static int player_get_level_cap_target(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var player = EntityArgument.getPlayer(context, "target");
        var level_cap = RCTMod.getInstance().getTrainerManager().getData(player).getLevelCap();
        context.getSource().sendSuccess(() -> Component.literal(String.valueOf(level_cap)), false);
        return level_cap;
    }

    private static int player_get_defeats(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if(context.getSource().getEntity() instanceof Player player) {
            try {
                var trainerId = context.getArgument("trainerId", String.class);
                var count = RCTMod.getInstance().getTrainerManager().getBattleMemory((ServerLevel)player.level(), trainerId).getDefeatByCount(trainerId, player);
                context.getSource().sendSuccess(() -> Component.literal(String.valueOf(count)), false);
                return count;
            } catch(IllegalArgumentException e) {
                context.getSource().sendFailure(Component.literal(e.getMessage()));
            }
        } else {
            context.getSource().sendFailure(Component.translatable(LangKeys.COMMANDS_ERRORS_CALLER_NOT_A_PLAYER));
        }

        return -1;
    }

    private static int player_get_defeats_target(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        try {
            var trainerId = context.getArgument("trainerId", String.class);
            var player = EntityArgument.getPlayer(context, "target");
            var count = RCTMod.getInstance().getTrainerManager().getBattleMemory((ServerLevel)player.level(), trainerId).getDefeatByCount(trainerId, player);
            context.getSource().sendSuccess(() -> Component.literal(String.valueOf(count)), false);
            return count;
        } catch(IllegalArgumentException e) {
            context.getSource().sendFailure(Component.literal(e.getMessage()));
            return - 1;
        }
    }

    private static int player_get_type_defeats(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if(context.getSource().getEntity() instanceof Player player) {
            try {
                var level = (ServerLevel)player.level();
                var type = TrainerType.valueOf(context.getArgument("type", String.class));
                var tm = RCTMod.getInstance().getTrainerManager();
                var count = tm.getAllData().filter(e -> e.getValue().getType().equals(type))
                    .map(e -> tm.getBattleMemory(level, e.getKey()).getDefeatByCount(e.getKey(), player))
                    .reduce(0, (a, b) -> a + b);

                context.getSource().sendSuccess(() -> Component.literal(String.valueOf(count)), false);
                return (int)count;
            } catch(IllegalArgumentException e) {
                context.getSource().sendFailure(Component.literal(e.getMessage()));
            }
        } else {
            context.getSource().sendFailure(Component.translatable(LangKeys.COMMANDS_ERRORS_CALLER_NOT_A_PLAYER));
        }

        return -1;
    }

    private static int player_get_type_defeats_target(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        try {
            var type = TrainerType.valueOf(context.getArgument("type", String.class));
            var player = EntityArgument.getPlayer(context, "target");
            var level = (ServerLevel)player.level();
            var tm = RCTMod.getInstance().getTrainerManager();
            var count = tm.getAllData().filter(e -> e.getValue().getType().equals(type))
                .map(e -> tm.getBattleMemory(level, e.getKey()).getDefeatByCount(e.getKey(), player))
                .reduce(0, (a, b) -> a + b);

            context.getSource().sendSuccess(() -> Component.literal(String.valueOf(count)), false);
            return (int)count;
        } catch(IllegalArgumentException e) {
            context.getSource().sendFailure(Component.literal(e.getMessage()));
            return - 1;
        }
    }

    private static int player_set_completed_series(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if(context.getSource().getEntity() instanceof Player player) {
            var seriesid = StringArgumentType.getString(context, "seriesId");

            if(seriesid.equals(SeriesManager.EMPTY_SERIES_ID)) {
                context.getSource().sendFailure(Component.translatable(LangKeys.COMMANDS_ERRORS_EMPTY_SERIES));
                return -1;
            }

            var count = IntegerArgumentType.getInteger(context, "count");
            var tpd = RCTMod.getInstance().getTrainerManager().getData(player);
            var current = tpd.getCompletedSeries().getOrDefault(seriesid, 0);
            tpd.addSeriesCompletion(seriesid, count - current);
            return 0;
        }
        
        context.getSource().sendFailure(Component.translatable(LangKeys.COMMANDS_ERRORS_CALLER_NOT_A_PLAYER));
        return -1;
    }

    private static int player_set_completed_series_targets(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var seriesid = StringArgumentType.getString(context, "seriesId");
        var count = IntegerArgumentType.getInteger(context, "count");

        if(seriesid.equals(SeriesManager.EMPTY_SERIES_ID)) {
            context.getSource().sendFailure(Component.translatable(LangKeys.COMMANDS_ERRORS_EMPTY_SERIES));
            return -1;
        }

        for(var player : EntityArgument.getPlayers(context, "targets")) {
            var tpd = RCTMod.getInstance().getTrainerManager().getData(player);
            var current = tpd.getCompletedSeries().getOrDefault(seriesid, 0);
            tpd.addSeriesCompletion(seriesid, count - current);
        }

        return 0;
    }

    private static int player_set_current_series(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if(context.getSource().getEntity() instanceof Player player) {
            var seriesid = StringArgumentType.getString(context, "seriesId");
            seriesid = seriesid.equals(SeriesManager.EMPTY_SERIES_ID) ? "" : seriesid;
            RCTMod.getInstance().getTrainerManager().getData(player).setCurrentSeries(seriesid);
            return 0;
        }
        
        context.getSource().sendFailure(Component.translatable(LangKeys.COMMANDS_ERRORS_CALLER_NOT_A_PLAYER));
        return -1;
    }

    private static int player_set_current_series_targets(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var seriesid = StringArgumentType.getString(context, "seriesId");
        seriesid = seriesid.equals(SeriesManager.EMPTY_SERIES_ID) ? "" : seriesid;

        for(var player : EntityArgument.getPlayers(context, "targets")) {
            RCTMod.getInstance().getTrainerManager().getData(player).setCurrentSeries(seriesid);
        }
        
        return 0;
    }

    private static int player_set_progress_before(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if(context.getSource().getEntity() instanceof Player player) {
            var trainerId = StringArgumentType.getString(context, "trainerId");
            var tm = RCTMod.getInstance().getTrainerManager();
            var tmd = tm.getData(trainerId);

            if(tmd != null) {
                var tpd = tm.getData(player);
                tpd.removeProgressDefeats();
                var visited = new HashSet<String>();
                tmd.getMissingRequirements(Set.of()).filter(tid -> tm.getData(tid).isOfSeries(tpd.getCurrentSeries())).forEach(tid -> PlayerCommands.add_progress(tpd, tid, visited));
            }

            return 0;
        }
        
        context.getSource().sendFailure(Component.translatable(LangKeys.COMMANDS_ERRORS_CALLER_NOT_A_PLAYER));
        return -1;
    }

    private static int player_add_progress_before(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if(context.getSource().getEntity() instanceof Player player) {
            var trainerId = StringArgumentType.getString(context, "trainerId");
            var tm = RCTMod.getInstance().getTrainerManager();
            var tmd = tm.getData(trainerId);

            if(tmd != null) {
                var tpd = tm.getData(player);
                var visited = new HashSet<String>();
                tmd.getMissingRequirements(Set.of()).filter(tid -> tm.getData(tid).isOfSeries(tpd.getCurrentSeries())).forEach(tid -> PlayerCommands.add_progress(tpd, tid, visited));
            }

            return 0;
        }
        
        context.getSource().sendFailure(Component.translatable(LangKeys.COMMANDS_ERRORS_CALLER_NOT_A_PLAYER));
        return -1;
    }

    private static int player_set_progress_after(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if(context.getSource().getEntity() instanceof Player player) {
            var trainerId = StringArgumentType.getString(context, "trainerId");
            var tm = RCTMod.getInstance().getTrainerManager();
            var tmd = tm.getData(trainerId);

            if(tmd != null) {
                var tpd = RCTMod.getInstance().getTrainerManager().getData(player);
                tpd.removeProgressDefeats();
                PlayerCommands.add_progress(tpd, trainerId, new HashSet<>());
            }

            return 0;
        }
        
        context.getSource().sendFailure(Component.translatable(LangKeys.COMMANDS_ERRORS_CALLER_NOT_A_PLAYER));
        return -1;
    }

    private static int player_add_progress_after(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if(context.getSource().getEntity() instanceof Player player) {
            var trainerId = StringArgumentType.getString(context, "trainerId");
            var tm = RCTMod.getInstance().getTrainerManager();
            var tmd = tm.getData(trainerId);

            if(tmd != null) {
                var tpd = RCTMod.getInstance().getTrainerManager().getData(player);
                PlayerCommands.add_progress(tpd, trainerId, new HashSet<>());
            }

            return 0;
        }
        
        context.getSource().sendFailure(Component.translatable(LangKeys.COMMANDS_ERRORS_CALLER_NOT_A_PLAYER));
        return -1;
    }

    private static int player_set_progress_targets_before(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var targets = EntityArgument.getPlayers(context, "targets");
        var trainerId = StringArgumentType.getString(context, "trainerId");
        var tm = RCTMod.getInstance().getTrainerManager();

        for(var player : targets) {
            var tmd = tm.getData(trainerId);

            if(tmd != null) {
                var tpd = tm.getData(player);
                tpd.removeProgressDefeats();
                var visited = new HashSet<String>();
                tmd.getMissingRequirements(Set.of()).filter(tid -> tm.getData(tid).isOfSeries(tpd.getCurrentSeries())).forEach(tid -> PlayerCommands.add_progress(tpd, tid, visited));
            }
        }
        
        return 0;
    }

    private static int player_add_progress_targets_before(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var targets = EntityArgument.getPlayers(context, "targets");
        var trainerId = StringArgumentType.getString(context, "trainerId");
        var tm = RCTMod.getInstance().getTrainerManager();

        for(var player : targets) {
            var tmd = tm.getData(trainerId);

            if(tmd != null) {
                var tpd = tm.getData(player);
                var visited = new HashSet<String>();
                tmd.getMissingRequirements(Set.of()).filter(tid -> tm.getData(tid).isOfSeries(tpd.getCurrentSeries())).forEach(tid -> PlayerCommands.add_progress(tpd, tid, visited));
            }
        }
        
        return 0;
    }

    private static int player_set_progress_targets_after(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var targets = EntityArgument.getPlayers(context, "targets");
        var trainerId = StringArgumentType.getString(context, "trainerId");
        var tm = RCTMod.getInstance().getTrainerManager();

        for(var player : targets) {
            var tmd = tm.getData(trainerId);

            if(tmd != null) {
                var tpd = RCTMod.getInstance().getTrainerManager().getData(player);
                tpd.removeProgressDefeats();
                PlayerCommands.add_progress(tpd, trainerId, new HashSet<>());
            }
        }
        
        return 0;
    }

    private static int player_add_progress_targets_after(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var targets = EntityArgument.getPlayers(context, "targets");
        var trainerId = StringArgumentType.getString(context, "trainerId");
        var tm = RCTMod.getInstance().getTrainerManager();

        for(var player : targets) {
            var tmd = tm.getData(trainerId);

            if(tmd != null) {
                var tpd = RCTMod.getInstance().getTrainerManager().getData(player);
                PlayerCommands.add_progress(tpd, trainerId, new HashSet<>());
            }
        }
        
        return 0;
    }

    private static int player_set_defeats_value(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if(context.getSource().getEntity() instanceof Player player) {
            try {
                var trainerId = context.getArgument("trainerId", String.class);
                var count = IntegerArgumentType.getInteger(context, "value");
                var tm = RCTMod.getInstance().getTrainerManager();
                var level = (ServerLevel)player.level();

                if(!SuggestionUtils.executeBulk(trainerId, data -> data.map(e -> e.getKey()).forEach(tid -> tm.getBattleMemory(level, tid).setDefeatedBy(tid, player, count)))) {
                    tm.getBattleMemory(level, trainerId).setDefeatedBy(trainerId, player, count);
                }

                return count;
            } catch(IllegalArgumentException e) {
                context.getSource().sendFailure(Component.literal(e.getMessage()));
            }
        } else {
            context.getSource().sendFailure(Component.translatable(LangKeys.COMMANDS_ERRORS_CALLER_NOT_A_PLAYER));
        }

        return -1;
    }

    private static int player_set_defeats_targets_value(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        try {
            var trainerId = context.getArgument("trainerId", String.class);
            var targets = EntityArgument.getPlayers(context, "targets");
            var count = IntegerArgumentType.getInteger(context, "value");
            var tm = RCTMod.getInstance().getTrainerManager();
            var bulk = SuggestionUtils.executeBulk(trainerId, data -> {
                for(var player : targets) {
                    var level = (ServerLevel)player.level();

                    data.map(e -> e.getKey()).forEach(tid -> {
                        tm.getBattleMemory(level, tid).setDefeatedBy(tid, player, count);
                    });
                }
            });

            if(!bulk) {
                for(var player : targets) {
                    var level = (ServerLevel)player.level();
                    tm.getBattleMemory(level, trainerId).setDefeatedBy(trainerId, player, count);
                }
            }

            return count;
        } catch(IllegalArgumentException e) {
            context.getSource().sendFailure(Component.literal(e.getMessage()));
            return -1;
        }
    }

    private static void add_progress(TrainerPlayerData tpd, String trainerId, Set<String> visited) {
        if(!visited.contains(trainerId)) {
            visited.add(trainerId);

            var tm = RCTMod.getInstance().getTrainerManager();
            var tmd = tm.getData(trainerId);
            tmd.getMissingRequirements(Set.of()).filter(tid -> tm.getData(tid).isOfSeries(tpd.getCurrentSeries())).forEach(tid -> PlayerCommands.add_progress(tpd, tid, visited));
            tpd.addProgressDefeat(trainerId);
        }
    }
}

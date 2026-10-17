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

import java.util.Collections;
import java.util.Set;
import com.gitlab.srcmc.rctmod.ModCommon;
import com.gitlab.srcmc.rctmod.api.RCTMod;
import com.gitlab.srcmc.rctmod.api.utils.LangKeys;
import com.gitlab.srcmc.rctmod.commands.utils.SuggestionUtils;
import com.gitlab.srcmc.rctmod.world.entities.TrainerMob;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.CompoundTagArgument;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.commands.SummonCommand;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public class TrainerCommands {
    private TrainerCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(ModCommon.MOD_ID)
            .requires(css -> css.permissions().hasPermission(Permissions.COMMANDS_MODERATOR))
            .then(Commands.literal("trainer")
                .then(Commands.literal("unregister_persistent")
                    .requires(css -> css.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                    .then(Commands.argument("mobUUID", StringArgumentType.string())
                        .executes(TrainerCommands::mob_unregister_persistent)))
                .then(Commands.literal("spawn_for")
                    .requires(css -> css.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                    .executes(TrainerCommands::mob_spawn_for)
                    .then(Commands.argument("target", EntityArgument.player())
                        .executes(TrainerCommands::mob_spawn_for_target)))
                .then(Commands.literal("summon")
                    .requires(css -> css.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                    .then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("trainer", StringArgumentType.string())
                        .suggests(SuggestionUtils::get_trainer_suggestions)
                        .executes(TrainerCommands::mob_summon_trainer)
                        .then(Commands.argument("nbt", CompoundTagArgument.compoundTag())
                            .executes(TrainerCommands::mob_summon_trainer))
                        .then(Commands.argument("at", BlockPosArgument.blockPos())
                            .executes(TrainerCommands::mob_summon_trainer_at)
                            .then(Commands.argument("nbt", CompoundTagArgument.compoundTag())
                                .executes(TrainerCommands::mob_summon_trainer_at)))))
                .then(Commands.literal("summon_persistent")
                    .requires(css -> css.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                    .then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("trainer", StringArgumentType.string())
                        .suggests(SuggestionUtils::get_trainer_suggestions)
                        .executes(TrainerCommands::mob_summon_persistent_trainer)
                        .then(Commands.argument("nbt", CompoundTagArgument.compoundTag())
                            .executes(TrainerCommands::mob_summon_persistent_trainer))
                        .then(Commands.argument("at", BlockPosArgument.blockPos())
                            .executes(TrainerCommands::mob_summon_persistent_trainer_at)
                            .then(Commands.argument("nbt", CompoundTagArgument.compoundTag())
                                .executes(TrainerCommands::mob_summon_persistent_trainer_at)))))
                .then(Commands.literal("get")
                    .then(Commands.literal("type")
                        .then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("trainer", StringArgumentType.string())
                            .suggests(SuggestionUtils::get_trainer_suggestions)
                            .executes(TrainerCommands::mob_get_type)))
                    .then(Commands.literal("max_trainer_wins")
                        .then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("trainer", StringArgumentType.string())
                            .suggests(SuggestionUtils::get_trainer_suggestions)
                            .executes(TrainerCommands::mob_get_max_trainer_wins)))
                    .then(Commands.literal("max_trainer_defeats")
                        .then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("trainer", StringArgumentType.string())
                            .suggests(SuggestionUtils::get_trainer_suggestions)
                            .executes(TrainerCommands::mob_get_max_trainer_defeats)))
                    .then(Commands.literal("reward_level_cap")
                        .then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("trainer", StringArgumentType.string())
                            .suggests(SuggestionUtils::get_trainer_suggestions)
                            .then(Commands.argument("player", EntityArgument.player())
                                .executes(TrainerCommands::mob_get_reward_level_cap))))
                    .then(Commands.literal("required_level_cap")
                        .then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("trainer", StringArgumentType.string())
                            .suggests(SuggestionUtils::get_trainer_suggestions)
                            .then(Commands.argument("player", EntityArgument.player())
                                .executes(TrainerCommands::mob_get_required_level_cap))))
                    .then(Commands.literal("required_defeats")
                        .then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("trainer", StringArgumentType.string())
                            .suggests(SuggestionUtils::get_trainer_suggestions)
                            .executes(TrainerCommands::mob_get_required_defeats)))
                    .then(Commands.literal("required_series")
                        .then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("trainer", StringArgumentType.string())
                            .suggests(SuggestionUtils::get_trainer_suggestions)
                            .executes(TrainerCommands::mob_get_required_series)))
        )));
    }

    private static <T> T getOrNull(CommandContext<CommandSourceStack> context, String key, Class<T> clazz) {
        try {
            return context.getArgument(key, clazz);
        } catch(IllegalArgumentException e) {
            return null;
        }
    }

    private static TrainerMob summonTrainer(CommandSourceStack css, String id, Vec3 pos, CompoundTag nbt) throws CommandSyntaxException {
        if(nbt == null) {
            nbt = new CompoundTag();
        } else {
            nbt.remove("TrainerId"); // should not be set this way
        }

        var reg = BuiltInRegistries.ENTITY_TYPE;
        var ref = reg.getOrThrow(reg.getResourceKey(TrainerMob.getEntityType()).orElseThrow());
        var mob = (TrainerMob)SummonCommand.createEntity(css, ref, pos, nbt, false);
        mob.setTrainerId(id);

        return mob;
    }

    private static int mob_summon_trainer(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if(context.getSource().getEntity() instanceof Player player) {
            try {
            RCTMod.getInstance().getTrainerSpawner().register(summonTrainer(context.getSource(), context.getArgument("trainer", String.class), Vec3.atCenterOf(player.blockPosition().above()).add(0, -0.5, 0), getOrNull(context, "nbt", CompoundTag.class)));
            } catch(Exception e) {
                ModCommon.LOG.error(e.getMessage(), e);
            }

            return 0;
        }
        
        context.getSource().sendFailure(Component.translatable(LangKeys.COMMANDS_ERRORS_CALLER_NOT_A_PLAYER));
        return -1;
    }

    private static int mob_summon_trainer_at(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        RCTMod.getInstance().getTrainerSpawner().register(summonTrainer(context.getSource(), context.getArgument("trainer", String.class), Vec3.atCenterOf(BlockPosArgument.getSpawnablePos(context, "at")).add(0, -0.5, 0), getOrNull(context, "nbt", CompoundTag.class)));
        return 0;
    }

    private static int mob_summon_persistent_trainer(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if(context.getSource().getEntity() instanceof Player player) {
            try {
                var mob = summonTrainer(context.getSource(), context.getArgument("trainer", String.class), Vec3.atCenterOf(player.blockPosition().above()).add(0, -0.5, 0), getOrNull(context, "nbt", CompoundTag.class));
                mob.setPersistent(true);
                RCTMod.getInstance().getTrainerSpawner().register(mob);
            } catch(Exception e) {
                ModCommon.LOG.error(e.getMessage(), e);
            }

            return 0;
        }
        
        context.getSource().sendFailure(Component.translatable(LangKeys.COMMANDS_ERRORS_CALLER_NOT_A_PLAYER));
        return -1;
    }

    private static int mob_summon_persistent_trainer_at(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var mob = summonTrainer(context.getSource(), context.getArgument("trainer", String.class), Vec3.atCenterOf(BlockPosArgument.getSpawnablePos(context, "at")).add(0, -0.5, 0), getOrNull(context, "nbt", CompoundTag.class));
        mob.setPersistent(true);
        RCTMod.getInstance().getTrainerSpawner().register(mob);
        return 0;
    }

    private static int mob_spawn_for(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if(context.getSource().getEntity() instanceof Player player) {
            try {
                RCTMod.getInstance().getTrainerSpawner().attemptSpawnFor(player);
            } catch(Exception e) {
                ModCommon.LOG.error(e.getMessage(), e);
            }

            return 0;
        }
        
        context.getSource().sendFailure(Component.translatable(LangKeys.COMMANDS_ERRORS_CALLER_NOT_A_PLAYER));
        return -1;
    }

    private static int mob_spawn_for_target(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if(EntityArgument.getEntity(context, "target") instanceof Player player) {
            try {
                RCTMod.getInstance().getTrainerSpawner().attemptSpawnFor(player);
            } catch(Exception e) {
                ModCommon.LOG.error(e.getMessage(), e);
            }

            return 0;
        }

        context.getSource().sendFailure(Component.translatable(LangKeys.COMMANDS_ERRORS_TARGET_NOT_A_PLAYER));
        return -1;
    }

    private static int mob_get_type(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var type = RCTMod.getInstance().getTrainerManager()
            .getData(context.getArgument("trainer", String.class))
            .getType().name();

        context.getSource().sendSuccess(() -> type.getComponent(), false);
        return 0;
    }

    private static int mob_get_max_trainer_wins(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var max_trainer_wins = RCTMod.getInstance().getTrainerManager()
            .getData(context.getArgument("trainer", String.class))
            .getMaxTrainerWins();

        context.getSource().sendSuccess(() -> Component.literal(String.valueOf(max_trainer_wins)), false);
        return max_trainer_wins;
    }

    private static int mob_get_max_trainer_defeats(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var max_trainer_defeats = RCTMod.getInstance().getTrainerManager()
            .getData(context.getArgument("trainer", String.class))
            .getMaxTrainerDefeats();

        context.getSource().sendSuccess(() -> Component.literal(String.valueOf(max_trainer_defeats)), false);
        return max_trainer_defeats;
    }

    private static int mob_get_reward_level_cap(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var reward_level_cap = RCTMod.getInstance().getTrainerManager()
            .getData(context.getArgument("trainer", String.class))
            .getRewardLevelCap(EntityArgument.getPlayer(context, "player"));

        context.getSource().sendSuccess(() -> Component.literal(String.valueOf(reward_level_cap)), false);
        return reward_level_cap;
    }

    private static int mob_get_required_level_cap(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var required_level_cap = RCTMod.getInstance().getTrainerManager()
            .getData(context.getArgument("trainer", String.class))
            .getRequiredLevelCap(EntityArgument.getPlayer(context, "player"));

        context.getSource().sendSuccess(() -> Component.literal(String.valueOf(required_level_cap)), false);
        return required_level_cap;
    }

    private static int mob_get_required_defeats(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var it = RCTMod.getInstance().getTrainerManager().getData(context.getArgument("trainer", String.class)).getMissingRequirements(Set.of()).iterator();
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

    private static int mob_get_required_series(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var it = RCTMod.getInstance().getTrainerManager().getData(context.getArgument("trainer", String.class)).getMissingSeriesRequirements(Collections.emptyMap()).iterator();
        var sb = new StringBuilder();
        sb.append('[');

        if(it.hasNext()) {
            sb.append(it.next());
        }

        while(it.hasNext()) {
            sb.append(", ").append(it.next());
        }

        sb.append(']');
        context.getSource().sendSuccess(() -> Component.literal(sb.toString()), false);
        return 0;
    }

    private static int mob_unregister_persistent(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        RCTMod.getInstance().getTrainerSpawner().unregisterPersistent(context.getArgument("mobUUID", String.class));
        return 0;
    }
}

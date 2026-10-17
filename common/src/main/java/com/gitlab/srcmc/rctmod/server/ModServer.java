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
package com.gitlab.srcmc.rctmod.server;

import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.battles.BattleVictoryEvent;
import com.cobblemon.mod.common.api.events.pokemon.ExperienceGainedEvent;
import com.gitlab.srcmc.rctapi.api.util.Text;
import com.gitlab.srcmc.rctmod.ModCommon;
import com.gitlab.srcmc.rctmod.ModRegistries;
import com.gitlab.srcmc.rctmod.api.RCTMod;
import com.gitlab.srcmc.rctmod.api.data.save.TrainerBattleMemory;
import com.gitlab.srcmc.rctmod.api.data.sync.PlayerState;
import com.gitlab.srcmc.rctmod.api.utils.ArrUtils;
import com.gitlab.srcmc.rctmod.api.utils.ChatUtils;
import com.gitlab.srcmc.rctmod.api.utils.LangKeys;
import com.gitlab.srcmc.rctmod.commands.PlayerCommands;
import com.gitlab.srcmc.rctmod.commands.TrainerCommands;
import com.gitlab.srcmc.rctmod.network.BatchedPayloads;
import com.gitlab.srcmc.rctmod.network.MessageQueuePayload;
import com.gitlab.srcmc.rctmod.network.TrainerTargetPayload;
import com.gitlab.srcmc.rctmod.world.entities.TrainerAssociation;
import com.mojang.brigadier.CommandDispatcher;

import dev.architectury.event.events.common.CommandRegistrationEvent;
import dev.architectury.event.events.common.LifecycleEvent;
import dev.architectury.event.events.common.PlayerEvent;
import dev.architectury.event.events.common.TickEvent.LevelTick;
import dev.architectury.networking.NetworkManager;
import dev.architectury.registry.ReloadListenerRegistry;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands.CommandSelection;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackType;

public class ModServer {
    record TrainerManagerPayloadTargets(byte[] bytes, int remainingBatches, Iterable<ServerPlayer> players) {}
    private static final Map<UUID, Queue<Map.Entry<byte[], Integer>>> PLAYER_STATE_PAYLOADS = new HashMap<>();
    private static final Queue<TrainerManagerPayloadTargets> TRAINER_MANAGER_PAYLOADS = new LinkedList<>();
    private static final Queue<Thread> SER_THREADS = new LinkedList<>();

    public static void registerEventHandlers() {
        // architectury events
        CommandRegistrationEvent.EVENT.register(ModServer::onCommandRegistration);
        LifecycleEvent.SETUP.register(ModServer::onSetup);
        LifecycleEvent.SERVER_STARTED.register(ModServer::onServerStarted);
        LifecycleEvent.SERVER_STOPPED.register(ModServer::onServerStopped);
        LifecycleEvent.SERVER_LEVEL_SAVE.register(ModServer::onServerLevelSave);
        LevelTick.SERVER_LEVEL_PRE.register(ModServer::onServerWorldTick);
        LevelTick.SERVER_PRE.register(ModServer::onServerTick);
        PlayerEvent.PLAYER_JOIN.register(ModServer::onPlayerJoin);
        PlayerEvent.PLAYER_QUIT.register(ModServer::onPlayerQuit);

        // cobblemon events
        CobblemonEvents.BATTLE_VICTORY.subscribe(Priority.NORMAL, ModServer::onBattleVictory);
        CobblemonEvents.EXPERIENCE_GAINED_EVENT_PRE.subscribe(Priority.HIGHEST, ModServer::onExperienceGained);
    }

    public static void init() {
        NetworkManager.registerS2CPayloadType(BatchedPayloads.PLAYER_STATE.TYPE, BatchedPayloads.PLAYER_STATE.CODEC);
        NetworkManager.registerS2CPayloadType(BatchedPayloads.TRAINER_MANAGER.TYPE, BatchedPayloads.TRAINER_MANAGER.CODEC);
        NetworkManager.registerS2CPayloadType(BatchedPayloads.FILE_DOWNLOAD.TYPE, BatchedPayloads.FILE_DOWNLOAD.CODEC);
        NetworkManager.registerS2CPayloadType(TrainerTargetPayload.TYPE, TrainerTargetPayload.CODEC);
        NetworkManager.registerS2CPayloadType(MessageQueuePayload.TYPE, MessageQueuePayload.CODEC);
    }

    public static void syncTrainerManger(ServerPlayer... players) {
        syncTrainerManger(List.of(players));
    }

    public static void syncTrainerManger(Iterable<ServerPlayer> players) {
        var list = new LinkedList<ServerPlayer>();

        for(var p : players) {
            if(p.getGameProfile() != p.level().getServer().getSingleplayerProfile()) {
                list.add(p);
            }
        }

        if(!list.isEmpty()) {
            var serTh = new Thread(() -> {
                var pls = RCTMod.getInstance().getTrainerManager().toPayloads();

                list.getFirst().level().getServer().execute(() -> {
                    for(var pl : pls) {
                        TRAINER_MANAGER_PAYLOADS.offer(new TrainerManagerPayloadTargets(pl.bytes(), pl.remainingBatches(), list));
                    }
                });

                synchronized(SER_THREADS) {
                    SER_THREADS.poll(); // self

                    if(!SER_THREADS.isEmpty()) {
                        SER_THREADS.peek().start();
                    }
                }
            });

            serTh.setDaemon(true);
            serTh.setPriority(Thread.MIN_PRIORITY);

            synchronized(SER_THREADS) {
                SER_THREADS.offer(serTh);

                if(SER_THREADS.size() == 1) {
                    serTh.start();
                }
            }
        }
    }

    // CommandRegistrationEvent

    static void onCommandRegistration(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext context, CommandSelection env) {
        PlayerCommands.register(dispatcher);
        TrainerCommands.register(dispatcher);
    }

    // LifecycleEvent

    static void onSetup() {
        ReloadListenerRegistry.register(PackType.SERVER_DATA, RCTMod.getInstance().getTrainerManager(), ModRegistries.location("trainers"));
    }

    static void onServerLevelSave(ServerLevel level) {
        if(level.getServer().overworld() == level) {
            TrainerBattleMemory.clearLegacyFiles();
        }
    }

    static void onServerStarted(MinecraftServer server) {
        PLAYER_STATE_PAYLOADS.clear();
        TRAINER_MANAGER_PAYLOADS.clear();
        RCTMod.getInstance().getTrainerManager().setServer(server);
        RCTMod.getInstance().getTrainerSpawner().init(server.overworld());
        RCTMod.getInstance().getTrainerManager().setIsReloadedAsDatapack(true);
        RCTMod.getInstance().getTrainerManager().loadTrainers();
    }

    static void onServerStopped(MinecraftServer server) {
        RCTMod.getInstance().getTrainerManager().setIsReloadedAsDatapack(false);
        RCTMod.getInstance().getTrainerManager().setServer(null);
    }

    // LevelTick

    static void onServerTick(MinecraftServer server) {
        var tm = RCTMod.getInstance().getTrainerManager();

        if(server.isRunning()) {
            RCTMod.getInstance().getTrainerSpawner().checkDespawns();

            if(tm.isReloadRequired()) {
                tm.loadTrainers();
            }

            while(!TRAINER_MANAGER_PAYLOADS.isEmpty()) {
                var pl = TRAINER_MANAGER_PAYLOADS.poll();
                var it = pl.players().iterator();
                
                while(it.hasNext()) {
                    if(it.next().hasDisconnected()) {
                        it.remove();
                    }
                }

                if(pl.players().iterator().hasNext()) {
                    NetworkManager.sendToPlayers(pl.players(), BatchedPayloads.TRAINER_MANAGER.payload(pl.bytes(), pl.remainingBatches()));
                    break;
                }
            }
        }
    }

    static void onServerWorldTick(ServerLevel level) {
        var rct = RCTMod.getInstance();

        if(!rct.getTrainerManager().isReloadRequired()) {
            var cfg = rct.getServerConfig();
            var trs = rct.getTrainerSpawner();

            level.players().stream().filter(pl -> PlayerState.get(pl) != null).forEach(player -> {
                var maxCountPl = cfg.maxTrainersPerPlayer();
                
                if(maxCountPl > 0) {
                    var spawnCountPl = trs.getSpawnCount(player.getUUID());
                    var ticksRange = Math.max(0, cfg.spawnIntervalTicksMaximum() - cfg.spawnIntervalTicks());
                    var spawnIntervalTicks = cfg.spawnIntervalTicks() + (int)(ticksRange*(maxCountPl > 1 ? Math.min(1, spawnCountPl/(float)(maxCountPl - 1)) : 1));

                    if(spawnIntervalTicks == 0 || player.tickCount % spawnIntervalTicks == 0) {
                        rct.getTrainerSpawner().attemptSpawnFor(player);
                    }
                }

                if(player.tickCount % TrainerAssociation.SPAWN_INTERVAL_TICKS == 0) {
                    if(cfg.spawnTrainerAssociation()) {
                        TrainerAssociation.trySpawnFor(player);
                    }
                }

                if(player.tickCount % PlayerState.SYNC_INTERVAL_TICKS == 0) {
                    var bytes = PlayerState.get(player).serializeUpdate();
                    var payloads = PLAYER_STATE_PAYLOADS.computeIfAbsent(player.getUUID(), k -> new LinkedList<>());

                    if(bytes.length > 0) {
                        var batches = ArrUtils.split(bytes, Math.max(PlayerState.MIN_BATCH_SIZE, Math.min(PlayerState.MAX_BATCH_SIZE, bytes.length / PlayerState.SYNC_INTERVAL_TICKS)));
                        int i = batches.size();

                        for(var batch : batches) {
                            payloads.offer(Map.entry(batch, --i));
                        }
                    }

                    if(!payloads.isEmpty()) {
                        var pl = payloads.poll();
                        NetworkManager.sendToPlayer(player, BatchedPayloads.PLAYER_STATE.payload(pl.getKey(), pl.getValue()));
                    }
                }
            });
        }
    }

    // PlayerEvent

    static void onPlayerJoin(ServerPlayer player) {
        PLAYER_STATE_PAYLOADS.put(player.getUUID(), new LinkedList<>());
        PlayerState.initFor(player);
        var trainerId = RCTMod.getInstance().getTrainerManager().registerPlayer(player);
        ModCommon.RCT.getTrainerRegistry().registerPlayer(trainerId, player);
        ModCommon.LOG.info(String.format("Registered trainer player: %s", trainerId));
        syncTrainerManger(player);
    }

    static void onPlayerQuit(ServerPlayer player) {
        var trainerId = RCTMod.getInstance().getTrainerManager().unregisterPlayer(player);

        if(ModCommon.RCT.getTrainerRegistry().unregisterById(trainerId) != null) {
            ModCommon.LOG.info(String.format("Unregistered trainer player: %s", trainerId));
        }
    }

    // CobblemonEvent

    static void onBattleVictory(BattleVictoryEvent event) {
        if(!ModServer.removeBattleFromInitiator(event.getWinners(), true)) {
            ModServer.removeBattleFromInitiator(event.getLosers(), false);
        }
    }

    static void onExperienceGained(ExperienceGainedEvent.Pre event) {
        if(!RCTMod.getInstance().getServerConfig().allowOverLeveling()) {
            var owner = event.getPokemon().getOwnerPlayer();

            if(owner != null) {
                var playerTr = RCTMod.getInstance().getTrainerManager().getData(owner);
                var maxExp = event.getPokemon().getExperienceToLevel(playerTr.getLevelCap());

                if(maxExp < event.getExperience()) {
                    ChatUtils.sendActionbar(owner, Text.translatable(LangKeys.GUI_ACTIONBAR_WARNING_LEVEL_CAP),
                        event.getPokemon().getDisplayName(true),
                        playerTr.getLevelCap());
                }

                event.setExperience(Math.min(event.getExperience(), maxExp));
            }
        }
    }

    private static boolean removeBattleFromInitiator(List<BattleActor> actors, boolean winners) {
        for(var actor : actors) {
            var trainerBattle = RCTMod.getInstance().getTrainerManager().getBattle(actor.getUuid());

            if(trainerBattle.isPresent()) {
                RCTMod.getInstance().getTrainerManager().removeBattle(actor.getUuid());
                trainerBattle.get().distributeRewards(winners);
                return true;
            }
        }

        return false;
    }
}

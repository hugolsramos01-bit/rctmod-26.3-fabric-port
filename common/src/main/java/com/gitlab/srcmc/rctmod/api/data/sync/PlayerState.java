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
package com.gitlab.srcmc.rctmod.api.data.sync;

import java.io.Serializable;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.nio.charset.StandardCharsets;

import org.spongepowered.include.com.google.common.base.Objects;

import com.gitlab.srcmc.rctmod.api.RCTMod;
import com.gitlab.srcmc.rctmod.api.data.pack.TrainerType;
import com.gitlab.srcmc.rctmod.api.service.SeriesManager.SeriesGraph;
import com.gitlab.srcmc.rctmod.api.utils.LevelUtils;
import com.gitlab.srcmc.rctmod.api.utils.JsonUtils;
import com.google.gson.JsonObject;

import net.minecraft.world.entity.player.Player;

public class PlayerState implements Serializable {
    public static final int SYNC_INTERVAL_TICKS = 5;
    public static final int MIN_BATCH_SIZE = 64;
    public static final int MAX_BATCH_SIZE = 2048;

    private static final long serialVersionUID = 0;
    private static final Map<UUID, PlayerState> remoteStates = new HashMap<>();
    private static PlayerState localState;

    private Map<String, Integer> trainerDefeatCounts = new HashMap<>();
    private Map<TrainerType, Integer> typeDefeatCounts = new HashMap<>();
    private Set<String> defeatedTrainerIds = new HashSet<>();
    private Set<String> removedDefeatedTrainerIds = new HashSet<>();
    private String currentSeries = "";

    private transient Player player;
    private transient PlayerState updated;
    private transient boolean hasChanges = true;
    private transient Map<TrainerType, Integer> distinctTypeDefeatCounts = new HashMap<>();
    private transient Map<String, Boolean> keyTrainerMap = new HashMap<>();
    private transient SeriesGraph nextGraph;
    private transient boolean isLoading;

    public static void initFor(Player player) {
        if(player.level().isClientSide()) {
            if(!player.isLocalPlayer()) {
                throw new IllegalArgumentException("Cannot initialize player state of other players on this client");
            }

            PlayerState.localState = new PlayerState(player);
        } else {
            PlayerState.remoteStates.put(player.getUUID(), new PlayerState(player));
            RCTMod.getInstance().getTrainerManager().getData(player).sync();
        }
    }

    public static PlayerState get(Player player) {
        if(player.level().isClientSide()) {
            if(!player.isLocalPlayer()) {
                throw new IllegalArgumentException("Cannot retrieve player state of other players on this client");
            }

            return PlayerState.localState;
        }

        return PlayerState.remoteStates.get(player.getUUID());
    }

    public void setLoading() {
        this.setLoading(true);
    }

    public void setLoading(boolean value) {
        this.isLoading = value;
    }

    public boolean isLoading() {
        return this.isLoading;
    }

    public byte[] serializeUpdate() {
        if(!this.hasChanges) {
            return new byte[]{};
        }

        var root = new JsonObject();
        root.addProperty("version", 1);
        root.addProperty("series", this.updated.currentSeries);
        root.add("trainerDefeats", JsonUtils.GSON.toJsonTree(this.updated.trainerDefeatCounts));
        var typeDefeats = new JsonObject();
        this.updated.typeDefeatCounts.forEach((type, count) -> typeDefeats.addProperty(type.id(), count));
        root.add("typeDefeats", typeDefeats);
        root.add("defeated", JsonUtils.GSON.toJsonTree(this.updated.defeatedTrainerIds));
        root.add("removed", JsonUtils.GSON.toJsonTree(this.updated.removedDefeatedTrainerIds));
        this.updated = new PlayerState(this);
        this.hasChanges = false;
        return JsonUtils.GSON.toJson(root).getBytes(StandardCharsets.UTF_8);
    }

    public void deserializeUpdate(byte[] bytes) {
        var root = com.google.gson.JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
        if(root.get("version").getAsInt() != 1) throw new IllegalArgumentException("Unsupported player state protocol version");
        var updated = new PlayerState(this);
        updated.currentSeries = root.get("series").getAsString();
        if(updated.currentSeries.length() > 256) throw new IllegalArgumentException("Series id too long");
        var trainerDefeats = root.getAsJsonObject("trainerDefeats");
        var typeDefeats = root.getAsJsonObject("typeDefeats");
        var defeated = root.getAsJsonArray("defeated");
        var removed = root.getAsJsonArray("removed");
        if(trainerDefeats.size() > 100_000 || typeDefeats.size() > 4096 || defeated.size() > 100_000 || removed.size() > 100_000) {
            throw new IllegalArgumentException("Player state update exceeds structural limits");
        }
        trainerDefeats.entrySet().forEach(entry -> {
            int count = entry.getValue().getAsInt();
            if(entry.getKey().length() > 512 || count < 0) throw new IllegalArgumentException("Invalid trainer defeat entry");
            updated.trainerDefeatCounts.put(entry.getKey(), count);
        });
        typeDefeats.entrySet().forEach(entry -> {
            int count = entry.getValue().getAsInt();
            if(count < 0 || !TrainerType.ids().contains(entry.getKey())) throw new IllegalArgumentException("Invalid trainer type defeat count");
            updated.typeDefeatCounts.put(TrainerType.valueOf(entry.getKey()), count);
        });
        defeated.forEach(id -> updated.defeatedTrainerIds.add(boundedId(id.getAsString())));
        removed.forEach(id -> updated.removedDefeatedTrainerIds.add(boundedId(id.getAsString())));
        this.update(updated);
        this.hasChanges = false;
        this.setLoading(false);
    }

    private static String boundedId(String id) {
        if(id.length() > 512) throw new IllegalArgumentException("Trainer id too long");
        return id;
    }

    public int getLevelCap() {
        return LevelUtils.levelCap(this.player);
    }

    public void setCurrentSeries(String seriesId) {
        if(!Objects.equal(this.currentSeries, seriesId)) {
            this.currentSeries = seriesId;
            this.updated.currentSeries = seriesId;
            this.keyTrainerMap.clear();
            this.updateDefeatCounts();
            this.nextGraph = null;
            this.hasChanges = true;
        }
    }

    public String getCurrentSeries() {
        return this.currentSeries;
    }

    public void addProgressDefeat(String trainerId) {
        if(this.defeatedTrainerIds.add(trainerId)) {
            this.updated.defeatedTrainerIds.add(trainerId);
            this.updated.removedDefeatedTrainerIds.remove(trainerId);
            this.keyTrainerMap.clear();
            this.nextGraph = null;
            this.hasChanges = true;
        }
    }

    public void removeProgressDefeat(String trainerId) {
        if(this.defeatedTrainerIds.remove(trainerId)) {
            this.updated.removedDefeatedTrainerIds.add(trainerId);
            this.updated.defeatedTrainerIds.remove(trainerId);
            this.keyTrainerMap.clear();
            this.nextGraph = null;
            this.hasChanges = true;
        }
    }

    public void removeProgressDefeats() {
        if(this.defeatedTrainerIds.size() > 0) {
            this.updated.removedDefeatedTrainerIds.addAll(this.defeatedTrainerIds);
            this.updated.defeatedTrainerIds.clear();
            this.defeatedTrainerIds.clear();
            this.keyTrainerMap.clear();
            this.nextGraph = null;
            this.hasChanges = true;
        }
    }

    public void addDefeat(String trainerId) {
        var tm = RCTMod.getInstance().getTrainerManager();
        var tt = tm.getData(trainerId).getType();

        if(!this.trainerDefeatCounts.containsKey(trainerId)) {
            this.trainerDefeatCounts.put(trainerId, 1);
            this.updated.trainerDefeatCounts.put(trainerId, 1);
            this.distinctTypeDefeatCounts.compute(tt, (k, v) -> v == null ? 1 : v + 1);
        } else {
            this.updated.trainerDefeatCounts.put(trainerId, this.trainerDefeatCounts.compute(trainerId, (k, v) -> v == Integer.MAX_VALUE ? v : v + 1));
        }

        this.updated.typeDefeatCounts.put(tt, this.typeDefeatCounts.compute(tt, (k, v) -> v == null ? 1 : v == Integer.MAX_VALUE ? v : v + 1));
        this.keyTrainerMap.clear();
        this.nextGraph = null;
        this.hasChanges = true;
    }

    public void setDefeats(String trainerId, int defeats) {
        var currentDefeats = this.trainerDefeatCounts.getOrDefault(trainerId, 0);

        if(defeats != currentDefeats) {
            var tm = RCTMod.getInstance().getTrainerManager();
            var tt = tm.getData(trainerId).getType();
            var typeDefeats = this.typeDefeatCounts.getOrDefault(tt, 0);
            var newTypeDefeats = typeDefeats + (defeats - currentDefeats);
            
            if(newTypeDefeats == 0) {
                this.typeDefeatCounts.remove(tt);
            } else {
                this.typeDefeatCounts.put(tt, newTypeDefeats);
            }

            if(defeats == 0) {
                this.trainerDefeatCounts.remove(trainerId);
                this.distinctTypeDefeatCounts.compute(tt, (k, v) -> v != null ? v - 1 : null);
            } else {
                this.trainerDefeatCounts.put(trainerId, defeats);

                if(currentDefeats == 0) {
                    this.distinctTypeDefeatCounts.compute(tt, (k, v) -> v == null ? 1 : v + 1);
                }
            }

            this.updated.trainerDefeatCounts.put(trainerId, defeats);
            this.updated.typeDefeatCounts.put(tt, newTypeDefeats);
            this.keyTrainerMap.clear();
            this.nextGraph = null;
            this.hasChanges = true;
        }
    }

    public Set<String> getDefeatedTrainerIds() {
        return Collections.unmodifiableSet(this.defeatedTrainerIds);
    }

    public long getTypeDefeatCount(TrainerType type) {
        return this.getTypeDefeatCount(type, false);
    }

    public long getTypeDefeatCount(TrainerType type, boolean distinct) {
        var count = distinct ? this.distinctTypeDefeatCounts.get(type) : this.typeDefeatCounts.get(type);
        return count == null ? 0 : count;
    }

    public int getTrainerDefeatCount(String trainerId) {
        var count = this.trainerDefeatCounts.get(trainerId);
        return count == null ? 0 : count;
    }

    public long getTrainerDefeatCount() {
        return this.getTrainerDefeatCount(false);
    }

    public long getTrainerDefeatCount(boolean distinct) {
        if(distinct) {
            return this.trainerDefeatCounts.size();
        } else {
            return this.typeDefeatCounts.values().stream().mapToLong(i -> i).reduce(0, (i, j) -> i + j);
        }
    }
    
    public boolean isKeyTrainer(String trainerId) {
        if(this.nextGraph == null) {
            this.nextGraph = RCTMod.getInstance().getSeriesManager()
                .getGraph(this.currentSeries)
                .getNext(this.defeatedTrainerIds);
        }

        return this.keyTrainerMap.computeIfAbsent(trainerId, k -> this.nextGraph.contains(trainerId));
    }

    public boolean canBattle(String trainerId) {
        var tm = RCTMod.getInstance().getTrainerManager();
        var tmd = tm.getData(trainerId);

        if(!tmd.getMissingSeriesRequirements(this.player != null ? tm.getData(this.player).getCompletedSeries() : Map.of()).findFirst().isEmpty()) {
            return false;
        }
        
        // this.getLevelCap() >= tmd.getRequiredLevelCap(this.player) && // deprecated
        return tmd.getMissingRequirements(this.defeatedTrainerIds).filter(tid -> tm.getData(tid).isOfSeries(this.getCurrentSeries())).findFirst().isEmpty();
    }

    protected Map<String, Integer> getTrainerDefeatCounts() {
        return Collections.unmodifiableMap(this.trainerDefeatCounts);
    }

    protected Map<TrainerType, Integer> getTypeDefeatCounts() {
        return Collections.unmodifiableMap(this.typeDefeatCounts);
    }

    private PlayerState(Player player) {
        this.player = player;
        this.updated = this;

        if(!player.level().isClientSide()) {
            this.updateDefeatCounts();
        }
    }

    private PlayerState(PlayerState template) {
        this.currentSeries = template.currentSeries;
    }

    private void update(PlayerState updated) {
        var tm = RCTMod.getInstance().getTrainerManager();

        updated.trainerDefeatCounts.forEach((trainerId, count) -> {
            var tt = tm.getData(trainerId).getType();

            if(count == 0) {
                if(this.trainerDefeatCounts.remove(trainerId) != null) {
                    this.distinctTypeDefeatCounts.compute(tt, (k, v) -> v != null && v > 1 ? v - 1 : null);
                }
            } else {
                if(this.trainerDefeatCounts.put(trainerId, count) == null) {
                    this.distinctTypeDefeatCounts.compute(tt, (k, v) -> v == null ? 1 : v + 1);
                }
            }
        });

        updated.typeDefeatCounts.forEach((type, count) -> {
            if(count == 0) {
                this.typeDefeatCounts.remove(type);
            } else {
                this.typeDefeatCounts.put(type, count);
            }
        });

        updated.defeatedTrainerIds.forEach(this.defeatedTrainerIds::add);
        updated.removedDefeatedTrainerIds.forEach(this.defeatedTrainerIds::remove);
        this.currentSeries = updated.currentSeries;
        this.keyTrainerMap.clear();
        this.nextGraph = null;
    }

    private void updateDefeatCounts() {
        var tm = RCTMod.getInstance().getTrainerManager();
        var overworld = this.player.level().getServer().overworld();
        List.copyOf(this.trainerDefeatCounts.keySet()).forEach(tid -> this.setDefeats(tid, 0));
        tm.getAllData(this.getCurrentSeries()).map(entry -> entry.getKey()).forEach(tid -> this.setDefeats(tid, tm.getBattleMemory(overworld, tid).getDefeatByCount(tid, this.player)));
    }
}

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
package com.gitlab.srcmc.rctmod.api.data.save;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.lang.ref.WeakReference;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import com.gitlab.srcmc.rctapi.api.util.Text;
import com.gitlab.srcmc.rctmod.ModCommon;
import com.gitlab.srcmc.rctmod.api.RCTMod;
import com.gitlab.srcmc.rctmod.api.data.sync.PlayerState;
import com.gitlab.srcmc.rctmod.api.service.SeriesManager;
import com.gitlab.srcmc.rctmod.api.utils.ChatUtils;
import com.gitlab.srcmc.rctmod.api.utils.LangKeys;
import com.gitlab.srcmc.rctmod.api.utils.LevelUtils;

import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.saveddata.SavedData;

public class TrainerPlayerData extends SavedData {
    private static final Map<String, TypeEntry> TYPES = new ConcurrentHashMap<>();
    private Set<String> defeatedTrainerIds = new HashSet<>();
    private Map<String, Integer> completedSeries = new HashMap<>();
    private String currentSeries = "";
    private String previousSeries = "";
    private Player player;
    private boolean currentSeriesCompleted;

    public static SavedDataType<TrainerPlayerData> type(Player player) {
        var fileName = filePath(player);
        var entry = TYPES.computeIfAbsent(fileName, name -> {
            var builder = new Builder(player);
            var type = SavedDataCodecs.type(name, builder::create,
                SavedDataCodecs.codec(tag -> builder.of(tag, null), data -> data.save(new CompoundTag(), null)));
            return new TypeEntry(type, builder);
        });
        entry.builder.player = new WeakReference<>(player);
        return entry.type;
    }

    public TrainerPlayerData(Player player) {
        this.player = player;
    }

    public TrainerPlayerData forPlayer(Player player) {
        this.player = player;
        return this;
    }

    public int getLevelCap() {
        return LevelUtils.levelCap(this.player);
    }

    public Set<String> getDefeatedTrainerIds() {
        return Collections.unmodifiableSet(this.defeatedTrainerIds);
    }

    public boolean addProgressDefeat(String trainerId) {
        return this.addProgressDefeat(trainerId, false);
    }

    private boolean addProgressDefeat(String trainerId, boolean allowPrevious) {
        var sm = RCTMod.getInstance().getSeriesManager();
        var graph = sm.getGraph(this.currentSeries);

        if(graph == sm.FREEROAM_SERIES) {
            if(allowPrevious) {
                if(!this.previousSeries.isEmpty()) {
                    graph = sm.getGraph(this.previousSeries);
                }
            } else {
                return false;
            }
        }

        if(graph == sm.EMPTY_SERIES) {
            return false;
        }

        var node = graph.get(trainerId);
        var updated = new boolean[]{false};

        if(node != null) {
            var ps = PlayerState.get(this.player);

            Stream.concat(Stream.of(node), node.siblings()).filter(tn -> !tn.isAlone()).forEach(tn -> {
                if(this.defeatedTrainerIds.add(tn.id())) {
                    ps.addProgressDefeat(tn.id());
                    this.updateCurrentSeries();
                    this.setDirty();
                    updated[0] = true;
                }
            });
        }

        return updated[0];
    }

    public boolean removeProgressDefeat(String trainerId) {
        var graph = RCTMod.getInstance().getSeriesManager().getGraph(this.currentSeries);
        var node = graph.get(trainerId);
        var updated = new boolean[]{false};

        if(node != null) {
            var ps = PlayerState.get(this.player);

            Stream.concat(Stream.of(node), node.siblings()).forEach(tn -> {
                if(this.defeatedTrainerIds.remove(tn.id())) {
                    ps.removeProgressDefeat(tn.id());
                    this.setDirty();
                    updated[0] = true;
                }
            });
        }

        if(!this.isCurrentSeriesCompleted()) {
            this.currentSeriesCompleted = false; // must be 'dirty' or something else went wrong earlier
        }

        return updated[0];
    }

    public boolean removeProgressDefeats() {
        return this.removeProgressDefeats(false);
    }

    protected boolean removeProgressDefeats(boolean forceUpdate) {
        if(forceUpdate || this.defeatedTrainerIds.size() > 0) {
            var ps = PlayerState.get(this.player);
            ps.removeProgressDefeats();
            this.defeatedTrainerIds.clear();
            this.currentSeriesCompleted = false;
            this.setDirty();
            return true;
        }

        return false;
    }

    public boolean isInEmptySeries() {
        return this.currentSeries.isEmpty() || SeriesManager.EMPTY_SERIES_ID.equals(this.currentSeries);
    }

    public boolean isSeriesCompleted() {
        return this.currentSeriesCompleted || SeriesManager.FREEROAM_SERIES_ID.equals(this.currentSeries);
    }

    private boolean isCurrentSeriesCompleted() {
        if(this.canCompleteCurrentSeries()) {
            var graph = RCTMod.getInstance().getSeriesManager().getGraph(this.currentSeries);
            return graph.size() > 0 && graph.getRemaining(this.defeatedTrainerIds).size() == 0;
        }

        return false;
    }

    private boolean canCompleteCurrentSeries() {
        return !this.currentSeries.isEmpty() && !SeriesManager.EMPTY_SERIES_ID.equals(this.currentSeries) && !SeriesManager.FREEROAM_SERIES_ID.equals(this.currentSeries);
    }

    // will only ever return true once after a series has been set and was completed
    private boolean testSeriesCompleted() {
        if(this.canCompleteCurrentSeries() && !this.currentSeriesCompleted) {
            this.currentSeriesCompleted = RCTMod.getInstance()
                .getSeriesManager().getGraph(this.currentSeries)
                .getRemaining(this.defeatedTrainerIds).size() == 0;

            if(this.currentSeriesCompleted) {
                this.setDirty();
            }

            return this.currentSeriesCompleted;
        }

        return false;
    }

    private void updateCurrentSeries() {
        if(this.testSeriesCompleted()) {
            this.addSeriesCompletion(this.getCurrentSeries());

            ChatUtils.sendTitle(this.player,
                Text.translatable(LangKeys.GUI_TITLE_SERIES_COMPLETED),
                RCTMod.getInstance().getSeriesManager().getGraph(this.getCurrentSeries()).getMetaData().title());

            // ModRegistries.CriteriaTriggers.DEFEAT_COUNT.get().trigger((ServerPlayer)player, mob); // TODO: series completion advancements?
        }
    }

    public String getCurrentSeries() {
        return this.currentSeries;
    }

    public String getPreviousSeries() {
        return this.previousSeries;
    }

    public void setCurrentSeries(String seriesId) {
        var seriesPaused = SeriesManager.FREEROAM_SERIES_ID.equals(seriesId);
        var seriesContinued = SeriesManager.FREEROAM_SERIES_ID.equals(this.currentSeries) && seriesId != null && seriesId.equals(this.previousSeries);
        this.setCurrentSeries(seriesId, seriesPaused || seriesContinued);
    }

    public void setCurrentSeries(String seriesId, boolean keepProgress) {
        var sm = RCTMod.getInstance().getSeriesManager();

        if(seriesId.isEmpty()) {
            seriesId = SeriesManager.EMPTY_SERIES_ID;
        }

        if(sm.getGraph(seriesId) == sm.UNKNOWN_SERIES) {
            ChatUtils.sendError(this.player, Text.translatable(LangKeys.COMMANDS_ERRORS_UNKNOWN_SERIES), seriesId);
            return;
        }

        if(!seriesId.equals(this.currentSeries)) {
            this.previousSeries = this.currentSeries;
            this.currentSeries = seriesId;
            PlayerState.get(this.player).setCurrentSeries(this.currentSeries);
            this.setDirty();
        }

        if(!keepProgress) {
            this.removeProgressDefeats(true);

            if(this.currentSeriesCompleted) {
                this.currentSeriesCompleted = false;
                this.setDirty();
            }
        }
    }

    public Map<String, Integer> getCompletedSeries() {
        return Collections.unmodifiableMap(this.completedSeries);
    }

    public void setSeriesCompletion(String seriesId, int n) {
        var m = this.completedSeries.getOrDefault(seriesId, 0);
        this.addSeriesCompletion(seriesId, n - m);
    }

    public void addSeriesCompletion(String seriesId) {
        this.addSeriesCompletion(seriesId, 1);
    }

    public void addSeriesCompletion(String seriesId, int n) {
        this.completedSeries.compute(seriesId, (k, v) -> v == null ? (n > 0 ? n : null) : (n + v) > 0 ? (n + v) : null);
    }

    public void removeSeriesCompletion(String seriesId) {
        this.removeSeriesCompletion(seriesId, this.completedSeries.getOrDefault(seriesId, 0));
    }

    public void removeSeriesCompletion(String seriesId, int n) {
        this.addSeriesCompletion(seriesId, -n);
    }

    public float getBonusLuck() {
        return this.getBonusLuck(0);
    }

    public float getBonusLuck(int extra) {
        var sm = RCTMod.getInstance().getSeriesManager();

        return (float)calculateLuck(extra + this.getCompletedSeries().entrySet().stream()
            .map(e -> sm.getGraph(e.getKey()).getMetaData().difficulty()*e.getValue())
            .reduce(0, (a, b) -> a + b));
    }

    public void sync() {
        var ps = PlayerState.get(this.player);
        ps.setCurrentSeries(this.currentSeries);
        this.defeatedTrainerIds.forEach(ps::addProgressDefeat);
        RCTMod.getInstance().getTrainerManager().requiresUpdate(this.player);
    }

    public CompoundTag save(CompoundTag compoundTag, Provider provider) {
        byte b = 0;
        var progressDefeats = new CompoundTag();
        var completedSeries = new CompoundTag();
        this.defeatedTrainerIds.forEach(tid -> progressDefeats.putByte(tid, b));
        this.completedSeries.forEach((s, c) -> completedSeries.putInt(s, c));
        compoundTag.put("progressDefeats", progressDefeats);
        compoundTag.put("completedSeries", completedSeries);
        compoundTag.putString("currentSeries", this.currentSeries);
        compoundTag.putString("previousSeries", this.previousSeries);
        compoundTag.putBoolean("currentSeriesCompleted", this.currentSeriesCompleted);
        return compoundTag;
    }

    // luck₀ := 0
    // luckₙ := luckₙ₋₁ + (1 - luckₙ₋₁) / (n * 8) with n > 0, converges to 1
    static final int LUCK_DELTA = 8;
    static double calculateLuck(int n) {
        var r = 0.0;
        
        for(int i = 1; i <= n; i++) {
            r += (1.0 - r) / (i * LUCK_DELTA);
        }
        
        return r;
    }

    public static class Builder {
        private volatile WeakReference<Player> player;

        public Builder(Player player) {
            this.player = new WeakReference<>(player);
        }

        private Player player() {
            var player = this.player.get();
            if(player == null) {
                throw new IllegalStateException("TrainerPlayerData codec used without an active player");
            }
            return player;
        }

        public TrainerPlayerData create() {
            var player = this.player();
            var tpd = new TrainerPlayerData(player);
            tpd.setCurrentSeries(RCTMod.getInstance().getServerConfig().initialSeries());
            return tpd;
        }

        public TrainerPlayerData of(CompoundTag tag, Provider provider) {
            var player = this.player();
            var tpd = new TrainerPlayerData(player);
            var tm = RCTMod.getInstance().getTrainerManager();

            if(tag.contains("currentSeries")) {
                tpd.setCurrentSeries(tag.getStringOr("currentSeries", ""));
            } else {
                // pre 0.14 -> assign to radicalred series
                tpd.setCurrentSeries("radicalred");
            }

            if(tag.contains("previousSeries")) {
                tpd.previousSeries = tag.getStringOr("previousSeries", "");
            } else {
                tpd.previousSeries = "";
            }

            if(tag.contains("completedSeries")) {
                var seriesTag = tag.getCompoundOrEmpty("completedSeries");
                seriesTag.keySet().forEach(s -> tpd.setSeriesCompletion(s, seriesTag.getIntOr(s, 0)));
            }

            if(tag.contains("currentSeriesCompleted")) {
                tpd.currentSeriesCompleted = tag.getBooleanOr("currentSeriesCompleted", false);
            }

            if(!tpd.currentSeries.isEmpty()) {
                if(tag.contains("progressDefeats")) {
                    tag.getCompoundOrEmpty("progressDefeats").keySet().forEach(tid -> tpd.addProgressDefeat(tid, true));
                } else {
                    // legacy support (< 0.14): derive progress defeats from trainer defeat counts
                    var level = player.level().getServer().overworld();
                    
                    tm.getAllData()
                        .map(entry -> entry.getKey())
                        .filter(tid -> tm.getBattleMemory(level, tid).getDefeatByCount(tid, player) > 0)
                        .forEach(tid -> tpd.addProgressDefeat(tid, true));
                }
            }
            
            return tpd;
        }
    }

    private record TypeEntry(SavedDataType<TrainerPlayerData> type, Builder builder) { }

    public static String filePath(Player player) {
        return String.format("%s.player.%s.stat", ModCommon.MOD_ID, player.getUUID().toString());
    }
}

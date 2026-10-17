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

import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import com.gitlab.srcmc.rctmod.ModCommon;
import com.gitlab.srcmc.rctmod.api.RCTMod;
import com.gitlab.srcmc.rctmod.api.data.sync.PlayerState;
import com.gitlab.srcmc.rctmod.api.service.TrainerManager;

import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.SavedDataStorage;

public class TrainerBattleMemory extends SavedData {
    private static final int GROUPS = 42; // change to update (GROUPS > 0)
    private static final Map<String, SavedDataType<TrainerBattleMemory>> TYPES = new ConcurrentHashMap<>();
    private Map<String, Map<UUID, Integer>> defeatedBy = new HashMap<>();

    public static SavedDataType<TrainerBattleMemory> type(String fileName) {
        return TYPES.computeIfAbsent(fileName, name -> SavedDataCodecs.type(name, TrainerBattleMemory::new,
            SavedDataCodecs.codec(tag -> of(tag, null), data -> data.save(new CompoundTag(), null))));
    }

    public static TrainerBattleMemory of(CompoundTag tag, Provider provider) {
        var tbm = new TrainerBattleMemory();
        var defeats = tag.getCompoundOrEmpty("defeats");

        defeats.keySet().forEach(tid -> {
            var defeatedBy = new HashMap<UUID, Integer>();
            var defeatsTag = defeats.getCompoundOrEmpty(tid);
            defeatsTag.keySet().forEach(pid -> defeatedBy.put(UUID.fromString(pid), defeatsTag.getIntOr(pid, 0)));
            tbm.defeatedBy.put(tid, defeatedBy);
        });

        return tbm;
    }

    public static String filePath(String trainerId, Version ver) {
        return filePath(trainerId, ver.groups);
    }

    protected static String filePath(String trainerId, int groups) {
        return String.format("%s.trainers.%d.mem", ModCommon.MOD_ID, groupdId(trainerId, groups));
    }

    protected static int groupdId(String trainerId, int groups) {
        return groups > 0 ? (trainerId.hashCode() & 0xffffff) % groups : 0;
    }

    public void addDefeatedBy(String trainerId, Player player) {
        var count = this.defeatedBy.getOrDefault(trainerId, Map.of()).get(player.getUUID());

        if(count == null) {
            count = 0;
        }

        if(count < Integer.MAX_VALUE) {
            var rct = RCTMod.getInstance();

            if(rct.getSeriesManager().getGraph(rct.getTrainerManager().getData(player).getCurrentSeries()).contains(trainerId)) {
                PlayerState.get(player).addDefeat(trainerId);
            }

            this.defeatedBy.computeIfAbsent(trainerId, key -> new HashMap<>()).put(player.getUUID(), count + 1);
            this.setDirty();
        }
    }

    public void setDefeatedBy(String trainerId, Player player, int count) {
        var prevCount = this.defeatedBy.computeIfAbsent(trainerId, key -> new HashMap<>()).put(player.getUUID(), count);

        if(prevCount == null || prevCount != count) {
            var rct = RCTMod.getInstance();

            if(rct.getSeriesManager().getGraph(rct.getTrainerManager().getData(player).getCurrentSeries()).contains(trainerId)) {
                PlayerState.get(player).setDefeats(trainerId, count);
            }

            this.setDirty();
        }
    }

    public int getDefeatByCount(String trainerId, Player player) {
        var count = this.defeatedBy.getOrDefault(trainerId, Map.of()).get(player.getUUID());
        return count == null ? 0 : count;
    }

    public CompoundTag save(CompoundTag compoundTag, Provider provider) {
        var defeatsTag = new CompoundTag();

        this.defeatedBy.forEach((tid, defeatedBy) -> {
            var tag = new CompoundTag();
            defeatedBy.forEach((pid, count) -> tag.putInt(pid.toString(), count));
            defeatsTag.put(tid, tag);
        });

        compoundTag.put("defeats", defeatsTag);
        return compoundTag;
    }

    // VERSION MIGRATION (from different GROUPS or legacy format (pre 0.14.2))

    private static final List<File> LEGACY_FILES = new ArrayList<>();

    public static class Version extends SavedData {
        private static final SavedDataType<Version> TYPE = SavedDataCodecs.type(Version.filePath(), Version::new,
            SavedDataCodecs.codec(tag -> Version.of(tag, null), data -> data.save(new CompoundTag(), null)));
        private int groups;

        private static SavedDataType<Version> type() {
            return TYPE;
        }

        private static String filePath() {
            return String.format("%s.trainers.ver", ModCommon.MOD_ID);
        }

        private static Version of(CompoundTag tag, Provider provider) {
            var ver = new Version();
            ver.groups = tag.getIntOr("groups", 0);
            return ver;
        }

        public boolean isOutdated() {
            return this.groups != GROUPS;
        }

        public void update() {
            this.groups = GROUPS;
            this.setDirty();
        }

        public CompoundTag save(CompoundTag tag, Provider provider) {
            tag.putInt("groups", this.groups);
            return tag;
        }

        @Override
        public int hashCode() {
            return this.groups;
        }

        @Override
        public boolean equals(Object obj) {
            return (obj instanceof Version other) && other.groups == this.groups;
        }
    }

    public static Version getVersion(SavedDataStorage storage, Path worldRoot) {
        return SavedDataCodecs.getOrCreate(storage, Version.type(),
            worldRoot.resolve("data").resolve(Version.filePath() + ".dat"));
    }

    public static void clearLegacyFiles() {
        LEGACY_FILES.forEach(f -> f.delete());
        LEGACY_FILES.clear();
    }

    public static void migrate(MinecraftServer server, TrainerManager tm) {
        var dds = server.overworld().getDataStorage();
        var worldRoot = server.getWorldPath(LevelResource.ROOT);
        var ver = getVersion(dds, worldRoot);
        
        if(ver.isOutdated()) {
            var cache = new HashMap<String, TrainerBattleMemory>();
            var oldPaths = new HashSet<String>();

            tm.getAllData().map(e -> e.getKey()).forEach(tid -> {
                // migration from different version (groups)
                if(ver.groups > 0) {
                    var path = TrainerBattleMemory.filePath(tid, ver);
                    var oldTbm = SavedDataCodecs.readLegacy(dds,
                        worldRoot.resolve("data").resolve(path + ".dat"), type(path));

                    if(oldTbm != null) {
                        oldTbm.defeatedBy.forEach((tid2, defeatedBy) -> {
                            ModCommon.LOG.info(String.format("migrating trainer data: v%02d -> v%02d, %s", ver.groups, GROUPS, tid2));
                            var newTbm = cache.computeIfAbsent(filePath(tid2, GROUPS), t -> new TrainerBattleMemory());
                            newTbm.defeatedBy.put(tid2, defeatedBy);
                            newTbm.setDirty();
                        });

                        oldPaths.add(path);
                    }
                }

                // migration from legacy format
                var path = TrainerBattleMemoryLegacy.filePath(tid);
                var legTbm = SavedDataCodecs.readLegacy(dds,
                    worldRoot.resolve("data").resolve(path + ".dat"), TrainerBattleMemoryLegacy.type());

                if(legTbm != null) {
                    ModCommon.LOG.info(String.format("migrating trainer data: legacy -> v%02d, %s", GROUPS, tid));
                    var newTbm = cache.computeIfAbsent(filePath(tid, GROUPS), t -> new TrainerBattleMemory());
                    newTbm.defeatedBy.put(tid, legTbm.defeatedBy);
                    newTbm.setDirty();
                    oldPaths.add(path);
                }
            });

            cache.forEach((path, tbm) -> dds.set(type(path), tbm));
            oldPaths.forEach(path -> LEGACY_FILES.add(Paths.get(server.getWorldPath(LevelResource.ROOT).toString(), "data", path + ".dat").toFile()));
            ver.update();
        }
    }
}

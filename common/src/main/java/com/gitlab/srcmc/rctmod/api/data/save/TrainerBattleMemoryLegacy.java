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

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import com.gitlab.srcmc.rctmod.ModCommon;
import com.gitlab.srcmc.rctmod.api.RCTMod;
import com.gitlab.srcmc.rctmod.api.data.sync.PlayerState;

import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.saveddata.SavedData;

class TrainerBattleMemoryLegacy extends SavedData {
    public static final int VERSION = 0;
    private static final SavedDataType<TrainerBattleMemoryLegacy> TYPE = SavedDataCodecs.type(
        "legacy/trainers-memory", TrainerBattleMemoryLegacy::new,
        SavedDataCodecs.codec(tag -> of(tag, null), data -> data.save(new CompoundTag(), null)));
    
    Map<UUID, Integer> defeatedBy = new HashMap<>();

    static SavedDataType<TrainerBattleMemoryLegacy> type() {
        // Used only to decode this legacy file; it is never registered in storage under this ID.
        return TYPE;
    }

    public static TrainerBattleMemoryLegacy of(CompoundTag tag, Provider provider) {
        var tbm = new TrainerBattleMemoryLegacy();
        tag.keySet().forEach(key -> tbm.defeatedBy.put(UUID.fromString(key), tag.getIntOr(key, 0)));
        return tbm;
    }

    public static String filePath(String trainerId) {
        return String.format("%s.trainers.%s.mem", ModCommon.MOD_ID, trainerId);
    }

    public void addDefeatedBy(String trainerId, Player player) {
        var count = this.defeatedBy.get(player.getUUID());

        if(count == null) {
            count = 0;
        }

        if(count < Integer.MAX_VALUE) {
            var rct = RCTMod.getInstance();

            if(rct.getSeriesManager().getGraph(rct.getTrainerManager().getData(player).getCurrentSeries()).contains(trainerId)) {
                PlayerState.get(player).addDefeat(trainerId);
            }

            this.defeatedBy.put(player.getUUID(), count + 1);
            this.setDirty();
        }
    }

    public void setDefeatedaBy(String trainerId, Player player, int count) {
        var prevCount = this.defeatedBy.put(player.getUUID(), count);

        if(prevCount == null || prevCount != count) {
            var rct = RCTMod.getInstance();

            if(rct.getSeriesManager().getGraph(rct.getTrainerManager().getData(player).getCurrentSeries()).contains(trainerId)) {
                PlayerState.get(player).setDefeats(trainerId, count);
            }

            this.setDirty();
        }
    }

    public int getDefeatByCount(Player player) {
        var count = this.defeatedBy.get(player.getUUID());
        return count == null ? 0 : count;
    }

    public CompoundTag save(CompoundTag compoundTag, Provider provider) {
        this.defeatedBy.forEach((uuid, count) -> compoundTag.putInt(uuid.toString(), count));
        return compoundTag;
    }
}

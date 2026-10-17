/*
 * This file is part of Radical Cobblemon Trainers.
 * Copyright (c) 2026, HDainester, All rights reserved.
 *
 * See the MCOML for redistribution and modification terms.
 */
package com.gitlab.srcmc.rctmod.api.data.save;

import java.util.UUID;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;

class SavedDataRoundTripTest {
    @Test
    void savedDataTypesKeepIdentityAcrossLookups() {
        Assertions.assertSame(TrainerBattleMemory.type("identity_test"), TrainerBattleMemory.type("identity_test"));
        Assertions.assertSame(
            com.gitlab.srcmc.rctmod.api.data.save.collection.SavedStringChunkPosMap.type(),
            com.gitlab.srcmc.rctmod.api.data.save.collection.SavedStringChunkPosMap.type());
    }

    @Test
    void trainerBattleMemoryCodecPreservesDefeatCounts() {
        var firstPlayer = UUID.fromString("9b8e8c18-0552-4dad-8c29-07f39d0425a1");
        var secondPlayer = UUID.fromString("29af66ed-9f02-4720-a85c-917cc329df42");
        var defeats = new CompoundTag();
        var alpha = new CompoundTag();
        alpha.putInt(firstPlayer.toString(), 12);
        alpha.putInt(secondPlayer.toString(), 3);
        var beta = new CompoundTag();
        beta.putInt(firstPlayer.toString(), 1);
        defeats.put("trainer_alpha", alpha);
        defeats.put("trainer_beta", beta);

        var legacyPayload = new CompoundTag();
        legacyPayload.put("defeats", defeats);

        var codec = TrainerBattleMemory.type("roundtrip_test").codec();
        var saved = codec.parse(NbtOps.INSTANCE, legacyPayload).result().orElseThrow();
        var encoded = codec.encodeStart(NbtOps.INSTANCE, saved).result().orElseThrow();
        var loaded = codec.parse(NbtOps.INSTANCE, encoded).result().orElseThrow();
        var roundTrip = loaded.save(new CompoundTag(), null).getCompoundOrEmpty("defeats");

        Assertions.assertEquals(12, roundTrip.getCompoundOrEmpty("trainer_alpha").getIntOr(firstPlayer.toString(), 0));
        Assertions.assertEquals(3, roundTrip.getCompoundOrEmpty("trainer_alpha").getIntOr(secondPlayer.toString(), 0));
        Assertions.assertEquals(1, roundTrip.getCompoundOrEmpty("trainer_beta").getIntOr(firstPlayer.toString(), 0));
    }
}

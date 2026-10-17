package com.gitlab.srcmc.rctmod.world.blocks.entities;

import java.util.UUID;

/** Package bridge for exercising the block entity's protected owner UUID setter in GameTests. */
public final class TrainerSpawnerGameTestSupport {
    private TrainerSpawnerGameTestSupport() {}

    public static void setOwnerUUID(TrainerSpawnerBlockEntity blockEntity, UUID ownerId) {
        blockEntity.setOwnerUUID(ownerId);
    }
}

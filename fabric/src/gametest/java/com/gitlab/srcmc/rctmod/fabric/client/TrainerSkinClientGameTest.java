package com.gitlab.srcmc.rctmod.fabric.client;

import java.util.UUID;

import com.gitlab.srcmc.rctmod.ModRegistries;
import com.gitlab.srcmc.rctmod.client.ModClient;
import com.gitlab.srcmc.rctmod.client.renderer.TrainerRenderer;
import com.gitlab.srcmc.rctmod.world.entities.TrainerMob;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntitySpawnReason;

/** Verifies the loaded Brendan skin reaches the trainer's world renderer. */
@SuppressWarnings("UnstableApiUsage")
public final class TrainerSkinClientGameTest implements FabricClientGameTest {
    private static final String TRAINER_ID = "player_brendan_0200";
    private static final Identifier EXPECTED_TEXTURE = Identifier.fromNamespaceAndPath(
        "rctmod", "textures/trainers/single/" + TRAINER_ID + ".png");

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
            singleplayer.getConnection().waitForChunksRender();

            TrainerEntities trainerEntities = singleplayer.getServer().computeOnServer(server -> {
                var player = singleplayer.getConnection().getServerPlayer();
                var level = singleplayer.getConnection().getServerLevel();
                var look = player.getLookAngle();
                var horizontalLength = Math.sqrt(look.x * look.x + look.z * look.z);
                if (horizontalLength < 1.0E-6) {
                    throw new AssertionError("Player camera is vertical; cannot place a focused skin comparison");
                }
                var sideX = -look.z / horizontalLength;
                var sideZ = look.x / horizontalLength;
                var centerX = player.getX() + look.x / horizontalLength * 4.5;
                var centerZ = player.getZ() + look.z / horizontalLength * 4.5;
                var first = createTrainer(level, centerX - sideX * 1.0, player.getY(), centerZ - sideZ * 1.0);
                facePlayer(first, player.getYRot() + 180.0F);
                first.setNoAi(true);
                first.setTrainerId(TRAINER_ID);
                if (!level.addFreshEntity(first)) {
                    throw new AssertionError("Could not add the preconfigured trainer to the disposable client world");
                }

                // Match the command/spawner pattern used by the in-world trainer: add first, then assign its ID.
                var second = createTrainer(level, centerX + sideX * 1.0, player.getY(), centerZ + sideZ * 1.0);
                facePlayer(second, player.getYRot() + 180.0F);
                second.setNoAi(true);
                if (!level.addFreshEntity(second)) {
                    throw new AssertionError("Could not add the postconfigured trainer to the disposable client world");
                }
                second.setTrainerId(TRAINER_ID);
                return new TrainerEntities(first.getUUID(), second.getUUID());
            });

            singleplayer.getConnection().waitForClientboundEntityUpdates(ModRegistries.Entities.TRAINER.get());
            context.waitFor(client -> client.level != null && client.player != null
                && client.level.getEntitiesOfClass(TrainerMob.class, client.player.getBoundingBox().inflate(12))
                    .stream().filter(mob -> TRAINER_ID.equals(mob.getTrainerId()))
                    .map(TrainerMob::getUUID)
                    .collect(java.util.stream.Collectors.toSet())
                    .containsAll(java.util.Set.of(trainerEntities.preconfigured(), trainerEntities.postconfigured())), 100);

            context.computeOnClient(client -> {
                if (client.gui.screen() != null) {
                    client.setScreenAndShow(null);
                }
                return null;
            });
            context.waitTicks(3);

            context.computeOnClient(client -> {
                assertBrendanTexture(client, trainerEntities.preconfigured(), "ID set before addFreshEntity");
                assertBrendanTexture(client, trainerEntities.postconfigured(), "ID set after addFreshEntity");
                var invalid = client.level.getEntitiesOfClass(TrainerMob.class,
                    client.player.getBoundingBox().inflate(12),
                    mob -> trainerEntities.postconfigured().equals(mob.getUUID())).getFirst();
                invalid.setTrainerId("rctmod:invalid");
                // A malformed ID must use a fallback rather than crash the render frame.
                var invalidState = client.getEntityRenderDispatcher().extractEntity(
                    invalid, client.getDeltaTracker().getGameTimeDeltaPartialTick(false));
                if (!(invalidState instanceof TrainerRenderer.TrainerRenderState state) || state.texture == null) {
                    throw new AssertionError("Malformed trainer ID did not produce a renderable fallback");
                }
                invalid.setTrainerId(TRAINER_ID);
                return null;
            });

            var screenshot = context.takeScreenshot("rctmod-skin-brendan-renderer");
            try {
                if (!java.nio.file.Files.isRegularFile(screenshot) || java.nio.file.Files.size(screenshot) == 0) {
                    throw new AssertionError("Focused Brendan renderer screenshot was not written: " + screenshot);
                }
            } catch (java.io.IOException e) {
                throw new AssertionError("Could not verify the Brendan renderer screenshot", e);
            }
            System.out.println("[RCT GameTest] Captured both Brendan trainer skins from the active world renderer");
        }
    }

    private static TrainerMob createTrainer(net.minecraft.server.level.ServerLevel level, double x, double y, double z) {
        var mob = ModRegistries.Entities.TRAINER.get().create(level, EntitySpawnReason.COMMAND);
        if (mob == null) {
            throw new AssertionError("Could not create the registered RCT trainer entity type");
        }
        mob.setPos(x, y, z);
        mob.setCustomName(Component.literal("Player Brendan"));
        mob.setCustomNameVisible(true);
        return mob;
    }

    private static void facePlayer(TrainerMob mob, float yaw) {
        mob.setYRot(yaw);
        mob.setYHeadRot(yaw);
        mob.setYBodyRot(yaw);
    }

    private static void assertBrendanTexture(net.minecraft.client.Minecraft client, UUID entityId, String setup) {
        var mob = client.level.getEntitiesOfClass(TrainerMob.class,
            client.player.getBoundingBox().inflate(12), candidate -> entityId.equals(candidate.getUUID()))
            .stream().findFirst()
            .orElseThrow(() -> new AssertionError("Brendan trainer was not synchronized to the client (" + setup + ")"));
        if (!TRAINER_ID.equals(mob.getTrainerId())) {
            throw new AssertionError("Expected synchronized trainer ID " + TRAINER_ID + " but got " + mob.getTrainerId()
                + " (" + setup + ")");
        }

        var resolved = ModClient.RESOURCE_MANAGER.findResource(mob.getTrainerId(), "textures")
            .orElseThrow(() -> new AssertionError("No texture resource was resolved for " + mob.getTrainerId()));
        if (!EXPECTED_TEXTURE.equals(resolved)) {
            throw new AssertionError("Expected Brendan texture " + EXPECTED_TEXTURE + " but resource lookup returned "
                + resolved + " (" + setup + ")");
        }

        var renderer = client.getEntityRenderDispatcher().getRenderer(mob);
        if (!(renderer instanceof TrainerRenderer trainerRenderer)) {
            throw new AssertionError("Trainer mob is not using TrainerRenderer: " + renderer.getClass().getName());
        }
        var dispatcher = client.getEntityRenderDispatcher();
        var state = dispatcher.extractEntity(mob, client.getDeltaTracker().getGameTimeDeltaPartialTick(false));
        if (!(state instanceof TrainerRenderer.TrainerRenderState trainerState)) {
            throw new AssertionError("EntityRenderDispatcher created unexpected trainer state: " + state.getClass().getName());
        }
        var expectedShadowRadius = trainerState.boundingBoxWidth / 1.5f * trainerState.scale;
        if (Math.abs(trainerState.shadowRadius - expectedShadowRadius) > 0.001f) {
            throw new AssertionError("Trainer shadow radius should follow its rendered width: expected "
                + expectedShadowRadius + " but got " + trainerState.shadowRadius);
        }
        if ((Object) dispatcher.getRenderer(state) != trainerRenderer) {
            throw new AssertionError("EntityRenderDispatcher selected a different renderer for the extracted trainer state");
        }
        var renderedTexture = trainerRenderer.getTextureLocation(trainerState);
        if (!EXPECTED_TEXTURE.equals(renderedTexture)) {
            throw new AssertionError("TrainerRenderer selected " + renderedTexture + " for " + mob.getTrainerId()
                + " instead of " + EXPECTED_TEXTURE + " (" + setup + ")");
        }
    }

    private record TrainerEntities(UUID preconfigured, UUID postconfigured) {
    }
}

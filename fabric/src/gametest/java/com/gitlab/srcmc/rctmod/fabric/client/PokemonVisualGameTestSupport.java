package com.gitlab.srcmc.rctmod.fabric.client;

import java.util.UUID;
import com.cobblemon.mod.common.CobblemonEntities;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Fixed daylight scene for inspecting real world passes, including thin and translucent geometry. */
public final class PokemonVisualGameTestSupport {
    private PokemonVisualGameTestSupport() {}

    public static void capture(ClientGameTestContext context) {
        context.computeOnClient(client -> {
            var model = new com.cobblemon.mod.common.client.render.models.blockbench.pokemon.PosablePokemonEntityModel();
            var texture = net.minecraft.resources.Identifier.fromNamespaceAndPath("cobblemon", "textures/pokemon/0577_solosis/solosis.png");
            if (!model.renderType(texture).pipeline().isCull()) {
                throw new AssertionError("Pokemon base pass lost back-face culling: inward Solosis faces and opposite thin faces become visible");
            }
            return null;
        });
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            Vec3 anchor = world.getServer().computeOnServer(server -> {
                var player = world.getConnection().getServerPlayer();
                var level = world.getConnection().getServerLevel();
                var pos = player.blockPosition().above(36);
                for (int x = -8; x <= 8; x++) {
                    for (int z = -8; z <= 8; z++) {
                        level.setBlock(pos.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 3);
                    }
                }
                level.clockManager().setTotalTicks(level.registryAccess()
                    .lookupOrThrow(net.minecraft.core.registries.Registries.WORLD_CLOCK)
                    .getOrThrow(net.minecraft.world.clock.WorldClocks.OVERWORLD), 6000);
                player.teleportTo(pos.getX() + 0.5, pos.getY(), pos.getZ() - 4.5);
                return new Vec3(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
            });
            context.waitFor(client -> client.player != null && client.player.getY() > anchor.y - 1, 100);
            context.computeOnClient(client -> {
                client.setScreenAndShow(null);
                client.options.setCameraType(CameraType.FIRST_PERSON);
                return null;
            });
            for (String properties : new String[] {
                "solosis level=14",
                "duosion level=30",
                "reuniclus level=50",
                "ponyta galarian=true level=41",
                "braviary level=40",
                "sandygast level=20",
                "pangoro level=30",
                "druddigon level=30",
                "dragonite level=30",
                "charizard level=30",
                "regieleki level=50",
                "regigigas level=50",
                "decidueye level=50",
                "clawitzer level=50",
                "eternatus level=50"
            }) {
                UUID id = world.getServer().computeOnServer(server -> {
                    var level = world.getConnection().getServerLevel();
                    var entity = PokemonProperties.Companion.parse(properties).createEntity(level);
                    entity.setPos(properties.startsWith("solosis") || properties.startsWith("braviary")
                        ? anchor.add(0, 0.9, 0) : anchor);
                    entity.setNoAi(true);
                    entity.setNoGravity(true);
                    entity.setSilent(true);
                    entity.setYRot(180);
                    entity.setYHeadRot(180);
                    entity.setYBodyRot(180);
                    if (properties.startsWith("ponyta") && !entity.getPokemon().getAspects().contains("galarian")) {
                        throw new AssertionError("Visual fixture did not create Galarian Ponyta");
                    }
                    if (!level.addFreshEntity(entity)) throw new AssertionError("Visual fixture spawn failed");
                    if (properties.startsWith("braviary")) {
                        entity.setEnablePoseTypeRecalculation(false);
                        entity.setFlying(true);
                        entity.getEntityData().set(PokemonEntity.getPOSE_TYPE(), PoseType.FLY);
                    }
                    return entity.getUUID();
                });
                try {
                    world.getConnection().waitForClientboundEntityUpdates(CobblemonEntities.POKEMON);
                    context.waitFor(client -> client.level.getEntity(id) instanceof PokemonEntity, 100);
                    if (properties.startsWith("braviary")) {
                        context.waitFor(client -> ((PokemonEntity) client.level.getEntity(id)).getCurrentPoseType()
                            == PoseType.FLY, 100);
                    }
                    for (int view = 0; view < 8; view++) {
                        final int angle = view;
                        world.getServer().computeOnServer(server -> {
                            double radians = angle * Math.PI / 4;
                            var pokemon = (PokemonEntity) world.getConnection().getServerLevel().getEntity(id);
                            double cameraRadius = Math.max(2.4, Math.max(pokemon.getBbWidth(), pokemon.getBbHeight()) * 1.1);
                            world.getConnection().getServerPlayer().teleportTo(
                                anchor.x + Math.sin(radians) * cameraRadius, anchor.y,
                                anchor.z - Math.cos(radians) * cameraRadius);
                            return null;
                        });
                        context.waitTicks(8);
                        context.computeOnClient(client -> {
                            var pokemon = (PokemonEntity) client.level.getEntity(id);
                            var target = pokemon.position().add(0, pokemon.getBbHeight() * 0.6, 0);
                            var direction = target.subtract(client.player.getEyePosition());
                            float yaw = (float) Math.toDegrees(Math.atan2(direction.z, direction.x)) - 90;
                            float pitch = (float) -Math.toDegrees(Math.atan2(direction.y, direction.horizontalDistance()));
                            client.player.setYRot(yaw);
                            client.player.setXRot(pitch);
                            client.player.setYHeadRot(yaw);
                            client.player.setYBodyRot(yaw);
                            return null;
                        });
                        context.waitTicks(3);
                        context.takeScreenshot("world-geometry-" + properties.split(" ")[0] + "-" + view);
                    }
                    if (properties.startsWith("braviary")) {
                        for (int frame = 0; frame < 8; frame++) {
                            context.waitTicks(4);
                            context.takeScreenshot("world-flight-braviary-frame-" + frame);
                        }
                    }
                    if (properties.startsWith("regieleki") || properties.startsWith("regigigas")) {
                        String species = properties.split(" ")[0];
                        for (int frame = 0; frame < 8; frame++) {
                            context.waitTicks(4);
                            context.takeScreenshot("world-emissive-" + species + "-frame-" + frame);
                        }
                    }
                } finally {
                    world.getServer().computeOnServer(server -> {
                        var entity = world.getConnection().getServerLevel().getEntity(id);
                        if (entity != null) entity.discard();
                        return null;
                    });
                }
            }
            System.out.println("[RCT GameTest] Captured eight-angle geometry for Solosis, Duosion, Reuniclus, Galarian Ponyta, Braviary, Sandygast, Pangoro, Druddigon, Dragonite, Charizard, Regieleki, Regigigas, Decidueye, Clawitzer and Eternatus; captured temporal emissive samples for Regieleki/Regigigas");
        }
    }
}

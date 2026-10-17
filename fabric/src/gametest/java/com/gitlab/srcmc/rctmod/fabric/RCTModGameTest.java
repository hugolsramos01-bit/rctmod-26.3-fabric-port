package com.gitlab.srcmc.rctmod.fabric;

import java.lang.reflect.Method;
import java.util.Set;
import java.util.UUID;

import com.gitlab.srcmc.rctmod.ModRegistries;
import com.gitlab.srcmc.rctmod.api.RCTMod;
import com.gitlab.srcmc.rctmod.api.data.save.SavedDataCodecs;
import com.gitlab.srcmc.rctmod.api.data.save.TrainerBattleMemory;
import com.gitlab.srcmc.rctmod.api.data.save.collection.SavedStringChunkPosMap;
import com.gitlab.srcmc.rctmod.world.blocks.entities.TrainerSpawnerBlockEntity;
import com.gitlab.srcmc.rctmod.world.blocks.entities.TrainerSpawnerGameTestSupport;
import com.mojang.serialization.Codec;

import net.fabricmc.fabric.api.gametest.v1.CustomTestMethodInvoker;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;

/** Server-side checks for RCT registrations and save contracts on Minecraft 26.3. */
public final class RCTModGameTest implements CustomTestMethodInvoker {
    @GameTest
    public void rctItemsBlocksAndBlockEntitiesAreRegistered(net.minecraft.gametest.framework.GameTestHelper context) {
        assertRegistered(BuiltInRegistries.ITEM, "trainer_card", ModRegistries.Items.TRAINER_CARD.get());
        assertRegistered(BuiltInRegistries.ITEM, "trainer_spawner", ModRegistries.Items.TRAINER_SPAWNER.get());
        assertRegistered(BuiltInRegistries.ITEM, "trainer_repel_rod", ModRegistries.Items.TRAINER_REPEL_ROD.get());
        assertRegistered(BuiltInRegistries.BLOCK, "trainer_spawner", ModRegistries.Blocks.TRAINER_SPAWNER.get());
        assertRegistered(BuiltInRegistries.BLOCK, "trainer_repel_rod", ModRegistries.Blocks.TRAINER_REPEL_ROD.get());
        assertRegistered(BuiltInRegistries.BLOCK_ENTITY_TYPE, "trainer_spawner", ModRegistries.BlockEntityTypes.TRAINER_SPAWNER.get());
        assertRegistered(BuiltInRegistries.BLOCK_ENTITY_TYPE, "trainer_repel_rod", ModRegistries.BlockEntityTypes.TRAINER_REPEL_ROD.get());
        var recipes = context.getLevel().getServer().getRecipeManager();
        assertRecipePresent(recipes, "trainer_card");
        assertRecipePresent(recipes, "trainer_spawner");
        assertRecipePresent(recipes, "trainer_repel_rod");
        context.succeed();
    }

    @GameTest
    public void migratedLootTableGeneratesReward(net.minecraft.gametest.framework.GameTestHelper context) {
        var level = context.getLevel();
        var lootTableId = Identifier.fromNamespaceAndPath("rctmod", "generic/common/berries");
        var lootTableKey = ResourceKey.create(Registries.LOOT_TABLE, lootTableId);
        var lootTable = level.getServer().reloadableRegistries().getLootTable(lootTableKey);
        var params = new LootParams.Builder(level).create(LootContextParamSets.EMPTY);
        var rewards = lootTable.getRandomItems(params, 0x524354L);

        if (rewards.size() != 1) {
            throw new AssertionError("Expected one berry reward stack, got " + rewards.size());
        }
        var reward = rewards.get(0);
        var expectedItem = Identifier.fromNamespaceAndPath("cobblemon", "oran_berry");
        if (!expectedItem.equals(BuiltInRegistries.ITEM.getKey(reward.getItem()))
                || reward.getCount() < 1 || reward.getCount() > 3) {
            throw new AssertionError("Migrated berry loot produced unexpected reward: " + reward);
        }
        context.succeed();
    }

    @GameTest
    public void trainerSpawnerOwnerAndTrainerIdsUseStableNbtKeys(net.minecraft.gametest.framework.GameTestHelper context) {
        var pos = context.absolutePos(net.minecraft.core.BlockPos.ZERO);
        var block = ModRegistries.Blocks.TRAINER_SPAWNER.get();
        var blockEntity = new TrainerSpawnerBlockEntity(pos, block.defaultBlockState());
        var ownerId = UUID.fromString("46d23ab0-c074-4f67-bf50-971e4fb05d4f");
        blockEntity.getTrainerIds().add("rct:test_alpha");
        blockEntity.getTrainerIds().add("rct:test_beta");
        TrainerSpawnerGameTestSupport.setOwnerUUID(blockEntity, ownerId);

        var saved = blockEntity.saveWithoutMetadata(context.getLevel().registryAccess());
        var reporter = ProblemReporter.DISCARDING;
        var ownerFromSavedTag = TagValueInput.create(reporter, context.getLevel().registryAccess(), saved)
            .read("OwnerUUID", net.minecraft.core.UUIDUtil.CODEC)
            .orElseThrow(() -> new AssertionError("Trainer spawner omitted OwnerUUID"));
        if (!ownerId.equals(ownerFromSavedTag)) {
            throw new AssertionError("Trainer spawner changed OwnerUUID while saving");
        }

        // Loading resolves an owner against live trainer entities and clears stale UUIDs.
        // Strip that runtime reference here to isolate the trainer-ID persistence roundtrip.
        saved.remove("OwnerUUID");
        var loaded = new TrainerSpawnerBlockEntity(pos, block.defaultBlockState());
        loaded.loadWithComponents(TagValueInput.create(reporter, context.getLevel().registryAccess(), saved));
        if (!loaded.getTrainerIds().equals(blockEntity.getTrainerIds())) {
            throw new AssertionError("Trainer IDs changed during NBT roundtrip: " + loaded.getTrainerIds());
        }

        var legacyIds = new CompoundTag();
        legacyIds.putBoolean("rct:legacy_alpha", true);
        legacyIds.putBoolean("rct:legacy_beta", true);
        var legacyData = new CompoundTag();
        legacyData.put("TrainerIds", legacyIds);
        var legacyLoaded = new TrainerSpawnerBlockEntity(pos, block.defaultBlockState());
        legacyLoaded.loadWithComponents(TagValueInput.create(reporter, context.getLevel().registryAccess(), legacyData));
        if (!legacyLoaded.getTrainerIds().equals(Set.of("rct:legacy_alpha", "rct:legacy_beta"))) {
            throw new AssertionError("Trainer spawner did not load legacy compound TrainerIds: " + legacyLoaded.getTrainerIds());
        }
        context.succeed();
    }

    @GameTest
    public void savedStringChunkPosMapCodecRoundtripsDimensionAndPosition(net.minecraft.gametest.framework.GameTestHelper context) {
        var originalTag = new CompoundTag();
        var value = new CompoundTag();
        value.putIntArray("pos", new int[] { -7, 19 });
        value.putString("dim", "minecraft:overworld");
        originalTag.put("route_a", value);

        Codec<SavedStringChunkPosMap> codec = SavedDataCodecs.codec(
            tag -> SavedStringChunkPosMap.of(tag, null),
            data -> data.save(new CompoundTag(), null));
        var decoded = codec.parse(NbtOps.INSTANCE, originalTag).getOrThrow();
        var location = decoded.get("route_a");
        if (location == null || !location.pos.equals(new ChunkPos(-7, 19))
                || !Identifier.parse("minecraft:overworld").equals(location.dim)) {
            throw new AssertionError("Decoded chunk route did not preserve its dimension and coordinates");
        }

        var encodedTag = (CompoundTag) codec.encodeStart(NbtOps.INSTANCE, decoded).getOrThrow();
        var decodedAgain = codec.parse(NbtOps.INSTANCE, encodedTag).getOrThrow();
        var roundtrip = decodedAgain.get("route_a");
        if (roundtrip == null || !roundtrip.pos.equals(location.pos) || !roundtrip.dim.equals(location.dim)) {
            throw new AssertionError("SavedStringChunkPosMap changed on codec roundtrip");
        }
        context.succeed();
    }

    @GameTest
    public void trainerBattleMemoryCodecRoundtripsDefeatCounts(net.minecraft.gametest.framework.GameTestHelper context) {
        var playerId = UUID.fromString("78ddc7b1-d53f-44d3-beb4-aab1c283a21b");
        var countsByPlayer = new CompoundTag();
        countsByPlayer.putInt(playerId.toString(), 17);
        var defeats = new CompoundTag();
        defeats.put("rct:test_trainer", countsByPlayer);
        var originalTag = new CompoundTag();
        originalTag.put("defeats", defeats);

        Codec<TrainerBattleMemory> codec = SavedDataCodecs.codec(
            tag -> TrainerBattleMemory.of(tag, null),
            data -> data.save(new CompoundTag(), null));
        var decoded = codec.parse(NbtOps.INSTANCE, originalTag).getOrThrow();
        var encodedTag = (CompoundTag) codec.encodeStart(NbtOps.INSTANCE, decoded).getOrThrow();
        var decodedAgain = codec.parse(NbtOps.INSTANCE, encodedTag).getOrThrow();
        var finalTag = decodedAgain.save(new CompoundTag(), null);
        var finalCounts = finalTag.getCompoundOrEmpty("defeats").getCompoundOrEmpty("rct:test_trainer");
        if (finalCounts.getIntOr(playerId.toString(), -1) != 17) {
            throw new AssertionError("TrainerBattleMemory changed defeat count during codec roundtrip");
        }
        context.succeed();
    }

    @GameTest
    public void loadedTrainerSeriesCanSpawnNamedTrainerMob(net.minecraft.gametest.framework.GameTestHelper context) {
        var manager = RCTMod.getInstance().getTrainerManager();
        var trainerCount = manager.getAllData().count();
        var populatedSeriesCount = manager.getSeriesManager().getSeriesIds().stream()
            .filter(id -> !id.equals("empty") && !id.equals("freeroam"))
            .filter(id -> manager.getSeriesManager().getGraph(id).size() > 0)
            .count();
        if (trainerCount == 0 || populatedSeriesCount == 0) {
            throw new AssertionError("RCT datapack loaded no trainers or populated series: trainers="
                + trainerCount + ", series=" + populatedSeriesCount);
        }
        var trainerId = TrainerGameTestSupport.firstTrainerInLoadedSeries(manager);
        var trainerData = manager.getData(trainerId);
        var seriesId = trainerData.getSeries()
            .filter(id -> !id.equals("empty") && !id.equals("freeroam"))
            .filter(id -> manager.getSeriesManager().getGraph(id).size() > 0)
            .findFirst()
            .orElseThrow(() -> new AssertionError("Selected trainer is missing from a loaded series: " + trainerId));
        var seriesGraph = manager.getSeriesManager().getGraph(seriesId);
        if (!seriesGraph.contains(trainerId) || seriesGraph.size() < 1) {
            throw new AssertionError("Loaded series graph does not contain its trainer " + trainerId);
        }

        var level = context.getLevel();
        var mob = ModRegistries.Entities.TRAINER.get().create(level, EntitySpawnReason.COMMAND);
        if (mob == null) {
            throw new AssertionError("Could not create the registered RCT trainer entity type");
        }
        var spawnPos = context.absolutePos(new net.minecraft.core.BlockPos(2, 1, 2));
        mob.setPos(spawnPos.getX() + 0.5, spawnPos.getY(), spawnPos.getZ() + 0.5);
        if (!level.addFreshEntity(mob)) {
            throw new AssertionError("Could not add a loaded trainer mob to the GameTest world");
        }

        var spawner = RCTMod.getInstance().getTrainerSpawner();
        try {
            mob.setTrainerId(trainerId);
            spawner.register(mob);
            var expectedName = trainerData.getTrainerTeam().getName().getComponent().getString();
            if (!trainerId.equals(mob.getTrainerId()) || !expectedName.equals(mob.getCustomName().getString())) {
                throw new AssertionError("Trainer entity did not apply the loaded trainer ID and name");
            }
            if (!spawner.isRegistered(mob)) {
                throw new AssertionError("Spawned trainer was not registered with the RCT trainer spawner");
            }
            System.out.println("[RCT GameTest] Loaded " + trainerCount + " trainers across "
                + populatedSeriesCount + " populated series; spawned " + trainerId);
        } finally {
            spawner.unregister(mob);
            mob.discard();
        }
        context.succeed();
    }

    private static <T> void assertRegistered(net.minecraft.core.Registry<T> registry, String path, T value) {
        var id = Identifier.fromNamespaceAndPath("rctmod", path);
        if (!registry.containsKey(id) || registry.getValue(id) != value) {
            throw new AssertionError("RCT registry entry is absent or mismatched: " + id);
        }
    }

    private static void assertRecipePresent(net.minecraft.world.item.crafting.RecipeManager recipes, String path) {
        var expected = Identifier.fromNamespaceAndPath("rctmod", path);
        boolean present = recipes.getRecipes().stream().anyMatch(holder ->
            holder.id().isFor(Registries.RECIPE) && expected.equals(holder.id().identifier()));
        if (!present) {
            throw new AssertionError("RCT recipe is missing from the active server recipe manager: " + expected);
        }
    }

    @Override
    public void invokeTestMethod(net.minecraft.gametest.framework.GameTestHelper context, Method method)
            throws ReflectiveOperationException {
        method.invoke(this, context);
    }
}

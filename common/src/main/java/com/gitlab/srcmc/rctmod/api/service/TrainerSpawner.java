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
package com.gitlab.srcmc.rctmod.api.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import com.gitlab.srcmc.rctmod.ModCommon;
import com.gitlab.srcmc.rctmod.api.RCTMod;
import com.gitlab.srcmc.rctmod.api.data.pack.TrainerMobData;
import com.gitlab.srcmc.rctmod.api.data.save.collection.SavedMap;
import com.gitlab.srcmc.rctmod.api.data.save.collection.SavedStringChunkPosMap;
import com.gitlab.srcmc.rctmod.api.data.save.collection.SavedStringChunkPosMap.ChunkPosDim;
import com.gitlab.srcmc.rctmod.api.data.sync.PlayerState;
import com.gitlab.srcmc.rctmod.api.utils.LevelUtils;
import com.gitlab.srcmc.rctmod.world.entities.TrainerAssociation;
import com.gitlab.srcmc.rctmod.world.entities.TrainerMob;
import com.gitlab.srcmc.rctmod.world.items.TrainerCard;
import com.google.common.collect.Sets;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.RandomSource;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Entity.RemovalReason;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import com.gitlab.srcmc.rctmod.api.data.save.SavedDataCodecs;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;

public class TrainerSpawner {
    public static float KEY_TRAINER_SPAWN_WEIGHT_FACTOR = 64;
    public static float NON_KEY_TRAINER_SPAWN_CHANCE_DIV = 4;
    public static final int SPAWN_RETRIES = 8;
    public static final boolean CAN_SPAWN_IN_WATER = false; // experimental
    public static final double TRAINER_DIRECT_SPAWN_CHANCE = 0.42;
    public static final int CHUNK_REPEL_RADIUS = 3; // 7x7
    public static final int MIN_LEVEL_DIFF = 4;

    public static final TicketType PERSISTENT_TRAINER_TICKET = new TicketType(600,
        TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION | TicketType.FLAG_KEEP_DIMENSION_ACTIVE);
    public static final int PERSISTENT_TRAINER_TICKET_LEVEL = ChunkLevel.byStatus(FullChunkStatus.FULL) - ChunkMap.FORCED_TICKET_LEVEL; // FULL will be subtracted

    private class SpawnCandidate {
        public final String id;
        public final double weight;

        public SpawnCandidate(String id, double weight) {
            this.id = id;
            this.weight = weight;
        }
    }

    private Map<String, Integer> spawns = new HashMap<>();
    private Map<String, Integer> identities = new HashMap<>();
    private Map<String, Integer> playerSpawns = new HashMap<>();
    private Map<String, ChunkPosDim> persistentChunks;
    private Map<Identifier, Map<ChunkPos, Integer>> markedChunks = new HashMap<>();

    private Set<TrainerMob> mobs = new HashSet<>();
    private Set<TrainerMob> persistentMobs = new HashSet<>();
    private Set<TrainerAssociation> tas = new HashSet<>();
    private Set<TrainerAssociation> persistentTas = new HashSet<>();

    public void init(ServerLevel level) {
        TrainerAssociation.init(level);

        this.spawns.clear();
        this.identities.clear();
        this.playerSpawns.clear();
        this.persistentMobs.clear();
        this.persistentTas.clear();
        this.mobs.clear();
        this.tas.clear();

        this.persistentChunks = SavedDataCodecs.getOrCreate(level.getDataStorage(), SavedStringChunkPosMap.type(),
            SavedDataCodecs.dimensionDataFile(level.getServer().getWorldPath(LevelResource.ROOT),
                level.dimension(), SavedMap.filePath("spawn.chunks")));

        var server = level.getServer();
        this.markedChunks.clear();
        this.persistentChunks.entrySet().forEach(entry -> {
            var cpd = entry.getValue();
            var tid = entry.getKey();

            if(cpd.dim == null) {
                // legacy
                ModCommon.LOG.warn(String.format("Trainer dimension unknown, will have to check all dimensions (run '/rctmod trainer unregister_persistent %s' to manually unregister if this message keeps showing up)!", tid));

                server.getAllLevels().forEach(l -> {
                    l.getChunkSource().addTicketWithRadius(PERSISTENT_TRAINER_TICKET, cpd.pos, PERSISTENT_TRAINER_TICKET_LEVEL);
                });
            } else {
                var key = ResourceKey.create(Registries.DIMENSION, cpd.dim);
                var l = server.getLevel(key);

                if(l != null) {
                    l.getChunkSource().addTicketWithRadius(PERSISTENT_TRAINER_TICKET, cpd.pos, PERSISTENT_TRAINER_TICKET_LEVEL);
                } else {
                    ModCommon.LOG.warn(String.format("Trainer dimension not found '%s' (run '/rctmod trainer unregister_persistent %s' to manually unregister if this message keeps showing up)!", cpd.dim, tid));
                }
            }
        });

        if(RCTMod.getInstance().getServerConfig().logSpawning()) {
            ModCommon.LOG.info("Initialized Trainer Spawner service");
        }
    }

    public void markChunks(Level level, BlockPos blockPos, boolean canSpawn) {
        if(level.getServer().isCurrentlySaving()) {
            return; // otherwise endless loop on chunk access (watch out for this!)
        }

        var c = ChunkPos.containing(blockPos);
        var l = level.dimension().identifier();
        var m = this.markedChunks.computeIfAbsent(l, k -> new HashMap<>());
        var x1 = c.x() - CHUNK_REPEL_RADIUS;
        var x2 = c.x() + CHUNK_REPEL_RADIUS;
        var z1 = c.z() - CHUNK_REPEL_RADIUS;
        var z2 = c.z() + CHUNK_REPEL_RADIUS;

        for(int x = x1; x <= x2; x++) {
            for(int z = z1; z <= z2; z++) {
                m.compute(new ChunkPos(x, z), (k, v) -> {
                    if(canSpawn) {
                        return (v == null || v < 1) ? 1 : (v + 1);
                    }

                    return (v == null || v < 2) ? null : (v - 1);
                });
            }
        }

        if(m.isEmpty()) {
            this.markedChunks.remove(l);
        }

        if(RCTMod.getInstance().getServerConfig().logRepelRods()) {
            ModCommon.LOG.info(String.format("Trainer repel rod %sregistered at (%s) %s, marked chunks: [%s]", canSpawn ? "" : "un", blockPos.toShortString(), l, this.markedChunks.getOrDefault(l, Map.of()).entrySet().stream().map(e -> String.format("%s:%d", e.getKey(), e.getValue())).reduce((a, b) -> a + ", " + b).orElse("")));
        }
    }

    public boolean isMarkedAt(Level level, BlockPos pos) {
        return this.isMarkedAt(level, level.getChunkAt(pos).getPos());
    }

    public boolean isMarkedAt(Level level, ChunkPos pos) {
        return this.markedChunks
            .getOrDefault(level.dimension().identifier(), Map.of())
            .getOrDefault(pos, 0) > 0;
    }

    public Set<TrainerMob> getSpawns() {
        return Sets.union(this.mobs, this.persistentMobs);
    }

    public Set<TrainerAssociation> getTASpawns() {
        return Sets.union(this.tas, this.persistentTas);
    }

    public void checkDespawns() {
        checkDespawns(this.mobs.iterator(), this.mobs.size(), TrainerSpawner::despawnTest);
        checkDespawns(this.tas.iterator(), this.tas.size(), TrainerSpawner::despawnTest);
    }

    private static <T extends Mob> void checkDespawns(Iterator<T> it, int count, Predicate<T> despawnPred) {
        var queue = new ArrayList<T>(count);

        while(it.hasNext()) {
            var mob = it.next();

            if(mob.isRemoved() || mob.isPersistenceRequired()) {
                it.remove();
            } else if(despawnPred.test(mob)) {
                queue.add(mob);
            }
        }

        for(var mob : queue) {
            mob.remove(RemovalReason.UNLOADED_TO_CHUNK);
        }
    }

    private static boolean despawnTest(TrainerMob t) {
        return t.shouldDespawn();
    }

    private static boolean despawnTest(TrainerAssociation t) {
        return t.shouldDespawn();
    }

    public void register(TrainerAssociation ta) {
        if((ta.isPersistenceRequired() ? this.persistentTas.add(ta) : this.tas.add(ta)) && RCTMod.getInstance().getServerConfig().logSpawning()) {
            ((ServerLevel)ta.level()).getChunkSource().removeTicketWithRadius(PERSISTENT_TRAINER_TICKET, ta.chunkPosition(), PERSISTENT_TRAINER_TICKET_LEVEL);

            ModCommon.LOG.info(String.format("Registered '%s' (%sTrainer Association) to spawner%s, at %s (%s)",
                ta.getDisplayName().getString(),
                ta.isPersistenceRequired() ? "persistent " : "",
                ta.getPlayerTarget() != null ? (" for " + ta.getPlayerTarget().getDisplayName().getString()): "",
                ta.blockPosition().toShortString(),
                ta.level().dimension().identifier().toString()));
        }

        if(ta.isPersistenceRequired()) {
            this.persistentChunks.put(ta.getStringUUID(), ChunkPosDim.of(ta));
        }
    }

    public void unregister(TrainerAssociation ta) {
        if((this.tas.remove(ta) | this.persistentTas.remove(ta)) && RCTMod.getInstance().getServerConfig().logSpawning()) {
            ModCommon.LOG.info(String.format("Unregistered '%s' (%sTrainer Association) from spawner%s, at %s (%s)",
                ta.getDisplayName().getString(),
                ta.isPersistenceRequired() ? "persistent " : "",
                ta.getPlayerTarget() != null ? (" for " + ta.getPlayerTarget().getDisplayName().getString()): "",
                ta.blockPosition().toShortString(),
                ta.level().dimension().identifier().toString()));
        }

        this.persistentChunks.remove(ta.getStringUUID());
    }

    public void register(TrainerMob mob) {
        var identity = RCTMod.getInstance().getTrainerManager().getData(mob).getTrainerTeam().getIdentity();

        if(mob.isPersistenceRequired()) {
            ((ServerLevel)mob.level()).getChunkSource().removeTicketWithRadius(PERSISTENT_TRAINER_TICKET, mob.chunkPosition(), PERSISTENT_TRAINER_TICKET_LEVEL);
            this.persistentChunks.put(mob.getStringUUID(), ChunkPosDim.of(mob));
            this.persistentMobs.add(mob);
        }

        if(!this.spawns.containsKey(mob.getStringUUID())) {
            var originPlayer = mob.getOriginPlayer();

            if(originPlayer != null) {
                this.playerSpawns.compute(originPlayer.toString(), (key, value) -> value == null ? 1 : value + 1);
            }

            this.identities.compute(identity, (key, value) -> value == null ? 1 : value + 1);
            this.spawns.put(mob.getStringUUID(), 0);

            if(!mob.isPersistenceRequired()) {
                this.mobs.add(mob);
            }

            var config = RCTMod.getInstance().getServerConfig();

            if(config.logSpawning()) {
                ModCommon.LOG.info(String.format("Registered%strainer '%s' (%s) to spawner, attached to %s (%d/%d), (%d/%d)",
                    mob.isPersistenceRequired() ? " persistent " : " ",
                    mob.getTrainerId(), mob.getStringUUID(), originPlayer,
                    this.getSpawnCount(originPlayer), config.maxTrainersPerPlayer(),
                    this.getSpawnCount(), config.maxTrainersTotal()));
            }
        }
    }

    public void unregister(TrainerMob mob) {
        if(this.spawns.containsKey(mob.getStringUUID())) {
            var identity = RCTMod.getInstance().getTrainerManager().getData(mob).getTrainerTeam().getIdentity();
            var originPlayer = mob.getOriginPlayer();

            if(originPlayer != null) {
                this.playerSpawns.compute(originPlayer.toString(), (key, value) -> value == null || value <= 1 ? null : value - 1);
            }

            this.identities.compute(identity, (key, value) -> value == null || value <= 1 ? null : value - 1);
            this.spawns.remove(mob.getStringUUID());
            this.persistentChunks.remove(mob.getStringUUID());
            this.persistentMobs.remove(mob);
            this.mobs.remove(mob);

            var config = RCTMod.getInstance().getServerConfig();

            if(config.logSpawning()) {
                ModCommon.LOG.info(String.format("Unregistered%strainer '%s' (%s) from spawner, attached to %s (%d/%d), (%d/%d)",
                    mob.isPersistenceRequired() ? " persistent " : " ",
                    mob.getTrainerId(), mob.getStringUUID(), originPlayer,
                    this.getSpawnCount(originPlayer), config.maxTrainersPerPlayer(),
                    this.getSpawnCount(), config.maxTrainersTotal()));
            }
        }
    }

    public void unregisterPersistent(String mobUUID) {
        for(var m : List.copyOf(this.persistentMobs)) {
            if(m.getStringUUID().equals(mobUUID)) {
                m.setPersistent(false);
                return;
            }
        }
    }

    public boolean isRegistered(TrainerMob mob) {
        return this.spawns.containsKey(mob.getStringUUID());
    }

    public void notifyChangeTrainerId(TrainerMob mob, String newTrainerId) {
        if(this.spawns.containsKey(mob.getStringUUID())) {
            // ModCommon.LOG.info(String.format("Changing trainer id '%s' -> '%s' (%s)", mob.getTrainerId(), newTrainerId, mob.getStringUUID()));
            var identity = RCTMod.getInstance().getTrainerManager().getData(mob).getTrainerTeam().getIdentity();
            var newIdentity = RCTMod.getInstance().getTrainerManager().getData(newTrainerId).getTrainerTeam().getIdentity();
            this.identities.compute(identity, (key, value) -> value == null || value <= 1 ? null : value - 1);
            this.identities.compute(newIdentity, (key, value) -> value == null ? 1 : value + 1);
        }
    }

    public void notifyChangeOriginPlayer(TrainerMob mob, UUID newOriginPlayer) {
        if(this.spawns.containsKey(mob.getStringUUID())) {
            var originPlayer = mob.getOriginPlayer();

            if(originPlayer != null) {
                this.playerSpawns.compute(originPlayer.toString(), (key, value) -> value == null || value <= 1 ? null : value - 1);
            }

            if(newOriginPlayer != null) {
                this.playerSpawns.compute(newOriginPlayer.toString(), (key, value) -> value == null ? 1 : value + 1);
            }

            if(RCTMod.getInstance().getServerConfig().logSpawning()) {
                ModCommon.LOG.info(String.format("Changed origin player for '%s': '%s' -> '%s'", mob.getTrainerId(), String.valueOf(originPlayer), String.valueOf(newOriginPlayer)));
            }
        }
    }

    public void notifyChangePersistence(TrainerMob mob, boolean newPersistence) {
        if(this.spawns.containsKey(mob.getStringUUID()) ) {
            this.unregister(mob);
            mob.setPersistent(newPersistence, true);
            this.register(mob);
        }
    }

    public int getSpawnCount() {
        return this.getSpawnCount(false);
    }

    public int getSpawnCount(boolean includePersistent) {
        return Math.max(0, this.spawns.size() - (includePersistent ? 0 : this.persistentMobs.size()));
    }

    public int getSpawnCount(UUID playerId) {
        if(playerId != null) {
            return this.playerSpawns.getOrDefault(playerId.toString(), 0);
        }

        return 0;
    }

    public TrainerMob attemptSpawnFor(Player player, String trainerId, BlockPos pos) {
        return this.attemptSpawnFor(player, trainerId, pos, false, false);
    }

    public TrainerMob attemptSpawnFor(Player player, String trainerId, BlockPos pos, boolean setHome, boolean noOrigin) {
        var cfg = RCTMod.getInstance().getServerConfig();
        return this.attemptSpawnFor(player, trainerId, pos, setHome, noOrigin, false, cfg.globalSpawnChance(), cfg.globalSpawnChanceMinimum());
    }

    public TrainerMob attemptSpawnFor(Player player, String trainerId, BlockPos pos, boolean setHome, boolean noOrigin, boolean guaruantee, double globalChance, double globalChanceMin) {
        var level = player.level();

        if(RCTMod.getInstance().getTrainerManager().isValidId(trainerId) && (noOrigin || !this.isMarkedAt(level, pos)) && TrainerSpawner.canSpawnAt(level, pos) && this.canSpawnFor(player, noOrigin, globalChance, globalChanceMin)) {
            var tmd = RCTMod.getInstance().getTrainerManager().getData(trainerId);

            if(tmd != null && this.isUnique(tmd.getTrainerTeam().getIdentity(), level, pos)) {
                if(guaruantee || this.computeChance(player, trainerId, tmd) >= player.getRandom().nextDouble()) {
                    return this.spawnFor(player, trainerId, pos, setHome, noOrigin);
                }
            }
        }

        return null;
    }

    public boolean attemptSpawnFor(Player player) {
        var cfg = RCTMod.getInstance().getServerConfig();
        var level = player.level();

        if(this.canSpawnFor(player, false, cfg.globalSpawnChance(), cfg.globalSpawnChanceMinimum())) {
            for(int i = 0; i < SPAWN_RETRIES; i++) {
                var pos = this.nextPos(player);

                if(pos != null && !this.isMarkedAt(level, pos)) {
                    var spawnCandidate = this.nextSpawnCandidate(player, pos);
                    
                    if(spawnCandidate != null) {
                        this.spawnFor(player, spawnCandidate.id, pos);
                    }

                    return true;
                }
            }
        }

        return false;
    }

    private static boolean canSpawnAt(Level level, BlockPos blockPos) {
        return level.isLoaded(blockPos)
            && !level.getBlockState(blockPos.below()).isAir()
            && level.getBlockState(blockPos).isAir()
            && level.getBlockState(blockPos.above()).isAir();
    }

    private boolean isUnique(String identity, Level level, BlockPos pos) {
        var config = RCTMod.getInstance().getServerConfig();
        var tm = RCTMod.getInstance().getTrainerManager();
        var d = 2*config.uniqueTrainerRadius();

        return d < 0
            ? !this.identities.containsKey(identity)
            : level.getEntitiesOfClass(TrainerMob.class, AABB.ofSize(Vec3.atCenterOf(pos), d, d, d),
                trainer -> TargetingConditions.forNonCombat().test((ServerLevel)level, null, trainer))
                .stream().map(t -> tm.getData(t))
                .noneMatch(t -> t.getTrainerTeam().getIdentity().equals(identity));
    }

    private boolean canSpawnFor(Player player, boolean noOrigin, double globalChance, double globalChanceMin) {
        var config = RCTMod.getInstance().getServerConfig();
        var spawnCountPl = this.getSpawnCount(player.getUUID());
        var maxCountPl = config.maxTrainersPerPlayer();
        var chanceRange = Math.max(0, globalChance - globalChanceMin);

        return this.getSpawnCount() < config.maxTrainersTotal()
            && RCTMod.getInstance().getTrainerManager().getPlayerLevel(player) > 0
            && (noOrigin || (spawnCountPl < maxCountPl
                && globalChance - chanceRange*(maxCountPl > 1 ? Math.min(1, spawnCountPl/(double)maxCountPl) : 1) >= player.getRandom().nextFloat())
                && (!config.spawningRequiresTrainerCard() || TrainerCard.has(player)));
    }

    private TrainerMob spawnFor(Player player, String trainerId, BlockPos pos) {
        return this.spawnFor(player, trainerId, pos, false, false);
    }

    private TrainerMob spawnFor(Player player, String trainerId, BlockPos pos, boolean setHome, boolean noOrigin) {
        var config = RCTMod.getInstance().getServerConfig();
        var level = player.level();
        var mob = TrainerMob.getEntityType().create(level, EntitySpawnReason.EVENT);
        mob.setPos(Vec3.atCenterOf(pos).add(0, -0.5, 0));
        mob.setTrainerId(trainerId);

        if(!noOrigin) {
            mob.setOriginPlayer(player.getUUID());
        }

        level.addFreshEntity(mob);
        this.register(mob);

        if(setHome) {
            mob.setHomePos(pos);
        }

        if(config.logSpawning()) {
            var tmd = RCTMod.getInstance().getTrainerManager().getData(trainerId);
            var trainerName = tmd.getTrainerTeam().getName().getComponent().getString();
            var biome = level.getBiome(mob.blockPosition());
            var dim = level.dimension();

            ModCommon.LOG.info(String.format("Spawned trainer '%s' (%s:%d) at (%d, %d, %d), %s:%s",
                trainerName,
                mob.getTrainerId(),
                LevelUtils.trainerLevel(tmd),
                mob.blockPosition().getX(),
                mob.blockPosition().getY(),
                mob.blockPosition().getZ(),
                dim.identifier().getPath(),
                biome.tags().map(t -> t.location().getPath()).reduce("", (t1, t2) -> t1 + " " + t2)));
        }

        return mob;
    }

    @SuppressWarnings("unused")
    public BlockPos nextPos(Player player) {
        var config = RCTMod.getInstance().getServerConfig();
        var level = player.level();
        var rng = player.getRandom();
        
        int d = config.maxHorizontalDistanceToPlayers() - config.minHorizontalDistanceToPlayers();
        int dx = (config.minHorizontalDistanceToPlayers() + (Math.abs(rng.nextInt()) % d)) * (rng.nextBoolean() ? -1 : 1);
        int dz = (config.minHorizontalDistanceToPlayers() + (Math.abs(rng.nextInt()) % d)) * (rng.nextBoolean() ? -1 : 1);
        int dy = rng.nextBoolean() ? config.maxVerticalDistanceToPlayers() : -config.maxVerticalDistanceToPlayers();

        int x = player.getBlockX() + dx;
        int z = player.getBlockZ() + dz;
        int y = player.getBlockY();

        int yEnd = dy > 0 ? -(dy + 1) : -(dy - 1);
        int yAdd = dy > 0 ? -1 : 1;
        
        int prevState = -1; // 0: air, 1: water, 2: snow, 3: solid
        int validCount = 0;
        
        for(int i = dy; i != yEnd; i += yAdd) {
            var pos = new BlockPos(x, y + i, z);

            if(!level.isLoaded(pos)) {
                continue;
            }
            
            var bs = level.getBlockState(pos);

            if(bs.is(Blocks.SNOW)) {
                if(dy < 0) {
                    if(prevState == 3) {
                        validCount = 1;
                    } else {
                        validCount = 0;
                    }
                } else {
                    if(prevState == 0) {
                        validCount++;
                    } else {
                        validCount = 0;
                    }
                }

                prevState = 2;
            } else if(bs.isFaceSturdy(level, pos, Direction.UP)) {
                if(dy < 0) {
                    validCount = 1;
                } else {
                    if(prevState == 0 || prevState == 1) {
                        validCount++;
                    } else {
                        validCount = 0;
                    }
                }

                prevState = 3;
            } else if(bs.isAir()) {
                if(dy < 0) {
                    if(validCount > 0) {
                        validCount++;
                    }
                } else {
                    validCount = Math.min(2, validCount + 1);
                }

                prevState = 0;
            } else if(CAN_SPAWN_IN_WATER && bs.getFluidState().is(Fluids.WATER)) {
                if(dy < 0) {
                    if(validCount > 0) {
                        validCount++;
                    }
                } else {
                    validCount = Math.min(2, validCount + 1);
                }

                prevState = 1;
            } else {
                prevState = -1;
                validCount = 0;
            }

            if(validCount > 2) {
                return dy < 0 ? pos.below() : pos.above();
            }
        }

        return null;
    }

    private SpawnCandidate nextSpawnCandidate(Player player, BlockPos pos) {
        var candidates = new ArrayList<SpawnCandidate>();
        var level = player.level();
        var tags = level.getBiome(pos).tags()
            .map(t -> t.location().getNamespace() + ":" + t.location().getPath())
            .collect(Collectors.toSet());

        // given tags without namespace match with any namespace
        level.getBiome(pos).tags()
            .map(t -> t.location().getPath())
            .forEach(t -> tags.add(t));

        var config = RCTMod.getInstance().getServerConfig();

        // flags to skip dimension processing
        var dimensionBlacklisted = config.dimensionBlacklist().contains(level.dimension().identifier().toString());
        var dimensionWhitelisted = config.dimensionWhitelist().isEmpty() || config.dimensionWhitelist().contains(level.dimension().identifier().toString());

        if(!dimensionBlacklisted && dimensionWhitelisted
        && config.biomeTagBlacklist().stream().noneMatch(tags::contains)
        && (config.biomeTagWhitelist().isEmpty() || config.biomeTagWhitelist().stream().anyMatch(tags::contains))) {

            RCTMod.getInstance().getTrainerManager().getAllData(PlayerState.get(player).getCurrentSeries())
                .filter(e -> this.isUnique(e.getValue().getTrainerTeam().getIdentity(), level, pos)
                    && e.getValue().getBiomeTagBlacklist().stream().noneMatch(tags::contains)
                    && (e.getValue().getBiomeTagWhitelist().isEmpty() || e.getValue().getBiomeTagWhitelist().stream().anyMatch(tags::contains)))
                .forEach(e -> {
                    var weight = this.computeWeight(player, e.getKey(), e.getValue());

                    if (weight > 0) {
                        candidates.add(new SpawnCandidate(e.getKey(), weight));
                    }
                });
        }

        // no candidates if dimension/biome blacklisted or not whitelisted
        return candidates.size() > 0 ? this.selectRandom(player.getRandom(), candidates) : null;
    }

    // based of: https://stackoverflow.com/a/6737362
    private SpawnCandidate selectRandom(RandomSource rng, List<SpawnCandidate> candidates) {
        var totalWeight = candidates
            .stream().map(c -> c.weight)
            .reduce(0D, (a, b) -> a + b);
        
        int i = 0;

        for(var r =  rng.nextDouble()*totalWeight; i < candidates.size() - 1; ++i) {
            r -= candidates.get(i).weight;
            if(r <= 0.0) break;
        }
        
        return candidates.get(i);
    }

    private double computeChance(Player player, String trainerId, TrainerMobData mobTr) {
        var ps = PlayerState.get(player);
        var config = RCTMod.getInstance().getServerConfig();
        var tm = RCTMod.getInstance().getTrainerManager();
        var playerLevel = Math.min(ps.getLevelCap(), tm.getPlayerLevel(player));
        var trainerLevel = LevelUtils.trainerLevel(mobTr);
        var chance = TRAINER_DIRECT_SPAWN_CHANCE;
        int maxDiff;

        if(!ps.isKeyTrainer(trainerId)) {
            maxDiff = Math.min(config.maxLevelDiff(), Math.max(MIN_LEVEL_DIFF, (int)(config.maxLevelDiff() * playerLevel/(double)LevelUtils.maxLevel())));
            chance /= NON_KEY_TRAINER_SPAWN_CHANCE_DIV;
        } else {
            maxDiff = config.maxLevelDiff();
        }

        var e = (1.0 - Math.min(maxDiff, Math.abs(playerLevel - trainerLevel))/(double)maxDiff);
        return chance * e * e;
    }

    private double computeWeight(Player player, String trainerId, TrainerMobData mobTr) {
        var ps = PlayerState.get(player);

        if(!ps.canBattle(trainerId)) {
            return 0;
        }

        var config = RCTMod.getInstance().getServerConfig();
        var tm = RCTMod.getInstance().getTrainerManager();
        var playerLevel = Math.min(ps.getLevelCap(), tm.getPlayerLevel(player));
        var trainerLevel = LevelUtils.trainerLevel(mobTr);
        var keyTrainerFactor = 1f;
        var isKey = ps.isKeyTrainer(trainerId);
        int maxDiff;

        if(isKey) {
            var a = (10 - Math.min(9, playerLevel/10))/2f;
            var b = Math.max(0, trainerLevel - playerLevel)*a + 1;
            keyTrainerFactor = KEY_TRAINER_SPAWN_WEIGHT_FACTOR/b;
            maxDiff = config.maxLevelDiff();
        } else {
            maxDiff = Math.min(config.maxLevelDiff(), Math.max(MIN_LEVEL_DIFF, (int)(config.maxLevelDiff() * playerLevel/(double)LevelUtils.maxLevel())));
        }

        var diff = Math.abs(playerLevel - trainerLevel);
        return diff > maxDiff ? 0 : ((maxDiff + 1) - diff)*mobTr.getSpawnWeightFactor()*keyTrainerFactor;
    }
}

package com.gitlab.srcmc.rctmod.fabric;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.battles.model.actor.AIBattleActor;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.ForfeitActionResponse;
import com.cobblemon.mod.common.battles.MoveActionResponse;
import com.gitlab.srcmc.rctmod.ModRegistries;
import com.gitlab.srcmc.rctmod.ModCommon;
import com.gitlab.srcmc.rctmod.api.RCTMod;
import com.gitlab.srcmc.rctmod.api.data.save.TrainerPlayerData;
import com.gitlab.srcmc.rctmod.api.data.sync.PlayerState;
import com.gitlab.srcmc.rctmod.api.service.TrainerManager;
import com.gitlab.srcmc.rctmod.world.entities.TrainerMob;
import com.gitlab.srcmc.rctmod.world.entities.TrainerAssociation;
import com.gitlab.srcmc.rctapi.api.trainer.TrainerPlayer;

import net.fabricmc.fabric.api.gametest.v1.CustomTestMethodInvoker;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;

/** Keeps registered trainer entity types ticking so their actual server AI goals run. */
public final class RCTTrainerTickGameTest implements CustomTestMethodInvoker {
    @GameTest(maxTicks = 400)
    public void loadedTrainerNetworkSnapshotRoundTrips(net.minecraft.gametest.framework.GameTestHelper context) throws Exception {
        var source = RCTMod.getInstance().getTrainerManager();
        long expected = source.getAllData().count();
        if (expected < 1000) throw new AssertionError("Real trainer datapack was not loaded: " + expected);
        var snapshot = TrainerManager.class.getDeclaredMethod("networkSnapshot");
        var load = TrainerManager.class.getDeclaredMethod("loadNetworkSnapshot", byte[].class);
        snapshot.setAccessible(true);
        load.setAccessible(true);
        byte[] payload = (byte[]) snapshot.invoke(source);
        var target = new TrainerManager();
        load.invoke(target, (Object) payload);
        long actual = target.getAllData().count();
        if (actual != expected) throw new AssertionError("Trainer snapshot count changed: " + expected + " -> " + actual);
        source.getAllData().forEach(entry -> {
            var before = entry.getValue().getTrainerTeam().getTeam();
            var after = target.getData(entry.getKey()).getTrainerTeam().getTeam();
            if (before.size() != after.size()) throw new AssertionError("Team size changed: " + entry.getKey());
            for (int i = 0; i < before.size(); i++) {
                if (!java.util.Arrays.equals(before.get(i).getHeldItems(), after.get(i).getHeldItems()))
                    throw new AssertionError("Held items changed: " + entry.getKey() + " slot " + i);
            }
        });
        System.out.println("[RCT GameTest] Round-tripped " + actual + " loaded trainers and their held items");
        context.succeed();
    }
    private static final int TICK_COUNT = 20;

    @GameTest(maxTicks = 400)
    public void measureTargetSearchWithLoadedTrainers(net.minecraft.gametest.framework.GameTestHelper context) {
        if (!Boolean.getBoolean("rct.perf.target")) { context.succeed(); return; }
        var manager = RCTMod.getInstance().getTrainerManager();
        var level = context.getLevel();
        var trainers = new java.util.ArrayList<TrainerMob>();
        var players = new java.util.ArrayList<net.minecraft.server.level.ServerPlayer>();
        var channels = new java.util.ArrayList<io.netty.channel.embedded.EmbeddedChannel>();
        try {
            var candidate = findEligibleTrainer(manager);
            for (int playerCount : new int[]{1, 2}) {
                while (players.size() < playerCount) {
                    var profile = new com.mojang.authlib.GameProfile(UUID.randomUUID(),
                            "rctperf" + UUID.randomUUID().toString().substring(0, 7));
                    var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(profile, false);
                    var player = new net.minecraft.server.level.ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
                    var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
                    channels.add(new io.netty.channel.embedded.EmbeddedChannel(connection));
                    level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
                    player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                    if (players.stream().anyMatch(other -> other.getUUID().equals(player.getUUID())))
                        throw new AssertionError("Benchmark players must have different UUIDs");
                    if (PlayerState.get(player) == null) PlayerState.initFor(player);
                    manager.getData(player).setCurrentSeries(candidate.seriesId());
                    int cap = PlayerState.get(player).getLevelCap();
                    if (cap < 1 || cap > 100) throw new AssertionError("Invalid player level cap: " + cap);
                    int partyLevel = players.isEmpty() ? Math.max(1, cap - 20) : cap;
                    var pokemon = PokemonProperties.Companion.parse("mewtwo level=" + partyLevel).create(player);
                    Cobblemon.INSTANCE.getStorage().getParty(player).add(pokemon);
                    player.setPos(Vec3.atCenterOf(context.absolutePos(new BlockPos(players.isEmpty() ? 5 : 250, 1, 5))));
                    players.add(player);
                }
            }
            for (int i = 0; i < 40; i++) {
                var mob = ModRegistries.Entities.TRAINER.get().create(level, EntitySpawnReason.COMMAND);
                if (mob == null) throw new AssertionError("Could not create benchmark trainer");
                mob.setPos(Vec3.atCenterOf(context.absolutePos(new BlockPos(4, 1, 4))));
                mob.setTrainerId(candidate.trainerId());
                mob.setPersistent(true);
                mob.setNoAi(true);
                if (!level.addFreshEntity(mob)) throw new AssertionError("Could not add benchmark trainer");
                trainers.add(mob);
            }
            // Entity section indexes update on world ticks after positioning.
            context.runAfterDelay(3, () -> {
                try {
                    measureTargetPhase(trainers, players, 1);
                    players.get(1).setPos(Vec3.atCenterOf(context.absolutePos(new BlockPos(6, 1, 5))));
                    context.runAfterDelay(3, () -> {
                        try { measureTargetPhase(trainers, players, 2); context.succeed(); }
                        catch (ReflectiveOperationException | RuntimeException | Error ex) { context.fail(Component.literal(ex.toString())); }
                        finally { cleanupTargetPerf(trainers, players, channels); }
                    });
                } catch (ReflectiveOperationException | RuntimeException | Error ex) {
                    cleanupTargetPerf(trainers, players, channels);
                    context.fail(Component.literal(ex.toString()));
                }
            });
        } catch (RuntimeException | Error failure) {
            cleanupTargetPerf(trainers, players, channels);
            context.fail(Component.literal(failure.toString()));
        }
    }

    private static void measureTargetPhase(List<TrainerMob> trainers,
            List<net.minecraft.server.level.ServerPlayer> players, int playerCount) throws ReflectiveOperationException {
        var method = TrainerMob.class.getDeclaredMethod("updateTarget");
        method.setAccessible(true);
        for (TrainerMob mob : trainers)
            setIntField(mob, "tickCount", Boolean.getBoolean("rct.perf.legacy") ? 0
                    : (int)Math.floorMod(-(long)mob.getUUID().hashCode(), 120));
        var inRange = trainers.getFirst().level().getEntitiesOfClass(net.minecraft.world.entity.player.Player.class,
                trainers.getFirst().getBoundingBox().inflate(128));
        for (int i = 0; i < playerCount; i++)
            if (!inRange.contains(players.get(i))) throw new AssertionError("Benchmark player is not indexed in range: " + i);
        if (playerCount == 1 && inRange.contains(players.get(1)))
            throw new AssertionError("Second benchmark player is unexpectedly in range");
        for (int count : new int[]{1, 10, 40}) {
            for (int warmup = 0; warmup < 20; warmup++)
                for (int i = 0; i < count; i++) method.invoke(trainers.get(i));
            if (trainers.getFirst().getTarget() == null) {
                var player = players.getFirst();
                int cap = PlayerState.get(player).getLevelCap();
                int required = RCTMod.getInstance().getTrainerManager().getData(trainers.getFirst()).getRequiredLevelCap(player);
                throw new AssertionError("No eligible benchmark player selected; cap=" + cap + " required=" + required
                        + " visible=" + player.canBeSeenByAnyone() + " creative=" + player.isCreative()
                        + " attackable=" + trainers.getFirst().canAttack(player) + " nearby=" + trainers.getFirst().level()
                        .getEntitiesOfClass(net.minecraft.world.entity.player.Player.class, trainers.getFirst().getBoundingBox().inflate(128)).size());
            }
            var manager = RCTMod.getInstance().getTrainerManager();
            var first = players.getFirst();
            var expected = first;
            if (playerCount == 2) {
                var second = players.get(1);
                var data = manager.getData(trainers.getFirst());
                int firstScore = Math.abs(manager.getPlayerLevel(first) - data.getRequiredLevelCap(first));
                int secondScore = Math.abs(manager.getPlayerLevel(second) - data.getRequiredLevelCap(second));
                if (firstScore == secondScore) throw new AssertionError("Benchmark players need distinct target scores");
                expected = firstScore < secondScore ? first : second;
            }
            if (trainers.getFirst().getTarget() != expected)
                throw new AssertionError("Target selection changed for " + playerCount + " players");
            long[] samples = new long[100];
            for (int sample = 0; sample < samples.length; sample++) {
                long started = System.nanoTime();
                for (int i = 0; i < count; i++) method.invoke(trainers.get(i));
                samples[sample] = System.nanoTime() - started;
            }
            java.util.Arrays.sort(samples);
            System.out.printf(java.util.Locale.ROOT,
                    "[RCT-TARGET-PERF] trainers=%d players=%d all_due_p50_ms=%.4f all_due_p95_ms=%.4f all_due_max_ms=%.4f%n",
                    count, playerCount, samples[50] / 1e6, samples[95] / 1e6, samples[99] / 1e6);
        }
        for (int tick = 0; tick < 120; tick++) for (TrainerMob mob : trainers) {
            mob.tickCount = tick;
            method.invoke(mob);
        }
        long[] tickSamples = new long[240];
        long total = 0;
        for (int tick = 0; tick < tickSamples.length; tick++) {
            long started = System.nanoTime();
            for (TrainerMob mob : trainers) { mob.tickCount = tick; method.invoke(mob); }
            tickSamples[tick] = System.nanoTime() - started;
            total += tickSamples[tick];
        }
        java.util.Arrays.sort(tickSamples);
        System.out.printf(java.util.Locale.ROOT,
                "[RCT-TICK-PERF] trainers=%d players=%d ticks=240 total_ms=%.4f p95_ms=%.4f p995_ms=%.4f max_ms=%.4f%n",
                trainers.size(), playerCount, total / 1e6, tickSamples[228] / 1e6,
                tickSamples[238] / 1e6, tickSamples[239] / 1e6);
    }

    private static void cleanupTargetPerf(List<TrainerMob> trainers, List<net.minecraft.server.level.ServerPlayer> players,
            List<io.netty.channel.embedded.EmbeddedChannel> channels) {
        for (TrainerMob mob : trainers) { RCTMod.getInstance().getTrainerSpawner().unregister(mob); mob.discard(); }
        for (var player : players) { player.level().getServer().getPlayerList().remove(player); player.discard(); }
        channels.forEach(io.netty.channel.embedded.EmbeddedChannel::close);
    }

    @GameTest
    public void targetingRunsOncePerIntervalWithPerTrainerPhase(net.minecraft.gametest.framework.GameTestHelper context) {
        var level = context.getLevel();
        var mob = new CountingTrainerMob(ModRegistries.Entities.TRAINER.get(), level);
        try {
            mob.setTrainerId(TrainerGameTestSupport.firstTrainerInLoadedSeries(RCTMod.getInstance().getTrainerManager()));
            mob.updates = 0;
            int first = -1;
            for (int tick = 1; tick <= 240; tick++) {
                int previous = mob.updates;
                setIntField(mob, "tickCount", tick);
                invokePrivate(mob, "updateTarget");
                if (mob.updates != previous) {
                    if (first < 0) first = tick;
                    else if (tick - first != 120) throw new AssertionError("Target interval changed: " + first + ", " + tick);
                }
            }
            if (mob.updates != 2) throw new AssertionError("Expected two target searches in 240 ticks, got " + mob.updates);
            UUID newUuid = UUID.randomUUID();
            mob.setUUID(newUuid);
            mob.updates = 0;
            int observed = -1;
            for (int tick = 1; tick <= 120; tick++) {
                int previous = mob.updates;
                setIntField(mob, "tickCount", tick);
                invokePrivate(mob, "updateTarget");
                if (mob.updates != previous) observed = tick;
            }
            int phase = (int)Math.floorMod(-(long)newUuid.hashCode(), 120);
            int expected = phase == 0 ? 120 : phase;
            if (mob.updates != 1 || observed != expected)
                throw new AssertionError("Changed UUID did not refresh target schedule: " + observed + " expected " + expected);
            context.succeed();
        } catch (ReflectiveOperationException | RuntimeException | Error failure) {
            context.fail(Component.literal(failure.toString()));
        } finally { mob.discard(); }
    }

    @GameTest
    public void trainerMobTicksWithItsTemptRangeAttribute(net.minecraft.gametest.framework.GameTestHelper context) {
        var manager = RCTMod.getInstance().getTrainerManager();
        var trainerId = TrainerGameTestSupport.firstTrainerInLoadedSeries(manager);
        var level = context.getLevel();
        var mob = ModRegistries.Entities.TRAINER.get().create(level, EntitySpawnReason.COMMAND);
        if (mob == null) {
            throw new AssertionError("Could not create the registered trainer entity");
        }

        mob.setPos(Vec3.atCenterOf(context.absolutePos(new BlockPos(2, 1, 2))));
        if (!level.addFreshEntity(mob)) {
            throw new AssertionError("Could not add the trainer entity to the GameTest world");
        }

        mob.setTrainerId(trainerId);
        mob.setPersistent(true);
        assertTemptRange(mob, "trainer mob");
        context.runAfterDelay(TICK_COUNT, () -> {
            try {
                if (!mob.isAlive()) {
                    throw new AssertionError("Trainer mob did not survive " + TICK_COUNT + " server ticks");
                }
                assertTemptRange(mob, "trainer mob after ticking");
            } catch (RuntimeException | Error failure) {
                context.fail(Component.literal(failure.getMessage() == null ? failure.toString() : failure.getMessage()));
                return;
            } finally {
                RCTMod.getInstance().getTrainerSpawner().unregister(mob);
                mob.discard();
            }
            context.succeed();
        });
    }

    @GameTest
    public void trainerMobDoesNotDespawnDuringBattle(net.minecraft.gametest.framework.GameTestHelper context) {
        var level = context.getLevel();
        var mob = new BattleGuardTrainerMob(ModRegistries.Entities.TRAINER.get(), level);
        mob.setPos(Vec3.atCenterOf(context.absolutePos(new BlockPos(2, 1, 2))));
        if (!level.addFreshEntity(mob)) {
            throw new AssertionError("Could not add the trainer entity to the GameTest world");
        }
        var opponent = context.makeMockServerPlayerInLevel();
        mob.setTestOpponent(opponent);

        try {
            setIntField(mob, "nearestAfkCheckCount", 6);
            setIntField(mob, "tickCount", 2400);
            invokePrivate(mob, "checkDespawnNearAfkPlayers");
            if (!mob.isAlive()) {
                throw new AssertionError("Trainer mob despawned from the AFK check during battle");
            }

            opponent.discard();
            var unseenTimeout = RCTMod.getInstance().getServerConfig().despawnTicksIfUnseen();
            if (unseenTimeout <= 0) {
                throw new AssertionError("GameTest requires unseen despawning to be enabled");
            }
            setIntField(mob, "lastTimeSeen", 0);
            setIntField(mob, "tickCount", ((unseenTimeout / 40) + 1) * 40);
            invokePrivate(mob, "checkDespawnIfUnseen");
            if (!mob.isAlive()) {
                throw new AssertionError("Trainer mob despawned from the unseen check during battle");
            }
        } catch (ReflectiveOperationException | RuntimeException | Error failure) {
            context.fail(Component.literal(failure.getMessage() == null ? failure.toString() : failure.getMessage()));
            return;
        } finally {
            RCTMod.getInstance().getTrainerSpawner().unregister(mob);
            mob.discard();
        }

        context.succeed();
    }

    @GameTest
    public void trainerAssociationTicksWithItsTemptRangeAttribute(net.minecraft.gametest.framework.GameTestHelper context) {
        var level = context.getLevel();
        var association = ModRegistries.Entities.TRAINER_ASSOCIATION.get().create(level, EntitySpawnReason.COMMAND);
        if (association == null) {
            throw new AssertionError("Could not create the registered trainer association entity");
        }

        association.setPos(Vec3.atCenterOf(context.absolutePos(new BlockPos(3, 1, 3))));
        if (!level.addFreshEntity(association)) {
            throw new AssertionError("Could not add the trainer association to the GameTest world");
        }

        association.setPersistenceRequired();
        assertTemptRange(association, "trainer association");
        context.runAfterDelay(TICK_COUNT, () -> {
            try {
                if (!association.isAlive()) {
                    throw new AssertionError("Trainer association did not survive " + TICK_COUNT + " server ticks");
                }
                assertTemptRange(association, "trainer association after ticking");
            } catch (RuntimeException | Error failure) {
                context.fail(Component.literal(failure.getMessage() == null ? failure.toString() : failure.getMessage()));
                return;
            } finally {
                association.discard();
            }
            context.succeed();
        });
    }

    @GameTest(maxTicks = 360)
    public void rctTrainerForfeitRunsVictoryAndCleanupCallbacks(net.minecraft.gametest.framework.GameTestHelper context) {
        var scenario = BattleForfeitScenario.start(context);
        scenario.poll(0);
    }

    @GameTest(maxTicks = 3000)
    public void rctPlayerVictoryAwardsConfiguredLootProgressMemoryAndAdvancement(net.minecraft.gametest.framework.GameTestHelper context) {
        var scenario = BattleVictoryScenario.start(context);
        scenario.poll(0);
    }

    private static void assertTemptRange(LivingEntity entity, String label) {
        if (!entity.getAttributes().hasAttribute(Attributes.TEMPT_RANGE)) {
            throw new AssertionError(label + " is missing minecraft:tempt_range");
        }
        var range = entity.getAttributeValue(Attributes.TEMPT_RANGE);
        if (!Double.isFinite(range) || range <= 0) {
            throw new AssertionError(label + " has invalid minecraft:tempt_range: " + range);
        }
    }

    private static void setIntField(TrainerMob mob, String fieldName, int value) throws ReflectiveOperationException {
        Class<?> type = mob.getClass();
        java.lang.reflect.Field field = null;
        while (type != null && field == null) {
            try {
                field = type.getDeclaredField(fieldName);
            } catch (NoSuchFieldException ignored) {
                type = type.getSuperclass();
            }
        }
        if (field == null) {
            throw new NoSuchFieldException(fieldName);
        }
        field.setAccessible(true);
        field.setInt(mob, value);
    }

    private static void invokePrivate(TrainerMob mob, String methodName) throws ReflectiveOperationException {
        var method = TrainerMob.class.getDeclaredMethod(methodName);
        method.setAccessible(true);
        method.invoke(mob);
    }

    private record TrainerCandidate(String trainerId, String seriesId) {}

    /** Drives one real server battle through Cobblemon's forfeit action and RCT's end callbacks. */
    private static final class BattleForfeitScenario {
        private static final int MAX_WAIT_TICKS = 240;
        private static final long MAX_WAIT_MILLIS = 15_000;

        private final net.minecraft.gametest.framework.GameTestHelper context;
        private final net.minecraft.server.level.ServerPlayer player;
        private final TrainerManager trainerManager = RCTMod.getInstance().getTrainerManager();
        private final com.cobblemon.mod.common.api.storage.party.PartyStore party;
        private final List<com.cobblemon.mod.common.pokemon.Pokemon> originalParty;
        private final String originalSeries;
        private final TrainerMob trainer;
        private final String playerTrainerId;
        private final String trainerId;
        private final Set<String> originalProgress;
        private final int originalMemoryCount;
        private final boolean ownsPlayerRegistration;
        private final long deadlineMillis;
        private com.cobblemon.mod.common.api.battles.model.PokemonBattle battle;
        private boolean forfeitSubmitted;
        private boolean cleaned;

        private static BattleForfeitScenario start(net.minecraft.gametest.framework.GameTestHelper context) {
            var player = context.makeMockServerPlayerInLevel();
            var trainerManager = RCTMod.getInstance().getTrainerManager();
            if (PlayerState.get(player) == null) {
                PlayerState.initFor(player);
            }

            var playerTrainerId = trainerManager.registerPlayer(player);
            var registry = ModCommon.RCT.getTrainerRegistry();
            var ownsPlayerRegistration = registry.getById(playerTrainerId, TrainerPlayer.class) == null;
            if (ownsPlayerRegistration) {
                registry.registerPlayer(playerTrainerId, player);
            }

            var party = Cobblemon.INSTANCE.getStorage().getParty(player);
            var originalParty = party.toGappyList();
            var playerData = trainerManager.getData(player);
            var originalSeries = playerData.getCurrentSeries();
            TrainerMob trainer = null;
            BattleForfeitScenario scenario = null;
            try {
                var candidate = findEligibleTrainer(trainerManager);
                playerData.setCurrentSeries(candidate.seriesId());
                var playerPokemonLevel = playerData.getLevelCap();
                if (playerPokemonLevel < 1 || playerPokemonLevel > 100) {
                    throw new AssertionError("Selected test series has invalid player level cap: " + playerPokemonLevel);
                }

                clearParty(party);
                for (int slot = 0; slot < 6; slot++) {
                    var pokemon = PokemonProperties.Companion.parse("blissey level=" + playerPokemonLevel).create(player);
                    pokemon.getMoveSet().clear();
                    pokemon.getMoveSet().setMove(0, Moves.INSTANCE.getByNameOrDummy("splash").create());
                    pokemon.heal();
                    if (!party.add(pokemon)) {
                        throw new AssertionError("Could not prepare the test player Pokémon party");
                    }
                }

                var level = context.getLevel();
                trainer = ModRegistries.Entities.TRAINER.get().create(level, EntitySpawnReason.COMMAND);
                if (trainer == null) {
                    throw new AssertionError("Could not create the registered trainer entity");
                }
                var spawnPos = context.absolutePos(new BlockPos(2, 1, 2));
                trainer.setPos(spawnPos.getX() + 0.5, spawnPos.getY(), spawnPos.getZ() + 0.5);
                // GameTest mock players are created at world origin, while test structures
                // can be placed far away. Keep both entity-backed actors in the loaded test area.
                player.setPos(spawnPos.getX() + 2.5, spawnPos.getY(), spawnPos.getZ() + 0.5);
                if (!level.addFreshEntity(trainer)) {
                    throw new AssertionError("Could not add the trainer to the GameTest world");
                }
                trainer.setTrainerId(candidate.trainerId());
                trainer.setPersistent(true);
                RCTMod.getInstance().getTrainerSpawner().register(trainer);
                if (!trainer.canBattleAgainst(player)) {
                    throw new AssertionError("Prepared server player is not eligible to battle " + candidate.trainerId());
                }

                scenario = new BattleForfeitScenario(context, player, trainer, playerTrainerId,
                    candidate.trainerId(), party, originalParty, originalSeries, ownsPlayerRegistration);
                trainer.startBattleWith(player);
                scenario.battle = BattleRegistry.getBattleByParticipatingPlayer(player);
                if (scenario.battle == null) {
                    throw new AssertionError("TrainerMob.startBattleWith did not create a Cobblemon battle. "
                        + BattleForfeitScenario.battleSetupSummary(registry, playerTrainerId, candidate.trainerId(), trainer, player));
                }
                if (trainerManager.getBattle(player.getUUID()).isEmpty()) {
                    throw new AssertionError("RCT did not register the active trainer battle callback state");
                }
                return scenario;
            } catch (RuntimeException | Error failure) {
                if (scenario != null) {
                    scenario.cleanup();
                } else {
                    if (trainer != null) {
                        RCTMod.getInstance().getTrainerSpawner().unregister(trainer);
                        trainer.discard();
                    }
                    clearParty(party);
                    restoreParty(party, originalParty);
                    playerData.setCurrentSeries(originalSeries);
                    if (ownsPlayerRegistration) {
                        registry.unregisterById(playerTrainerId);
                        trainerManager.unregisterPlayer(player);
                    }
                }
                throw failure;
            }
        }

        private static String battleSetupSummary(
                com.gitlab.srcmc.rctapi.api.trainer.TrainerRegistry registry,
                String playerTrainerId,
                String trainerId,
                TrainerMob trainer,
                net.minecraft.server.level.ServerPlayer player) {
            var playerTrainer = registry.getById(playerTrainerId, TrainerPlayer.class);
            var npcTrainer = registry.getById(trainerId, com.gitlab.srcmc.rctapi.api.trainer.TrainerNPC.class);
            var format = RCTMod.getInstance().getTrainerManager().getData(trainerId)
                .getTrainerTeam().getBattleFormat().getCobblemonBattleFormat().getBattleType();
            var playerTeam = playerTrainer == null ? new com.cobblemon.mod.common.pokemon.Pokemon[0] : playerTrainer.getTeam();
            var npcTeam = npcTrainer == null ? new com.cobblemon.mod.common.pokemon.Pokemon[0] : npcTrainer.getTeam();
            var playerUsable = java.util.Arrays.stream(playerTeam).filter(pokemon -> !pokemon.isFainted()).count();
            var npcUsable = java.util.Arrays.stream(npcTeam).filter(pokemon -> !pokemon.isFainted()).count();
            return "format=" + format.getActorsPerSide() + " actors/side, " + format.getSlotsPerActor() + " slots/actor"
                + "; player team=" + playerUsable + "/" + playerTeam.length
                + "; NPC team=" + npcUsable + "/" + npcTeam.length
                + "; player=" + player.blockPosition().toShortString() + " loaded=" + player.level().isLoaded(player.blockPosition())
                + "; NPC=" + trainer.blockPosition().toShortString() + " loaded=" + trainer.level().isLoaded(trainer.blockPosition())
                + "; same level=" + (player.level() == trainer.level());
        }

        private BattleForfeitScenario(
                net.minecraft.gametest.framework.GameTestHelper context,
                net.minecraft.server.level.ServerPlayer player,
                TrainerMob trainer,
                String playerTrainerId,
                String trainerId,
                com.cobblemon.mod.common.api.storage.party.PartyStore party,
                List<com.cobblemon.mod.common.pokemon.Pokemon> originalParty,
                String originalSeries,
                boolean ownsPlayerRegistration) {
            this.context = context;
            this.player = player;
            this.trainer = trainer;
            this.playerTrainerId = playerTrainerId;
            this.trainerId = trainerId;
            this.party = party;
            this.originalParty = originalParty;
            this.originalSeries = originalSeries;
            this.ownsPlayerRegistration = ownsPlayerRegistration;
            this.deadlineMillis = System.currentTimeMillis() + MAX_WAIT_MILLIS;
            this.originalProgress = Set.copyOf(this.trainerManager.getData(player).getDefeatedTrainerIds());
            this.originalMemoryCount = this.trainerManager.getBattleMemory(trainer).getDefeatByCount(trainerId, player);
        }

        private void poll(int ticks) {
            this.context.runAfterDelay(1, () -> {
                // GameTestServer.waitUntilNextTick() skips the normal server wait, while Cobblemon's
                // WaitDispatch delays against System.currentTimeMillis(). Pace this poll locally.
                paceGameTestPoll();
                String failureMessage = null;
                try {
                    var liveBattle = BattleRegistry.getBattle(this.battle.getBattleId());
                    if (!this.forfeitSubmitted && liveBattle != null) {
                        var playerActor = com.google.common.collect.Streams.stream(liveBattle.getActors())
                            .filter(actor -> actor.isForPlayer(this.player))
                            .findFirst()
                            .orElseThrow(() -> new AssertionError("Active battle has no player actor"));
                        if (playerActor.getMustChoose() && playerActor.getRequest() != null) {
                            playerActor.setActionResponses(Collections.nCopies(
                                playerActor.getActivePokemon().size(), new ForfeitActionResponse()));
                            this.forfeitSubmitted = true;
                        }
                    }

                    if (this.battle.getEnded()) {
                        boolean npcWon = this.battle.getWinners().stream().anyMatch(AIBattleActor.class::isInstance);
                        boolean playerLost = this.battle.getLosers().stream().anyMatch(actor -> actor.isForPlayer(this.player));
                        if (!this.forfeitSubmitted || !npcWon || !playerLost) {
                            throw new AssertionError("Cobblemon did not resolve the submitted forfeit as an NPC victory");
                        }

                        boolean managerCleaned = this.trainerManager.getBattle(this.player.getUUID()).isEmpty();
                        boolean trainerCleaned = !this.trainer.isInBattle() && this.trainer.getOpponent() == null;
                        boolean apiStateCleaned = ModCommon.RCT.getBattleManager().getState(this.battle.getBattleId()) == null;
                        boolean cobblemonRegistryCleaned = BattleRegistry.getBattle(this.battle.getBattleId()) == null;
                        if (managerCleaned && trainerCleaned && apiStateCleaned && cobblemonRegistryCleaned) {
                            var playerData = this.trainerManager.getData(this.player);
                            if (!playerData.getDefeatedTrainerIds().equals(this.originalProgress)) {
                                throw new AssertionError("A forfeited loss incorrectly awarded trainer-series progress");
                            }
                            var memoryCount = this.trainerManager.getBattleMemory(this.trainer)
                                .getDefeatByCount(this.trainerId, this.player);
                            if (memoryCount != this.originalMemoryCount) {
                                throw new AssertionError("A forfeited loss incorrectly incremented trainer defeat memory");
                            }
                            this.cleanup();
                            this.context.succeed();
                            return;
                        }
                    }
                } catch (RuntimeException | Error failure) {
                    failureMessage = "Exception while checking trainer battle lifecycle: "
                        + (failure.getMessage() == null ? failure.toString() : failure.getMessage());
                }

                if (failureMessage == null && (ticks >= MAX_WAIT_TICKS || System.currentTimeMillis() >= this.deadlineMillis)) {
                    failureMessage = "Battle victory/progress/cleanup callbacks did not settle within "
                        + MAX_WAIT_TICKS + " ticks / " + MAX_WAIT_MILLIS + " ms. " + this.lifecycleSnapshot();
                }

                if (failureMessage != null) {
                    this.cleanup();
                    this.context.fail(Component.literal(failureMessage));
                    return;
                }

                this.poll(ticks + 1);
            });
        }

        private String lifecycleSnapshot() {
            if (this.battle == null) {
                return "battle object is null";
            }
            var battleId = this.battle.getBattleId();
            var activeBattle = BattleRegistry.getBattle(battleId);
            var playerActor = activeBattle == null ? null : com.google.common.collect.Streams.stream(activeBattle.getActors())
                .filter(actor -> actor.isForPlayer(this.player)).findFirst().orElse(null);
            var actorState = playerActor == null ? "playerActor=null" : "playerActor{mustChoose="
                + playerActor.getMustChoose() + ", request=" + (playerActor.getRequest() != null)
                + ", responses=" + playerActor.getResponses().stream().map(response -> response.getClass().getSimpleName()).toList() + "}";
            var winnerIds = this.battle.getWinners().stream().map(actor -> actor.getUuid().toString()).toList();
            var loserIds = this.battle.getLosers().stream().map(actor -> actor.getUuid().toString()).toList();
            var mapped = this.trainerManager.getBattle(this.player.getUUID()).isPresent();
            var apiState = ModCommon.RCT.getBattleManager().getState(battleId) != null;
            return "ended=" + this.battle.getEnded() + ", forfeitSubmitted=" + this.forfeitSubmitted
                + ", winners=" + winnerIds + ", losers=" + loserIds
                + ", activeBattleInRegistry=" + (activeBattle != null) + ", " + actorState
                + ", trainerManagerMappingPresent=" + mapped + ", apiBattleStatePresent=" + apiState
                + ", cobblemonBattleRegistryPresent=" + (activeBattle != null)
                + ", trainerIsInBattle=" + this.trainer.isInBattle()
                + ", trainerOpponent=" + (this.trainer.getOpponent() == null ? "null" : this.trainer.getOpponent().getUUID());
        }

        private void cleanup() {
            if (this.cleaned) {
                return;
            }
            this.cleaned = true;
            try {
                var active = this.battle == null
                    ? BattleRegistry.getBattleByParticipatingPlayer(this.player)
                    : BattleRegistry.getBattle(this.battle.getBattleId());
                if (active != null) {
                    active.stop();
                }
                this.trainerManager.removeBattle(this.player.getUUID());
                this.trainer.discard();
            } finally {
                clearParty(this.party);
                restoreParty(this.party, this.originalParty);
                this.trainerManager.getData(this.player).setCurrentSeries(this.originalSeries);
                if (this.ownsPlayerRegistration) {
                    ModCommon.RCT.getTrainerRegistry().unregisterById(this.playerTrainerId);
                    this.trainerManager.unregisterPlayer(this.player);
                }
            }
        }
    }

    /** Drives a real Showdown win and checks the configured trainer reward and RCT callbacks. */
    private static final class BattleVictoryScenario {
        private static final int MAX_WAIT_TICKS = 2_400;
        private static final long MAX_WAIT_MILLIS = 120_000;
        private static final String TEST_MOVE = "dragonrage";

        private final net.minecraft.gametest.framework.GameTestHelper context;
        private final net.minecraft.server.level.ServerPlayer player;
        private final TrainerManager trainerManager = RCTMod.getInstance().getTrainerManager();
        private final com.cobblemon.mod.common.api.storage.party.PartyStore party;
        private final List<com.cobblemon.mod.common.pokemon.Pokemon> originalParty;
        private final String originalSeries;
        private final TrainerMob trainer;
        private final String playerTrainerId;
        private final String trainerId;
        private final Set<String> originalProgress;
        private final Set<String> originalPlayerStateProgress;
        private final int originalPlayerStateDefeats;
        private final int originalMemoryCount;
        private final List<com.cobblemon.mod.common.pokemon.Pokemon> npcParty;
        private final List<Integer> npcHealth;
        private final List<net.minecraft.world.item.ItemStack> expectedLoot;
        private final Set<UUID> originalItemEntities;
        private final net.minecraft.advancements.AdvancementHolder defeatAnyAdvancement;
        private final boolean advancementWasDone;
        private final boolean ownsPlayerRegistration;
        private final long deadlineMillis;
        private com.cobblemon.mod.common.api.battles.model.PokemonBattle battle;
        private Object lastSubmittedRequest;
        private int lastSubmittedTurn = -1;
        private int moveActionsSubmitted;
        private int npcStartingHp = -1;
        private int lastResponseQueueCount;
        private String lastDispatchResultClass = "none";
        private int observedTurn = -1;
        private boolean observedMustChoose;
        private String observedRequestClass = "none";
        private int observedNpcHp = -1;
        private int observedPlayerHp = -1;
        private boolean cleaned;

        private static BattleVictoryScenario start(net.minecraft.gametest.framework.GameTestHelper context) {
            var player = context.makeMockServerPlayerInLevel();
            var trainerManager = RCTMod.getInstance().getTrainerManager();
            if (PlayerState.get(player) == null) {
                PlayerState.initFor(player);
            }
            var playerState = PlayerState.get(player);
            var playerTrainerId = trainerManager.registerPlayer(player);
            var registry = ModCommon.RCT.getTrainerRegistry();
            var ownsPlayerRegistration = registry.getById(playerTrainerId, TrainerPlayer.class) == null;
            if (ownsPlayerRegistration) {
                registry.registerPlayer(playerTrainerId, player);
            }

            var party = Cobblemon.INSTANCE.getStorage().getParty(player);
            var originalParty = party.toGappyList();
            var playerData = trainerManager.getData(player);
            var originalSeries = playerData.getCurrentSeries();
            TrainerMob trainer = null;
            BattleVictoryScenario scenario = null;
            net.minecraft.advancements.AdvancementHolder defeatAnyAdvancement = null;
            boolean advancementWasDone = false;
            List<com.cobblemon.mod.common.pokemon.Pokemon> npcParty = List.of();
            List<Integer> npcHealth = List.of();
            try {
                var candidate = findEligibleTrainer(trainerManager, eligible -> {
                    var node = trainerManager.getSeriesManager().getGraph(eligible.seriesId()).get(eligible.trainerId());
                    // Only connected series nodes award progression; roaming trainers
                    // can award loot and defeat memory without advancing a series.
                    if (node == null || node.isAlone()) return false;
                    var trainerData = registry.getById(eligible.trainerId(), com.gitlab.srcmc.rctapi.api.trainer.TrainerNPC.class);
                    if (trainerData == null || trainerData.getTeam().length < 1
                            || trainerData.getTeam().length > 3) return false;
                    for (var pokemon : trainerData.getTeam()) {
                        for (var type : pokemon.getTypes()) {
                            if (type.getShowdownId().equals("fairy")) return false;
                        }
                    }
                    return true;
                });
                playerData.setCurrentSeries(candidate.seriesId());
                var playerPokemonLevel = playerData.getLevelCap();
                if (playerPokemonLevel < 1 || playerPokemonLevel > 100) {
                    throw new AssertionError("Selected test series has invalid player level cap: " + playerPokemonLevel);
                }

                clearParty(party);
                for (int slot = 0; slot < 6; slot++) {
                    var pokemon = PokemonProperties.Companion.parse("mewtwo nature=timid level=" + playerPokemonLevel).create(player);
                    // Keep the outcome independent of random player IVs/nature:
                    // the fixture must survive and act before this low-level NPC.
                    pokemon.getIvs().set(com.cobblemon.mod.common.api.pokemon.stats.Stats.SPEED, 31);
                    pokemon.getIvs().set(com.cobblemon.mod.common.api.pokemon.stats.Stats.HP, 31);
                    pokemon.getIvs().set(com.cobblemon.mod.common.api.pokemon.stats.Stats.DEFENCE, 31);
                    pokemon.getEvs().set(com.cobblemon.mod.common.api.pokemon.stats.Stats.SPEED, 252);
                    pokemon.getEvs().set(com.cobblemon.mod.common.api.pokemon.stats.Stats.HP, 252);
                    pokemon.getEvs().set(com.cobblemon.mod.common.api.pokemon.stats.Stats.DEFENCE, 4);
                    pokemon.getMoveSet().clear();
                    pokemon.getMoveSet().setMove(0, Moves.INSTANCE.getByNameOrDummy(TEST_MOVE).create());
                    pokemon.heal();
                    if (!party.add(pokemon)) {
                        throw new AssertionError("Could not prepare the test player Pokémon party");
                    }
                }

                var level = context.getLevel();
                trainer = new SeededTrainerMob(ModRegistries.Entities.TRAINER.get(), level);
                var spawnPos = context.absolutePos(new BlockPos(2, 1, 2));
                trainer.setPos(spawnPos.getX() + 0.5, spawnPos.getY(), spawnPos.getZ() + 0.5);
                player.setPos(spawnPos.getX() + 2.5, spawnPos.getY(), spawnPos.getZ() + 0.5);
                if (!level.addFreshEntity(trainer)) {
                    throw new AssertionError("Could not add the trainer to the GameTest world");
                }
                trainer.setTrainerId(candidate.trainerId());
                trainer.setPersistent(true);
                RCTMod.getInstance().getTrainerSpawner().register(trainer);
                if (!trainer.canBattleAgainst(player)) {
                    throw new AssertionError("Prepared server player is not eligible to battle " + candidate.trainerId());
                }

                var npcTrainer = registry.getById(candidate.trainerId(), com.gitlab.srcmc.rctapi.api.trainer.TrainerNPC.class);
                if (npcTrainer == null || npcTrainer.getTeam().length == 0) {
                    throw new AssertionError("Selected trainer has no registered NPC Pokémon team");
                }
                npcParty = List.of(npcTrainer.getTeam());
                npcHealth = npcParty.stream().map(com.cobblemon.mod.common.pokemon.Pokemon::getCurrentHealth).toList();
                var loot = predictNonEmptyLoot(trainer, player);
                var advancement = level.getServer().getAdvancements().get(
                    net.minecraft.resources.Identifier.fromNamespaceAndPath("rctmod", "trainers/defeat_any"));
                if (advancement == null) {
                    throw new AssertionError("Could not find the RCT defeat_any advancement");
                }
                defeatAnyAdvancement = advancement;
                advancementWasDone = player.getAdvancements().getOrStartProgress(advancement).isDone();
                if (advancementWasDone) {
                    player.getAdvancements().revoke(advancement, "defeat_any");
                }

                scenario = new BattleVictoryScenario(context, player, trainer, playerTrainerId, candidate.trainerId(),
                    party, originalParty, originalSeries, Set.copyOf(trainerManager.getData(player).getDefeatedTrainerIds()),
                    Set.copyOf(playerState.getDefeatedTrainerIds()), playerState.getTrainerDefeatCount(candidate.trainerId()),
                    npcParty, npcHealth, loot, ownsPlayerRegistration,
                    advancement, advancementWasDone);
                System.out.println("[RCT GameTest] trainer-victory setup: trainer=" + candidate.trainerId()
                    + ", series=" + candidate.seriesId() + ", connectedNode=true"
                    + ", naturalNpcHealth=" + npcHealth + ", playerLevel=" + playerPokemonLevel);
                trainer.startBattleWith(player);
                scenario.battle = BattleRegistry.getBattleByParticipatingPlayer(player);
                if (scenario.battle == null) {
                    throw new AssertionError("TrainerMob.startBattleWith did not create a Cobblemon battle. "
                        + BattleForfeitScenario.battleSetupSummary(registry, playerTrainerId, candidate.trainerId(), trainer, player));
                }
                if (trainerManager.getBattle(player.getUUID()).isEmpty()) {
                    throw new AssertionError("RCT did not register the active trainer battle callback state");
                }
                return scenario;
            } catch (RuntimeException | Error failure) {
                if (scenario != null) {
                    scenario.cleanup();
                } else {
                    if (defeatAnyAdvancement != null && advancementWasDone) {
                        player.getAdvancements().award(defeatAnyAdvancement, "defeat_any");
                    }
                    for (int index = 0; index < npcParty.size(); index++) {
                        npcParty.get(index).setCurrentHealth(npcHealth.get(index));
                    }
                    if (trainer != null) {
                        RCTMod.getInstance().getTrainerSpawner().unregister(trainer);
                        trainer.discard();
                    }
                    clearParty(party);
                    restoreParty(party, originalParty);
                    playerData.setCurrentSeries(originalSeries);
                    if (ownsPlayerRegistration) {
                        registry.unregisterById(playerTrainerId);
                        trainerManager.unregisterPlayer(player);
                    }
                }
                throw failure;
            }
        }

        private static List<net.minecraft.world.item.ItemStack> predictNonEmptyLoot(TrainerMob trainer,
                net.minecraft.server.level.ServerPlayer player) {
            var level = (net.minecraft.server.level.ServerLevel) trainer.level();
            var lootTable = level.getServer().reloadableRegistries().getLootTable(
                net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE,
                    RCTMod.getInstance().getTrainerManager().getData(trainer).getLootTableResource()));
            var params = new LootParams.Builder(level)
                .withParameter(LootContextParams.THIS_ENTITY, trainer)
                .withParameter(LootContextParams.ORIGIN, trainer.position())
                .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().generic())
                .withParameter(LootContextParams.LAST_DAMAGE_PLAYER, player)
                .withLuck(RCTMod.getInstance().getTrainerManager().getData(player)
                    .getBonusLuck((int)(player.getLuck() * com.gitlab.srcmc.rctmod.api.data.pack.SeriesMetaData.MAX_DIFFICULTY)))
                .create(LootContextParamSets.ENTITY);
            var trainerManager = RCTMod.getInstance().getTrainerManager();
            var battleMemory = trainerManager.getBattleMemory(trainer);
            var originalMemoryCount = battleMemory.getDefeatByCount(trainer.getTrainerId(), player);
            var playerState = PlayerState.get(player);
            var originalPlayerDefeats = playerState.getTrainerDefeatCount(trainer.getTrainerId());
            try {
                // Victory rewards are generated after distributeRewards increments defeat memory.
                battleMemory.setDefeatedBy(trainer.getTrainerId(), player, originalMemoryCount + 1);
                for (long seed = 1; seed < 10_000; seed++) {
                    var generated = new java.util.ArrayList<net.minecraft.world.item.ItemStack>();
                    lootTable.getRandomItems(params, seed, generated::add);
                    if (!generated.isEmpty()) {
                        if (!(trainer instanceof SeededTrainerMob seededTrainer)) {
                            throw new AssertionError("Victory reward scenario requires its test-only loot seed fixture");
                        }
                        seededTrainer.setTestLootTableSeed(seed);
                        return List.copyOf(generated);
                    }
                }
                throw new AssertionError("Configured trainer reward table generated no loot for any test seed");
            } finally {
                battleMemory.setDefeatedBy(trainer.getTrainerId(), player, originalMemoryCount);
                playerState.setDefeats(trainer.getTrainerId(), originalPlayerDefeats);
            }
        }

        private BattleVictoryScenario(net.minecraft.gametest.framework.GameTestHelper context,
                net.minecraft.server.level.ServerPlayer player, TrainerMob trainer, String playerTrainerId,
                String trainerId, com.cobblemon.mod.common.api.storage.party.PartyStore party,
                List<com.cobblemon.mod.common.pokemon.Pokemon> originalParty, String originalSeries,
                Set<String> originalProgress, Set<String> originalPlayerStateProgress,
                int originalPlayerStateDefeats,
                List<com.cobblemon.mod.common.pokemon.Pokemon> npcParty, List<Integer> npcHealth,
                List<net.minecraft.world.item.ItemStack> expectedLoot, boolean ownsPlayerRegistration,
                net.minecraft.advancements.AdvancementHolder defeatAnyAdvancement,
                boolean advancementWasDone) {
            this.context = context;
            this.player = player;
            this.trainer = trainer;
            this.playerTrainerId = playerTrainerId;
            this.trainerId = trainerId;
            this.party = party;
            this.originalParty = originalParty;
            this.originalSeries = originalSeries;
            this.originalProgress = originalProgress;
            this.originalPlayerStateProgress = originalPlayerStateProgress;
            this.originalPlayerStateDefeats = originalPlayerStateDefeats;
            this.originalMemoryCount = this.trainerManager.getBattleMemory(trainer).getDefeatByCount(trainerId, player);
            this.npcParty = npcParty;
            this.npcHealth = npcHealth;
            this.expectedLoot = expectedLoot;
            this.originalItemEntities = trainer.level().getEntitiesOfClass(ItemEntity.class,
                new AABB(trainer.blockPosition()).inflate(8)).stream().map(ItemEntity::getUUID).collect(java.util.stream.Collectors.toSet());
            this.defeatAnyAdvancement = defeatAnyAdvancement;
            this.advancementWasDone = advancementWasDone;
            this.ownsPlayerRegistration = ownsPlayerRegistration;
            this.deadlineMillis = System.currentTimeMillis() + MAX_WAIT_MILLIS;
        }

        private void poll(int ticks) {
            this.context.runAfterDelay(1, () -> {
                paceGameTestPoll();
                String failureMessage = null;
                try {
                    var liveBattle = BattleRegistry.getBattle(this.battle.getBattleId());
                    if (liveBattle != null) {
                        var playerActor = com.google.common.collect.Streams.stream(liveBattle.getActors())
                            .filter(actor -> actor.isForPlayer(this.player)).findFirst()
                            .orElseThrow(() -> new AssertionError("Active battle has no player actor"));
                        var request = playerActor.getRequest();
                        int turn = liveBattle.getTurn();
                        this.observedTurn = turn;
                        this.observedMustChoose = playerActor.getMustChoose();
                        this.observedRequestClass = request == null ? "null" : request.getClass().getName();
                        var playerActive = playerActor.getActivePokemon();
                        this.observedPlayerHp = playerActive.isEmpty() || playerActive.get(0).getBattlePokemon() == null
                            ? -1 : playerActive.get(0).getBattlePokemon().getHealth();
                        var npcActor = com.google.common.collect.Streams.stream(liveBattle.getActors())
                            .filter(AIBattleActor.class::isInstance).findFirst()
                            .orElseThrow(() -> new AssertionError("Active battle has no NPC actor"));
                        var activeNpcPokemon = npcActor.getActivePokemon();
                        this.observedNpcHp = activeNpcPokemon.isEmpty() || activeNpcPokemon.get(0).getBattlePokemon() == null
                            ? -1 : activeNpcPokemon.get(0).getBattlePokemon().getHealth();
                        if (playerActor.getMustChoose() && request != null
                                && (request != this.lastSubmittedRequest || turn != this.lastSubmittedTurn)) {
                            if (activeNpcPokemon.size() == 1 && activeNpcPokemon.get(0).getBattlePokemon() != null) {
                                int hp = activeNpcPokemon.get(0).getBattlePokemon().getHealth();
                                if (hp <= 0) {
                                    throw new AssertionError("NPC battle Pokémon was not alive when the player was asked to act: " + hp);
                                }
                                if (this.npcStartingHp < 0) this.npcStartingHp = hp;
                                if (this.moveActionsSubmitted >= 12) {
                                    throw new AssertionError("Player victory exceeded the 12-action bound; NPC starting HP="
                                        + this.npcStartingHp + ", current HP=" + hp);
                                }
                                int actionSlots = playerActor.getActivePokemon().size();
                                if (actionSlots != 1) {
                                    throw new AssertionError("Expected a single active Pokémon action slot, got " + actionSlots);
                                }
                                var response = new MoveActionResponse(TEST_MOVE, activeNpcPokemon.get(0).getPNX(), null);
                                var responses = Collections.nCopies(playerActor.getActivePokemon().size(), response);
                                playerActor.setActionResponses(responses);
                                this.lastDispatchResultClass = response.getClass().getName();
                                this.lastResponseQueueCount = responses.size();
                                this.lastSubmittedRequest = request;
                                this.lastSubmittedTurn = turn;
                                this.moveActionsSubmitted++;
                            }
                        }
                    }

                    if (this.battle.getEnded()) {
                        boolean playerWon = this.battle.getWinners().stream().anyMatch(actor -> actor.isForPlayer(this.player));
                        boolean npcLost = this.battle.getLosers().stream().anyMatch(AIBattleActor.class::isInstance);
                        if (this.moveActionsSubmitted == 0 || this.npcStartingHp <= 0 || !playerWon || !npcLost) {
                            throw new AssertionError("Showdown did not resolve the submitted Dragon Rage actions as a player victory");
                        }
                        if (this.trainerManager.getBattle(this.player.getUUID()).isPresent()
                                || this.trainer.isInBattle() || this.trainer.getOpponent() != null
                                || ModCommon.RCT.getBattleManager().getState(this.battle.getBattleId()) != null
                                || BattleRegistry.getBattle(this.battle.getBattleId()) != null) {
                            // RCTAPI queues removal for SERVER_POST after BATTLE_VICTORY.
                            // Observe that real cleanup rather than requiring same-tick removal.
                            if (ticks >= MAX_WAIT_TICKS || System.currentTimeMillis() >= this.deadlineMillis) {
                                throw new AssertionError("Trainer battle callbacks did not clean up all active battle state: "
                                    + this.timeoutSnapshot());
                            }
                            this.poll(ticks + 1);
                            return;
                        }

                        var playerData = this.trainerManager.getData(this.player);
                        if (!playerData.getDefeatedTrainerIds().contains(this.trainerId)
                                || playerData.getDefeatedTrainerIds().equals(this.originalProgress)) {
                            throw new AssertionError("Player victory did not add trainer-series progress");
                        }
                        var memoryCount = this.trainerManager.getBattleMemory(this.trainer)
                            .getDefeatByCount(this.trainerId, this.player);
                        if (memoryCount != this.originalMemoryCount + 1) {
                            throw new AssertionError("Player victory did not increment trainer defeat memory exactly once: " + memoryCount);
                        }
                        var advancement = this.player.level().getServer().getAdvancements().get(
                            net.minecraft.resources.Identifier.fromNamespaceAndPath("rctmod", "trainers/defeat_any"));
                if (advancement == null || !this.player.getAdvancements().getOrStartProgress(advancement).isDone()) {
                            throw new AssertionError("Player victory did not award rctmod:trainers/defeat_any");
                        }

                        var rewardItems = this.trainer.level().getEntitiesOfClass(ItemEntity.class,
                            new AABB(this.trainer.blockPosition()).inflate(8)).stream()
                            .filter(item -> !this.originalItemEntities.contains(item.getUUID()))
                            .map(ItemEntity::getItem).toList();
                        if (!sameItemStacks(this.expectedLoot, rewardItems)) {
                            throw new AssertionError("Victory loot did not match configured trainer reward table: expected "
                                + this.expectedLoot + " but found " + rewardItems);
                        }

                        var expectedSummary = itemSummary(this.expectedLoot);
                        var observedSummary = itemSummary(rewardItems);
                        boolean defeatAnyAwarded = this.player.getAdvancements()
                            .getOrStartProgress(this.defeatAnyAdvancement).isDone();
                        this.cleanup();
                        System.out.println("[RCT GameTest] trainer-victory trainerId=" + this.trainerId
                            + " showdown=PLAYER_WIN actions=" + this.moveActionsSubmitted + " npcStartingHp=" + this.npcStartingHp
                            + " lootExpected=" + expectedSummary + " lootObserved=" + observedSummary
                            + " memory=" + this.originalMemoryCount + "->" + memoryCount
                            + " progress=awarded advancement=rctmod:trainers/defeat_any awarded="
                            + defeatAnyAwarded
                            + " cleanup=complete");
                        this.context.succeed();
                        return;
                    }
                } catch (RuntimeException | Error failure) {
                    failure.printStackTrace();
                    failureMessage = "Exception while checking trainer victory lifecycle: "
                        + (failure.getMessage() == null ? failure.toString() : failure.getMessage());
                }
                if (failureMessage == null && (ticks >= MAX_WAIT_TICKS || System.currentTimeMillis() >= this.deadlineMillis)) {
                    failureMessage = "Showdown victory/reward/progress/cleanup did not settle within " + MAX_WAIT_TICKS
                        + " ticks / " + MAX_WAIT_MILLIS + " ms. " + this.timeoutSnapshot();
                }
                if (failureMessage != null) {
                    this.cleanup();
                    this.context.fail(Component.literal(failureMessage));
                    return;
                }
                this.poll(ticks + 1);
            });
        }

        private String timeoutSnapshot() {
            var battleActive = this.battle == null ? null : BattleRegistry.getBattle(this.battle.getBattleId());
            var battleEnded = this.battle != null && this.battle.getEnded();
            var nearbyEntities = this.trainer.level().getEntitiesOfClass(net.minecraft.world.entity.Entity.class,
                new AABB(this.trainer.blockPosition()).inflate(8)).stream()
                .map(entity -> entity.getType() + "@" + entity.blockPosition() + "#" + entity.getId()
                    + (entity.isAlive() ? ":alive" : ":dead"))
                .toList();
            return "snapshot{actions=" + this.moveActionsSubmitted + ",turn=" + this.observedTurn
                + ",mustChoose=" + this.observedMustChoose + ",request=" + this.observedRequestClass
                + ",lastRequestTurn=" + this.lastSubmittedTurn + ",dispatchResult=" + this.lastDispatchResultClass
                + ",responseQueueCount=" + this.lastResponseQueueCount + ",playerHp=" + this.observedPlayerHp
                + ",npcHp=" + this.observedNpcHp + ",battleActive=" + (battleActive != null)
                + ",battleEnded=" + battleEnded + ",entities=" + nearbyEntities + "}";
        }

        private static boolean sameItemStacks(List<net.minecraft.world.item.ItemStack> expected,
                List<net.minecraft.world.item.ItemStack> actual) {
            for (int expectedIndex = 0; expectedIndex < expected.size(); expectedIndex++) {
                var expectedStack = expected.get(expectedIndex);
                boolean alreadyCounted = false;
                for (int previousIndex = 0; previousIndex < expectedIndex; previousIndex++) {
                    if (net.minecraft.world.item.ItemStack.isSameItemSameComponents(expected.get(previousIndex), expectedStack)) {
                        alreadyCounted = true;
                        break;
                    }
                }
                if (alreadyCounted) continue;
                int expectedCount = expected.stream()
                    .filter(stack -> net.minecraft.world.item.ItemStack.isSameItemSameComponents(stack, expectedStack))
                    .mapToInt(net.minecraft.world.item.ItemStack::getCount).sum();
                int actualCount = actual.stream()
                    .filter(stack -> net.minecraft.world.item.ItemStack.isSameItemSameComponents(stack, expectedStack))
                    .mapToInt(net.minecraft.world.item.ItemStack::getCount).sum();
                if (expectedCount != actualCount) return false;
            }
            return actual.stream().allMatch(actualStack -> expected.stream()
                .anyMatch(expectedStack -> net.minecraft.world.item.ItemStack.isSameItemSameComponents(expectedStack, actualStack)));
        }

        private static String itemSummary(List<net.minecraft.world.item.ItemStack> stacks) {
            return stacks.stream().map(stack -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem())
                + "x" + stack.getCount()).sorted().toList().toString();
        }

        private void cleanup() {
            if (this.cleaned) return;
            this.cleaned = true;
            try {
                var active = this.battle == null ? BattleRegistry.getBattleByParticipatingPlayer(this.player)
                    : BattleRegistry.getBattle(this.battle.getBattleId());
                if (active != null) active.stop();
                this.trainerManager.removeBattle(this.player.getUUID());
                this.trainer.discard();
            } finally {
                var itemArea = new AABB(this.trainer.blockPosition()).inflate(8);
                this.trainer.level().getEntitiesOfClass(ItemEntity.class, itemArea)
                    .stream().filter(item -> !this.originalItemEntities.contains(item.getUUID())).forEach(ItemEntity::discard);
                for (int index = 0; index < this.npcParty.size(); index++) {
                    this.npcParty.get(index).setCurrentHealth(this.npcHealth.get(index));
                }
                clearParty(this.party);
                restoreParty(this.party, this.originalParty);
                var playerData = this.trainerManager.getData(this.player);
                playerData.setCurrentSeries(this.originalSeries);
                var playerState = PlayerState.get(this.player);
                for (var id : Set.copyOf(playerState.getDefeatedTrainerIds())) {
                    if (!this.originalPlayerStateProgress.contains(id)) playerState.removeProgressDefeat(id);
                }
                for (var id : this.originalPlayerStateProgress) playerState.addProgressDefeat(id);
                this.trainerManager.getBattleMemory(this.trainer).setDefeatedBy(this.trainerId, this.player, this.originalMemoryCount);
                playerState.setDefeats(this.trainerId, this.originalPlayerStateDefeats);
                if (this.advancementWasDone) {
                    this.player.getAdvancements().award(this.defeatAnyAdvancement, "defeat_any");
                } else {
                    this.player.getAdvancements().revoke(this.defeatAnyAdvancement, "defeat_any");
                }
                for (var id : Set.copyOf(playerData.getDefeatedTrainerIds())) {
                    if (!this.originalProgress.contains(id)) playerData.removeProgressDefeat(id);
                }
                if (this.ownsPlayerRegistration) {
                    ModCommon.RCT.getTrainerRegistry().unregisterById(this.playerTrainerId);
                    this.trainerManager.unregisterPlayer(this.player);
                }
            }
        }
    }

    /** Test-only override for deterministic loot-table seeds; production reward handling remains untouched. */
    private static final class SeededTrainerMob extends TrainerMob {
        private long testLootTableSeed;

        private SeededTrainerMob(net.minecraft.world.entity.EntityType<? extends net.minecraft.world.entity.PathfinderMob> type,
                net.minecraft.world.level.Level level) {
            super(type, level);
        }

        @Override
        public long getLootTableSeed() {
            return this.testLootTableSeed;
        }

        private void setTestLootTableSeed(long seed) {
            this.testLootTableSeed = seed;
        }
    }

    private static final class CountingTrainerMob extends TrainerMob {
        int updates;
        private CountingTrainerMob(net.minecraft.world.entity.EntityType<? extends net.minecraft.world.entity.PathfinderMob> type,
                net.minecraft.world.level.Level level) { super(type, level); }
        @Override public void setTarget(LivingEntity target) { updates++; super.setTarget(target); }
    }

    private static final class BattleGuardTrainerMob extends TrainerMob {
        private BattleGuardTrainerMob(net.minecraft.world.entity.EntityType<? extends net.minecraft.world.entity.PathfinderMob> type,
                net.minecraft.world.level.Level level) {
            super(type, level);
        }

        private void setTestOpponent(net.minecraft.world.entity.player.Player player) {
            this.setOpponent(player);
        }
    }

    private static void paceGameTestPoll() {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(50);
        long remaining;
        while ((remaining = deadline - System.nanoTime()) > 0 && !Thread.currentThread().isInterrupted()) {
            java.util.concurrent.locks.LockSupport.parkNanos(remaining);
        }
    }

    private static TrainerCandidate findEligibleTrainer(TrainerManager manager) {
        return findEligibleTrainer(manager, candidate -> true);
    }

    private static TrainerCandidate findEligibleTrainer(TrainerManager manager,
            java.util.function.Predicate<TrainerCandidate> additionalEligibility) {
        var seriesManager = manager.getSeriesManager();
        return manager.getAllData()
            .filter(entry -> {
                var format = entry.getValue().getTrainerTeam().getBattleFormat().getCobblemonBattleFormat();
                return format.getBattleType().getActorsPerSide() == 1 && format.getBattleType().getSlotsPerActor() == 1;
            })
            .flatMap(entry -> entry.getValue().getSeries()
                .filter(seriesId -> !seriesId.equals("empty") && !seriesId.equals("freeroam"))
                .filter(seriesId -> seriesManager.getGraph(seriesId).size() > 0)
                .map(seriesId -> new TrainerCandidate(entry.getKey(), seriesId)))
            .filter(candidate -> {
                var data = manager.getData(candidate.trainerId());
                return data.getMissingSeriesRequirements(Map.of()).findAny().isEmpty()
                    && data.getMissingRequirements(Set.of()).findAny().isEmpty();
            })
            .filter(additionalEligibility)
            .findFirst()
            .orElseThrow(() -> new AssertionError("No loaded singles trainer has a populated series and no prerequisites"));
    }

    private static void clearParty(com.cobblemon.mod.common.api.storage.party.PartyStore party) {
        for (var pokemon : party.toGappyList()) {
            if (pokemon != null) {
                party.remove(pokemon);
            }
        }
    }

    private static void restoreParty(
            com.cobblemon.mod.common.api.storage.party.PartyStore party,
            List<com.cobblemon.mod.common.pokemon.Pokemon> originalParty) {
        for (int slot = 0; slot < originalParty.size(); slot++) {
            var pokemon = originalParty.get(slot);
            if (pokemon != null) {
                party.set(slot, pokemon);
            }
        }
    }

    @Override
    public void invokeTestMethod(net.minecraft.gametest.framework.GameTestHelper context, Method method)
            throws ReflectiveOperationException {
        method.invoke(this, context);
    }
}

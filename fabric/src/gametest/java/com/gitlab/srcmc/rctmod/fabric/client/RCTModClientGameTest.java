package com.gitlab.srcmc.rctmod.fabric.client;

import java.util.UUID;
import java.util.List;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.battles.model.actor.AIBattleActor;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.cobblemon.mod.common.client.gui.battle.subscreen.BattleGeneralActionSelection;
import com.cobblemon.mod.common.client.gui.battle.subscreen.BattleMoveSelection;
import com.gitlab.srcmc.rctmod.ModRegistries;
import com.gitlab.srcmc.rctmod.api.RCTMod;
import com.gitlab.srcmc.rctmod.api.data.sync.PlayerState;
import com.gitlab.srcmc.rctmod.client.screens.ProgressGraphScreen;
import com.gitlab.srcmc.rctmod.client.screens.TrainerCardScreen;
import com.gitlab.srcmc.rctmod.client.screens.widgets.PlayerInfoWidget;
import com.gitlab.srcmc.rctmod.client.screens.widgets.TrainerListWidget;
import com.gitlab.srcmc.rctmod.client.screens.widgets.text.AutoScaledStringWidget;
import com.gitlab.srcmc.rctmod.client.screens.widgets.text.MultiStyleStringWidget;
import com.gitlab.srcmc.rctmod.fabric.TrainerGameTestSupport;
import com.gitlab.srcmc.rctmod.world.entities.TrainerMob;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntitySpawnReason;

/** Opens the real trainer card in a disposable 26.3 singleplayer world and captures it. */
@SuppressWarnings("UnstableApiUsage")
public final class RCTModClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        if ("card-progress".equals(System.getProperty("rct.client.focus"))) {
            TrainerCardProgressClientGameTest.verify(context);
            return;
        }
        if ("skin".equals(System.getProperty("rct.client.focus"))) {
            new TrainerSkinClientGameTest().runTest(context);
            return;
        }
        if ("visual".equals(System.getProperty("rct.client.focus"))) {
            PokemonVisualGameTestSupport.capture(context);
            return;
        }
        TrainerCardProgressClientGameTest.verify(context);
        assertTextWidgetBounds(context);
        try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
            singleplayer.getConnection().waitForChunksRender();
            boolean testWorldIsActive = context.computeOnClient(client ->
                client.level == singleplayer.getConnection().getClientLevel());
            if (!testWorldIsActive) {
                throw new AssertionError("The disposable RCT test world did not become active");
            }

            UUID trainerEntityId = null;
            try {
                trainerEntityId = singleplayer.getServer().computeOnServer(server -> {
                    var connection = singleplayer.getConnection();
                    var player = connection.getServerPlayer();
                    var level = connection.getServerLevel();
                    var manager = RCTMod.getInstance().getTrainerManager();
                    var trainerId = TrainerGameTestSupport.firstTrainerInLoadedSinglesSeries(manager);
                    var mob = ModRegistries.Entities.TRAINER.get().create(level, EntitySpawnReason.COMMAND);
                    if (mob == null) {
                        throw new AssertionError("Could not create the registered RCT trainer entity type");
                    }

                    var look = player.getLookAngle();
                    mob.setPos(player.getX() + look.x * 4.0, player.getY(), player.getZ() + look.z * 4.0);
                    mob.setYRot(player.getYRot() + 180.0F);
                    if (!level.addFreshEntity(mob)) {
                        throw new AssertionError("Could not add the loaded trainer mob to the disposable client world");
                    }
                    mob.setTrainerId(trainerId);
                    mob.setCustomNameVisible(true);
                    RCTMod.getInstance().getTrainerSpawner().register(mob);
                    return mob.getUUID();
                });
                singleplayer.getConnection().waitForClientboundEntityUpdates(ModRegistries.Entities.TRAINER.get());
                var visibleTrainerId = trainerEntityId;
                context.waitFor(client -> client.level != null && client.player != null
                    && client.level.getEntitiesOfClass(TrainerMob.class, client.player.getBoundingBox().inflate(12))
                        .stream().anyMatch(mob -> visibleTrainerId.equals(mob.getUUID())), 100);

                context.computeOnClient(client -> {
                    client.setScreenAndShow(new TrainerCardScreen());
                    return null;
                });
                context.waitFor(client -> client.gui.screen() instanceof TrainerCardScreen, 100);

                exerciseProgressGraph(context, singleplayer, trainerEntityId);

                context.computeOnClient(client -> {
                    client.setScreenAndShow(null);
                    return null;
                });
                exerciseTrainerBattle(context, singleplayer, trainerEntityId);
            } finally {
                context.computeOnClient(client -> {
                    if (client.gui.screen() instanceof TrainerCardScreen) {
                        client.setScreenAndShow(null);
                    }
                    return null;
                });
                if (trainerEntityId != null) {
                    var spawnedTrainerId = trainerEntityId;
                    singleplayer.getServer().computeOnServer(server -> {
                        var player = singleplayer.getConnection().getServerPlayer();
                        var level = singleplayer.getConnection().getServerLevel();
                        level.getEntitiesOfClass(TrainerMob.class, player.getBoundingBox().inflate(32),
                                mob -> spawnedTrainerId.equals(mob.getUUID()))
                            .forEach(TrainerMob::discard);
                        return null;
                    });
                }
            }
        }
        new TrainerSkinClientGameTest().runTest(context);
    }

    private static void assertTextWidgetBounds(ClientGameTestContext context) {
        context.computeOnClient(client -> {
            var scaled = new AutoScaledStringWidget(10, 20, 80, 16, Component.empty(), client.font);
            scaled.setMessage(Component.literal("a much longer label"));
            if (scaled.getWidth() != 80) {
                throw new AssertionError("Auto-scaled text widget lost its fixed width after setting a message");
            }

            var multiStyle = new MultiStyleStringWidget(null, 10, 40, 64, 16,
                Component.literal("trainer"), client.font);
            if (multiStyle.getWidth() != 64) {
                throw new AssertionError("Multi-style text widget lost its fixed width");
            }
            multiStyle.setMessage(Component.literal("a longer trainer label"));
            if (multiStyle.getWidth() != 64) {
                throw new AssertionError("Multi-style text widget width changed when its message changed");
            }
            return null;
        });
    }

    private static void exerciseProgressGraph(
            ClientGameTestContext context, TestSingleplayerContext singleplayer, UUID trainerEntityId) {
        GraphSeriesSetup setup = singleplayer.getServer().computeOnServer(server -> {
            var player = singleplayer.getConnection().getServerPlayer();
            var manager = RCTMod.getInstance().getTrainerManager();
            var seriesManager = RCTMod.getInstance().getSeriesManager();
            var level = singleplayer.getConnection().getServerLevel();
            var trainerId = level.getEntitiesOfClass(TrainerMob.class, player.getBoundingBox().inflate(32),
                candidate -> trainerEntityId.equals(candidate.getUUID())).stream()
                .map(TrainerMob::getTrainerId)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Spawned RCT trainer disappeared before graph test"));
            var seriesId = manager.getData(trainerId).getSeries()
                .filter(candidate -> seriesManager.getGraph(candidate).size() > 0)
                .sorted()
                .findFirst()
                .orElseThrow(() -> new AssertionError("Loaded trainer has no populated RCT series: " + trainerId));
            var playerState = PlayerState.get(player);
            if (playerState == null) {
                throw new AssertionError("RCT PlayerState is not initialized in the disposable world");
            }

            var previousSeries = playerState.getCurrentSeries();
            playerState.setCurrentSeries(seriesId);
            return new GraphSeriesSetup(previousSeries, seriesId);
        });

        ProgressGraphScreen graphScreen = null;
        try {
            context.waitFor(client -> client.level != null && client.player != null
                && PlayerState.get(client.player) != null
                && setup.seriesId().equals(PlayerState.get(client.player).getCurrentSeries()), 100);

            var cardScreen = context.computeOnClient(client -> {
                if (!(client.gui.screen() instanceof TrainerCardScreen)) {
                    throw new AssertionError("Trainer card was not open before its screenshot");
                }
                var screen = new TrainerCardScreen();
                client.setScreenAndShow(screen);
                return screen;
            });
            context.waitFor(client -> client.gui.screen() == cardScreen
                && client.player != null
                && PlayerState.get(client.player) != null
                && setup.seriesId().equals(PlayerState.get(client.player).getCurrentSeries())
                && !PlayerState.get(client.player).isLoading()
                && !RCTMod.getInstance().getTrainerManager().isLoading()
                && hasPopulatedTrainerList(cardScreen), 200);
            context.waitTicks(1);

            var cardScreenshot = context.takeScreenshot("rctmod-26.3-trainer-card");
            if (!java.nio.file.Files.isRegularFile(cardScreenshot) || java.nio.file.Files.size(cardScreenshot) == 0) {
                throw new AssertionError("Trainer card screenshot was not written: " + cardScreenshot);
            }
            System.out.println("[RCT GameTest] Captured the populated trainer card for series " + setup.seriesId());
            TrainerCardInputGameTestSupport.assertCardInteractions(context, cardScreen);
            System.out.println("[RCT GameTest] Trainer card click, wheel and scrollbar drag checks passed");

            graphScreen = context.computeOnClient(client -> {
                if (client.gui.screen() != cardScreen) {
                    throw new AssertionError("Trainer card was not open before the progress graph test");
                }
                var screen = new ProgressGraphScreen(cardScreen);
                client.setScreenAndShow(screen);
                return screen;
            });
            var expectedScreen = graphScreen;
            context.waitFor(client -> client.gui.screen() == expectedScreen, 100);
            context.waitFor(client -> client.gui.screen() == expectedScreen
                && hasUploadedGraphTexture(expectedScreen), 600);
            context.waitTicks(1);

            var screenshot = context.takeScreenshot("rctmod-26.3-progress-graph");
            if (!java.nio.file.Files.isRegularFile(screenshot) || java.nio.file.Files.size(screenshot) == 0) {
                throw new AssertionError("Progress graph screenshot was not written: " + screenshot);
            }
            System.out.println("[RCT GameTest] Rendered the progress graph for series " + setup.seriesId());
        } catch (java.io.IOException e) {
            throw new AssertionError("Could not verify the progress graph screenshot", e);
        } finally {
            context.computeOnClient(client -> {
                if (client.gui.screen() instanceof ProgressGraphScreen) {
                    client.setScreenAndShow(null);
                }
                return null;
            });
            singleplayer.getServer().computeOnServer(server -> {
                var player = singleplayer.getConnection().getServerPlayer();
                var playerState = PlayerState.get(player);
                if (playerState != null) {
                    playerState.setCurrentSeries(setup.previousSeries());
                }
                return null;
            });
            context.waitFor(client -> client.level != null && client.player != null
                && PlayerState.get(client.player) != null
                && setup.previousSeries().equals(PlayerState.get(client.player).getCurrentSeries()), 100);
        }
    }

    private static boolean hasPopulatedTrainerList(TrainerCardScreen screen) {
        try {
            var playerInfoField = TrainerCardScreen.class.getDeclaredField("playerInfo");
            playerInfoField.setAccessible(true);
            var playerInfo = (PlayerInfoWidget) playerInfoField.get(screen);
            var trainerListField = PlayerInfoWidget.class.getDeclaredField("trainerList");
            trainerListField.setAccessible(true);
            return ((TrainerListWidget) trainerListField.get(playerInfo)).size() > 0;
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Could not inspect the trainer list before capturing the card", e);
        }
    }

    private static boolean hasUploadedGraphTexture(ProgressGraphScreen screen) {
        try {
            var textureField = ProgressGraphScreen.class.getDeclaredField("graphTexture");
            textureField.setAccessible(true);
            var texture = (net.minecraft.client.renderer.texture.DynamicTexture) textureField.get(screen);
            if (texture == null || texture.getPixels() == null) {
                return false;
            }
            return texture.getPixels().getWidth() > 0 && texture.getPixels().getHeight() > 0;
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Could not inspect the progress graph texture", e);
        }
    }

    private record GraphSeriesSetup(String previousSeries, String seriesId) {}

    private static void exerciseTrainerBattle(
            ClientGameTestContext context, TestSingleplayerContext singleplayer, UUID trainerEntityId) {
        BattleSetup setup = singleplayer.getServer().computeOnServer(server -> {
            var connection = singleplayer.getConnection();
            var player = connection.getServerPlayer();
            var level = connection.getServerLevel();
            var mob = level.getEntitiesOfClass(TrainerMob.class, player.getBoundingBox().inflate(32),
                    candidate -> trainerEntityId.equals(candidate.getUUID())).stream().findFirst()
                    .orElseThrow(() -> new AssertionError("The loaded RCT trainer disappeared before battle start"));

            // Give this disposable world a known six-member party. Save and restore every original slot below.
            var party = Cobblemon.INSTANCE.getStorage().getParty(player);
            var originalParty = party.toGappyList();
            try {
                for (var pokemon : originalParty) {
                    if (pokemon != null) party.remove(pokemon);
                }
                for (int slot = 0; slot < 6; slot++) {
                    var pokemon = PokemonProperties.Companion.parse("blissey level=100").create(player);
                    pokemon.getMoveSet().clear();
                    pokemon.getMoveSet().setMove(0, Moves.INSTANCE.getByNameOrDummy("splash").create());
                    pokemon.heal();
                    if (!party.add(pokemon)) {
                        throw new AssertionError("Could not add disposable battle Pokémon to slot " + slot);
                    }
                }

                var started = RCTMod.getInstance().makeBattle(mob, player);
                if (!started) {
                    throw new AssertionError("RCTMod.makeBattle could not start a battle against " + mob.getTrainerId());
                }
                var battle = BattleRegistry.getBattleByParticipatingPlayer(player);
                if (battle == null) {
                    throw new AssertionError("RCTMod.makeBattle returned true without registering a Cobblemon battle");
                }
                return new BattleSetup(battle.getBattleId(), originalParty);
            } catch (RuntimeException | Error failure) {
                restoreParty(party, originalParty);
                throw failure;
            }
        });

        UUID battleId = setup.battleId();
        try {
            context.waitFor(client -> CobblemonClient.INSTANCE.getBattle() != null
                    && client.gui.screen() instanceof BattleGUI gui
                    && gui.getCurrentActionSelection() instanceof BattleGeneralActionSelection, 400);
            context.takeScreenshot("rctmod-26.3-trainer-battle");

            int initialTurn = singleplayer.getServer().computeOnServer(server -> {
                var player = singleplayer.getConnection().getServerPlayer();
                var battle = BattleRegistry.getBattle(battleId);
                if (battle == null || battle.getEnded()) {
                    throw new AssertionError("RCT trainer battle ended before the first player request");
                }
                var playerActor = com.google.common.collect.Streams.stream(battle.getActors()).filter(actor -> actor.isForPlayer(player)).findFirst()
                        .orElseThrow(() -> new AssertionError("RCT battle omitted the participating player actor"));
                var aiActor = com.google.common.collect.Streams.stream(battle.getActors()).filter(AIBattleActor.class::isInstance)
                        .map(AIBattleActor.class::cast).findFirst()
                        .orElseThrow(() -> new AssertionError("RCT trainer battle did not create an AI actor"));
                if (playerActor.getRequest() == null || !playerActor.getMustChoose()) {
                    throw new AssertionError("RCT battle did not expose an actionable player request");
                }
                if (aiActor.getBattleAI() == null) {
                    throw new AssertionError("RCT trainer actor has no battle AI");
                }
                return battle.getTurn();
            });

            clickBattleOption(context, BattleGUI.Companion.getFightResource());
            context.waitFor(client -> client.gui.screen() instanceof BattleGUI gui
                    && gui.getCurrentActionSelection() instanceof BattleMoveSelection, 100);
            var previousRequest = context.computeOnClient(client -> {
                var gui = (BattleGUI) client.gui.screen();
                var selection = (BattleMoveSelection) gui.getCurrentActionSelection();
                var request = selection.getRequest();
                var move = selection.getMoveTiles().stream().filter(tile -> tile.getMove().getId().equals("splash"))
                        .findFirst().orElseThrow(() -> new AssertionError("Disposable party did not expose Splash"));
                gui.mouseClicked(new MouseButtonEvent(move.getX() + 12, move.getY() + 8,
                        new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)), false);
                if (request.getResponse() == null) {
                    throw new AssertionError("The client battle GUI did not submit the chosen move");
                }
                return request;
            });
            context.waitFor(client -> CobblemonClient.INSTANCE.getBattle() != null
                    && CobblemonClient.INSTANCE.getBattle().getMustChoose()
                    && CobblemonClient.INSTANCE.getBattle().getFirstUnansweredRequest() != previousRequest
                    && client.gui.screen() instanceof BattleGUI gui
                    && gui.getCurrentActionSelection() instanceof BattleGeneralActionSelection, 400);

            singleplayer.getServer().computeOnServer(server -> {
                var battle = BattleRegistry.getBattle(battleId);
                if (battle == null || battle.getEnded() || battle.getTurn() <= initialTurn) {
                    throw new AssertionError("The RCT battle did not finish the first player/AI turn");
                }
                return null;
            });
            context.takeScreenshot("rctmod-26.3-trainer-battle-after-turn");
            System.out.println("[RCT GameTest] RCT trainer battle opened its client GUI, accepted a player move, and reached the next turn");
        } finally {
            singleplayer.getServer().computeOnServer(server -> {
                var battle = BattleRegistry.getBattle(battleId);
                if (battle != null) battle.stop();

                var player = singleplayer.getConnection().getServerPlayer();
                var party = Cobblemon.INSTANCE.getStorage().getParty(player);
                restoreParty(party, setup.originalParty());
                return null;
            });
            context.waitFor(client -> CobblemonClient.INSTANCE.getBattle() == null, 100);
        }
    }

    private static void restoreParty(
            com.cobblemon.mod.common.api.storage.party.PartyStore party,
            java.util.List<com.cobblemon.mod.common.pokemon.Pokemon> originalParty) {
        for (var pokemon : party.toGappyList()) {
            if (pokemon != null) party.remove(pokemon);
        }
        for (int slot = 0; slot < originalParty.size(); slot++) {
            var pokemon = originalParty.get(slot);
            if (pokemon != null) party.set(slot, pokemon);
        }
    }

    private static void clickBattleOption(ClientGameTestContext context, net.minecraft.resources.Identifier resource) {
        context.computeOnClient(client -> {
            var gui = (BattleGUI) client.gui.screen();
            var selection = (BattleGeneralActionSelection) gui.getCurrentActionSelection();
            var tile = selection.getTiles().stream().filter(option -> option.getResource().equals(resource))
                    .findFirst().orElseThrow(() -> new AssertionError("Missing battle option " + resource));
            if (!gui.mouseClicked(new MouseButtonEvent(tile.getX() + 8, tile.getY() + 8,
                    new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)), false)) {
                throw new AssertionError("Screen did not dispatch click to battle option " + resource);
            }
            return null;
        });
    }

    private record BattleSetup(UUID battleId, List<com.cobblemon.mod.common.pokemon.Pokemon> originalParty) {}
}

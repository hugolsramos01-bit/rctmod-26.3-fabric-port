package com.gitlab.srcmc.rctmod.fabric.client;

import java.util.List;
import java.util.Map;
import java.util.Set;

import com.gitlab.srcmc.rctmod.api.RCTMod;
import com.gitlab.srcmc.rctmod.api.data.sync.PlayerState;
import com.gitlab.srcmc.rctmod.client.screens.TrainerCardScreen;
import com.gitlab.srcmc.rctmod.client.screens.widgets.PlayerInfoWidget;
import com.gitlab.srcmc.rctmod.client.screens.widgets.TrainerListWidget;
import com.gitlab.srcmc.rctmod.client.screens.widgets.controls.CycleButton;
import com.gitlab.srcmc.rctmod.client.screens.widgets.text.AutoScaledStringWidget;
import com.gitlab.srcmc.rctmod.client.screens.widgets.text.MultiStyleStringWidget;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;

/** Covers the user's No Series card, synchronized counts and pagination boundaries. */
@SuppressWarnings("UnstableApiUsage")
final class TrainerCardProgressClientGameTest {
    private static final Set<String> WINNERS = Set.of("bird_keeper_jacob_0135", "ranger_beth_0255");

    static void verify(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().computeOnServer(server -> {
                var state = PlayerState.get(world.getConnection().getServerPlayer());
                state.setCurrentSeries("empty");
                WINNERS.forEach(id -> state.setDefeats(id, 1));
                if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("repurposed_structures")) {
                    var registry = world.getConnection().getServerLevel().registryAccess()
                        .lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE);
                    for (var path : List.of("village_birch", "village_bamboo")) {
                        var key = net.minecraft.resources.ResourceKey.create(
                            net.minecraft.core.registries.Registries.STRUCTURE,
                            net.minecraft.resources.Identifier.fromNamespaceAndPath("repurposed_structures", path));
                        if (registry.get(key).isEmpty()) {
                            throw new AssertionError("Installed Repurposed Structures did not register " + path);
                        }
                    }
                    System.out.println("[RCT GameTest] PASS Repurposed Structures: birch/bamboo IDs registered alongside RCT");
                }
                return null;
            });
            context.waitFor(client -> client.player != null && PlayerState.get(client.player) != null
                && WINNERS.stream().allMatch(id -> PlayerState.get(client.player).getTrainerDefeatCount(id) == 1), 200);
            var screen = context.computeOnClient(client -> {
                var card = new TrainerCardScreen();
                client.setScreenAndShow(card);
                return card;
            });
            context.waitFor(client -> list(screen).size() > 100 && list(screen).size()
                == RCTMod.getInstance().getTrainerManager().getAllData("empty").count(), 200);
            context.computeOnClient(client -> {
                var trainers = list(screen);
                TrainerCardInputGameTestSupport.assertLastEntryFullyVisible(trainers);
                trainers.setPage(trainers.getMaxPage());
                TrainerCardInputGameTestSupport.assertLastEntryFullyVisible(trainers);
                var info = info(screen);
                var total = (AutoScaledStringWidget) field(info, PlayerInfoWidget.class, "totalDefeatsValue");
                if (!"2".equals(total.getMessage().getString())) {
                    throw new AssertionError("Trainer card should display two synchronized victories");
                }
                var filter = (CycleButton<?>) field(info, PlayerInfoWidget.class, "showUndefeated");
                screen.mouseClicked(new MouseButtonEvent(filter.getX() + filter.getWidth()/2.0,
                    filter.getY() + filter.getHeight()/2.0,
                    new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)), false);
                return null;
            });
            context.waitFor(client -> !list(screen).getShowUndefeated() && list(screen).size() == 2, 200);
            context.computeOnClient(client -> {
                var trainers = list(screen);
                TrainerCardInputGameTestSupport.assertLastEntryFullyVisible(trainers);
                var pages = (Map<?, ?>) field(trainers, TrainerListWidget.class, "pages");
                var entries = (List<?>) pages.get(0);
                var ids = new java.util.HashSet<String>();
                for (var entry : entries) {
                    ids.add((String) field(entry, entry.getClass(), "trainerId"));
                    var name = (MultiStyleStringWidget) field(entry, entry.getClass(), "name");
                    var count = (MultiStyleStringWidget) field(entry, entry.getClass(), "count");
                    if (name.getMessage().getString().contains("???") || !"1".equals(count.getMessage().getString().trim())) {
                        throw new AssertionError("Defeated trainer must show its name and individual count of one");
                    }
                }
                if (!ids.equals(WINNERS)) {
                    throw new AssertionError("Defeated-only filter returned incorrect trainer IDs: " + ids);
                }
                return null;
            });
            context.waitTicks(2);
            context.takeScreenshot("rctmod-card-two-victories-filtered");
            System.out.println("[RCT GameTest] PASS No Series: total 2, Jacob/Beth revealed, filter and bottom rows");
            context.computeOnClient(client -> {
                client.setScreenAndShow(null);
                return null;
            });
        }
    }

    private static Object field(Object instance, Class<?> owner, String name) {
        return TrainerCardInputGameTestSupport.fieldValue(instance, owner, name);
    }

    private static PlayerInfoWidget info(TrainerCardScreen card) {
        return (PlayerInfoWidget) field(card, TrainerCardScreen.class, "playerInfo");
    }

    private static TrainerListWidget list(TrainerCardScreen card) {
        return (TrainerListWidget) field(info(card), PlayerInfoWidget.class, "trainerList");
    }
}

package com.gitlab.srcmc.rctmod.api.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.gitlab.srcmc.rctapi.api.util.Text;
import com.gitlab.srcmc.rctapi.api.models.PokemonModel;
import com.gitlab.srcmc.rctapi.api.models.HeldItemsModel;
import com.gitlab.srcmc.rctmod.api.data.pack.SeriesMetaData;
import com.gitlab.srcmc.rctmod.api.data.pack.TrainerMobData;
import com.gitlab.srcmc.rctmod.api.data.pack.TrainerTeam;
import com.gitlab.srcmc.rctmod.api.data.pack.TrainerType;
import com.gitlab.srcmc.rctmod.api.utils.JsonUtils;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

class TrainerManagerNetworkCodecTest {
    @Test
    void roundTripsAnEmptyVersionedSnapshot() {
        var source = new TrainerManager();
        var target = new TrainerManager();

        target.loadNetworkSnapshot(source.networkSnapshot());

        assertEquals(0, target.getAllData().count());
        assertEquals(0, target.getSeriesManager().getSeriesIds().size());
    }

    @Test
    void roundTripsTrainerDataTeamAndTypeWithoutJavaSerialization() throws ReflectiveOperationException {
        var previousTypes = TrainerType.values().stream().map(type -> Map.entry(type.id(), type)).toList();
        try {
            TrainerType.clear();
            TrainerType.register("normal", new TrainerType(Text.literal("Normal")));
            var trainer = new TrainerMobData();
            var pokemon = new PokemonModel();
            var heldItem = PokemonModel.class.getDeclaredField("heldItem");
            heldItem.setAccessible(true);
            heldItem.set(pokemon, new HeldItemsModel(List.of("minecraft:apple", "minecraft:stick")));
            trainer.attachNetworkData(new TrainerTeam("fixture", "Fixture Trainer", null, null, null, List.of(), List.of(new PokemonModel(), pokemon)), "fixture");
            var source = new TrainerManager();
            var trainerMobs = TrainerManager.class.getDeclaredField("trainerMobs");
            trainerMobs.setAccessible(true);
            trainerMobs.set(source, Map.of("fixture", trainer));
            var target = new TrainerManager();

            target.loadNetworkSnapshot(source.networkSnapshot());

            assertEquals(1, target.getAllData().count());
            assertEquals("Fixture Trainer", target.getData("fixture").getTrainerTeam().getName().getLiteral());
            assertArrayEquals(new String[0], target.getData("fixture").getTrainerTeam().getTeam().getFirst().getHeldItems());
            assertArrayEquals(new String[]{"minecraft:apple", "minecraft:stick"}, target.getData("fixture").getTrainerTeam().getTeam().get(1).getHeldItems());
            assertEquals("normal", target.getData("fixture").getType().id());
        } finally {
            TrainerType.clear();
            previousTypes.forEach(entry -> TrainerType.register(entry.getKey(), entry.getValue()));
        }
    }

    @Test
    void rejectsUnknownSnapshotVersions() {
        var manager = new TrainerManager();
        assertThrows(IllegalArgumentException.class, () -> manager.loadNetworkSnapshot("{\"version\":2}".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void rejectsCyclicTrainerProgressionBeforeSorting() {
        var source = new TrainerManager();
        var snapshot = com.google.gson.JsonParser.parseString(new String(source.networkSnapshot(), StandardCharsets.UTF_8)).getAsJsonObject();
        var series = snapshot.getAsJsonObject("series");
        var graph = new JsonObject();
        graph.addProperty("id", "cycle");
        graph.add("metadata", JsonUtils.GSON.toJsonTree(new SeriesMetaData(Text.empty())));
        var nodes = new JsonArray();
        nodes.add(node("a", "b"));
        nodes.add(node("b", "a"));
        graph.add("nodes", nodes);
        series.getAsJsonArray("graphs").add(graph);

        assertThrows(IllegalArgumentException.class, () -> new TrainerManager().loadNetworkSnapshot(snapshot.toString().getBytes(StandardCharsets.UTF_8)));
    }

    private static JsonObject node(String id, String linkedId) {
        var node = new JsonObject();
        node.addProperty("id", id);
        node.addProperty("optional", false);
        node.add("ancestors", array(linkedId));
        node.add("successors", array(linkedId));
        node.add("siblings", new JsonArray());
        return node;
    }

    private static JsonArray array(String value) {
        var array = new JsonArray();
        array.add(value);
        return array;
    }
}

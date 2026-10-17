package com.gitlab.srcmc.rctmod.fabric;

import com.gitlab.srcmc.rctmod.api.service.TrainerManager;

/** Shared assertions for checking actual trainer data loaded from the active datapack. */
public final class TrainerGameTestSupport {
    private TrainerGameTestSupport() {}

    public static String firstTrainerInLoadedSeries(TrainerManager manager) {
        return findTrainer(manager, false);
    }

    /** Selects real loaded trainer data whose configured Cobblemon format requires one player action. */
    public static String firstTrainerInLoadedSinglesSeries(TrainerManager manager) {
        return findTrainer(manager, true);
    }

    private static String findTrainer(TrainerManager manager, boolean singlesOnly) {
        if (manager.isLoading()) {
            throw new AssertionError("RCT trainer datapack is still loading");
        }

        var seriesManager = manager.getSeriesManager();
        var entry = manager.getAllData()
            .filter(candidate -> candidate.getValue().getSeries().anyMatch(seriesId ->
                !seriesId.equals("empty") && !seriesId.equals("freeroam")
                    && seriesManager.getGraph(seriesId).size() > 0))
            .filter(candidate -> !singlesOnly || isSingles(candidate.getValue()))
            .findFirst()
            .orElseThrow(() -> new AssertionError(singlesOnly
                ? "No loaded RCT trainer in a populated series uses a single-slot, single-actor format"
                : "No loaded RCT trainer belongs to a non-empty series"));

        var displayName = entry.getValue().getTrainerTeam().getName().getComponent().getString();
        if (displayName.isBlank()) {
            throw new AssertionError("Loaded trainer has no display name: " + entry.getKey());
        }
        return entry.getKey();
    }

    private static boolean isSingles(com.gitlab.srcmc.rctmod.api.data.pack.TrainerMobData trainer) {
        var format = trainer.getTrainerTeam().getBattleFormat().getCobblemonBattleFormat();
        return format.getBattleType().getActorsPerSide() == 1
            && format.getBattleType().getSlotsPerActor() == 1;
    }
}

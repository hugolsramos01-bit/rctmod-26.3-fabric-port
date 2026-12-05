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
package com.gitlab.srcmc.rctmod.api.data.pack;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

import com.gitlab.srcmc.rctapi.api.util.Text;
import com.gitlab.srcmc.rctmod.ModCommon;
import com.gitlab.srcmc.rctmod.api.utils.ChatUtils;
import com.gitlab.srcmc.rctmod.api.utils.JsonUtils;
import com.gitlab.srcmc.rctmod.api.utils.LangKeys;
import com.gitlab.srcmc.rctmod.api.utils.PathUtils;
import com.gitlab.srcmc.rctmod.api.utils.JsonUtils.JsonLoadException;
import com.google.gson.JsonElement;
import com.google.gson.reflect.TypeToken;

import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PackResources.ResourceOutput;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

public class DataPackManager extends SimplePreparableReloadListener<Void> implements AutoCloseable {
    public static final String PATH_GROUPS = "groups";
    public static final String PATH_SINGLE = "single";
    public static final String PATH_DEFAULT = "default";
    public static final String PATH_TRAINERS = "trainers";
    public static final String PATH_TRAINER_TYPES = "trainer_types";
    public static final String PATH_SERIES = "series";

    private static class DataLocator {
        public final Map<Identifier, PackResources> groupData = new HashMap<>();
        public final Map<Identifier, PackResources> singleData = new HashMap<>();
        public Map.Entry<Identifier, PackResources> defaultData;
        public final PackType packType;
        public final String fileSuffix;

        public DataLocator(PackType packType, String fileSuffix) {
            this.packType = packType;
            this.fileSuffix = fileSuffix;
        }
    }

    private final Map<String, DataLocator> contextMap = Map.ofEntries(
        Map.entry("mobs", new DataLocator(PackType.SERVER_DATA, ".json")),
        Map.entry("dialogs", new DataLocator(PackType.SERVER_DATA, ".json")),
        Map.entry("loot_table", new DataLocator(PackType.SERVER_DATA, ".json")),
        Map.entry("textures", new DataLocator(PackType.CLIENT_RESOURCES, ".png")),
        Map.entry("speech_bubbles", new DataLocator(PackType.CLIENT_RESOURCES, ".png"))
    );

    private final Map<String, String> contextPaths = Map.ofEntries(
        Map.entry("mobs", "mobs/trainers"),
        Map.entry("dialogs", "dialogs/trainers"),
        Map.entry("loot_table", "loot_table/trainers"),
        Map.entry("textures", "textures/trainers"),
        Map.entry("speech_bubbles", "textures/speech_bubbles")
    );

    // trainer teams and type as well as series are not layered (in
    // groups/single/default) and are therefore handled a bit differently.
    private Map<Identifier, PackResources> trainerTeams = new HashMap<>();
    private Map<Identifier, PackResources> trainerTypes = new HashMap<>();
    private Map<Identifier, PackResources> series = new HashMap<>();
    private PackType packType;

    public DataPackManager(PackType packType) {
        this.packType = packType;
    }

    public void init(ResourceManager resourceManager) {
        this.clear();

        resourceManager.listPacks()
            .filter(dp -> !dp.packId().startsWith("mod/generated_"))
            .filter(dp -> dp.getNamespaces(this.packType).contains(ModCommon.MOD_ID))
            .forEach(this::gather);
    }

    public void listTrainerTeams(ResourceOutput out) {
        this.trainerTeams.forEach((k, v) -> out.accept(k, v.getResource(this.packType, k)));
    }

    public void listTrainerTypes(ResourceOutput out) {
        this.trainerTypes.forEach((k, v) -> out.accept(k, v.getResource(this.packType, k)));
    }

    public void listSeries(ResourceOutput out) {
        this.series.forEach((k, v) -> out.accept(k, v.getResource(this.packType, k)));
    }

    @Override
    public void close() {
        for(var dl : this.contextMap.values()) {
            for(var dp : dl.groupData.values()) {
                dp.close();
            }

            for(var dp : dl.singleData.values()) {
                dp.close();
            }

            if(dl.defaultData != null) {
                dl.defaultData.getValue().close();
            }
        }

        for(var dp : this.trainerTeams.values()) {
            dp.close();
        }

        for(var dp : this.trainerTypes.values()) {
            dp.close();
        }

        for(var dp : this.series.values()) {
            dp.close();
        }
    }

    protected void clear() {
        for(var dl : this.contextMap.values()) {
            dl.groupData.clear();
            dl.singleData.clear();
            dl.defaultData = null;
        }

        this.trainerTeams.clear();
        this.trainerTypes.clear();
        this.series.clear();
    }

    public Optional<Identifier> findResource(String trainerId, String context) {
        var dl = this.contextMap.get(context);

        if(dl == null) {
            return Optional.empty();
        }

        // Trainer IDs can come from persisted entities or commands. Invalid
        // path characters must not crash clients while extracting render state.
        if(trainerId != null && Identifier.isValidPath(trainerId)) {
            var singlePath = Identifier.fromNamespaceAndPath(ModCommon.MOD_ID, this.contextPaths.getOrDefault(context, context) + "/" + PATH_SINGLE + "/" + trainerId + dl.fileSuffix);

            if(dl.singleData.containsKey(singlePath)) {
                return Optional.of(singlePath);
            } else {
                var groupsPath = findGroupsKey(trainerId, dl.groupData);

                if(groupsPath != null) {
                    return Optional.of(groupsPath);
                }
            }
        }

        if(dl.defaultData != null) {
            return Optional.of(dl.defaultData.getKey());
        }

        return Optional.empty();
    }

    public Optional<TrainerTeam> loadTrainerTeam(String trainerId) {
        var teamResource = Identifier.fromNamespaceAndPath(ModCommon.MOD_ID, PATH_TRAINERS + "/" + trainerId + ".json");

        try {
            if(this.trainerTeams.containsKey(teamResource)) {
                var tt = JsonUtils.loadFromOrThrow(this.trainerTeams.get(teamResource).getResource(this.packType, teamResource), TrainerTeam.class);

                if(tt.getName().getTranslatable() == null) {
                    tt.getName().setTranslatable(LangKeys.TRAINER_NAME(trainerId));
                }

                int i = 0;

                for(var pk : tt.getTeam()) {
                    if(pk.getNickname().getTranslatable() == null) {
                        pk.getNickname().setTranslatable(LangKeys.POKEMON_NICKNAME(trainerId, i));
                    }

                    i++;
                }

                return Optional.of(tt);
            }
        } catch(JsonLoadException e) {
            ModCommon.LOG.error(e.getMessage(), e);
        }

        return Optional.empty();
    }

    public Optional<TrainerType> loadTrainerType(String typeId) {
        var typeResource = Identifier.fromNamespaceAndPath(ModCommon.MOD_ID, PATH_TRAINER_TYPES + "/" + typeId + ".json");
        
        try {
            if(this.trainerTypes.containsKey(typeResource)) {
                var tt = JsonUtils.loadFromOrThrow(this.trainerTypes.get(typeResource).getResource(this.packType, typeResource), TrainerType.class);

                if(tt.name().getTranslatable() == null) {
                    tt.name().setTranslatable(LangKeys.TRAINER_TYPE_TITLE(typeId));
                }

                return Optional.of(tt);
            }
        } catch(JsonLoadException e) {
            ModCommon.LOG.error(e.getMessage(), e);
        }

        return Optional.empty();
    }

    public Optional<SeriesMetaData> loadSeries(String seriesId) {
        var seriesResource = Identifier.fromNamespaceAndPath(ModCommon.MOD_ID, PATH_SERIES + "/" + seriesId + ".json");
        
        try {
            if(this.series.containsKey(seriesResource)) {
                var smd = JsonUtils.loadFromOrThrow(this.series.get(seriesResource).getResource(this.packType, seriesResource), SeriesMetaData.class);

                if(smd.title().getTranslatable() == null) {
                    smd.title().setTranslatable(LangKeys.SERIES_TITLE(seriesId));
                }

                if(smd.description().getTranslatable() == null) {
                    smd.description().setTranslatable(LangKeys.SERIES_DESCRIPTION(seriesId));
                }

                return Optional.of(smd);
            }
        } catch(JsonLoadException e) {
            ModCommon.LOG.error(e.getMessage(), e);
        }

        return Optional.empty();
    }

    // TODO: buffer loaded resources
    public <T> void loadResource(String trainerId, String context, Consumer<T> consumer, Class<T> type) {
        this.loadResource(trainerId, context, consumer, TypeToken.get(type));
    }

    public <T> void loadResource(String trainerId, String context, Consumer<T> consumer, TypeToken<T> type) {
        var dl = contextMap.get(context);
        var singlePath = Identifier.fromNamespaceAndPath(ModCommon.MOD_ID, this.contextPaths.getOrDefault(context, context) + "/" + PATH_SINGLE + "/" + trainerId + dl.fileSuffix);
        T obj;

        try {
            if(dl.singleData.containsKey(singlePath)) {
                obj = JsonUtils.loadFromOrThrow(dl.singleData.get(singlePath).getResource(dl.packType, singlePath), type);
            } else {
                var groupsPath = findGroupsKey(trainerId, dl.groupData);

                if(groupsPath != null) {
                    obj = JsonUtils.loadFromOrThrow(dl.groupData.get(groupsPath).getResource(dl.packType, groupsPath), type);
                } else {
                    obj = JsonUtils.loadFromOrThrow(dl.defaultData.getValue().getResource(dl.packType, dl.defaultData.getKey()), type);
                }
            }

            if(obj instanceof IDataPackObject dpo) {
                dpo.onLoad(this, trainerId, context);
            }

            consumer.accept(obj);
        } catch(JsonLoadException e) {
            ModCommon.LOG.error(e.getMessage(), e);
        }
    }
    
    private void gather(PackResources dataPack) {
        this.gatherTrainers(dataPack);
        this.gatherTrainerTypes(dataPack);
        this.gatherSeries(dataPack);
        this.gatherResources(dataPack);
        ModCommon.LOG.info("Data pack initialized: " + dataPack.packId());
    }

    private void gatherTrainers(PackResources dataPack) {
        dataPack.listResources(this.packType, ModCommon.MOD_ID, PATH_TRAINERS, (rl, io) -> {
            this.trainerTeams.put(rl, dataPack);
        });
    }

    private void gatherTrainerTypes(PackResources dataPack) {
        dataPack.listResources(this.packType, ModCommon.MOD_ID, PATH_TRAINER_TYPES, (rl, io) -> {
            this.trainerTypes.put(rl, dataPack);
        });
    }

    private void gatherSeries(PackResources dataPack) {
        dataPack.listResources(this.packType, ModCommon.MOD_ID, PATH_SERIES, (rl, io) -> {
            this.series.put(rl, dataPack);
        });
    }

    private void gatherResources(PackResources dataPack) {
        for(var entry : this.contextMap.entrySet()) {
            this.scanDataPack(dataPack, entry.getKey(), entry.getValue());
        }
    }

    private void scanDataPack(PackResources dataPack, String context, DataLocator dl) {
        dataPack.listResources(dl.packType, ModCommon.MOD_ID, this.contextPaths.getOrDefault(context, context) + "/" + PATH_GROUPS, (rl, io) -> {
            dl.groupData.put(rl, dataPack);
        });

        dataPack.listResources(dl.packType, ModCommon.MOD_ID, this.contextPaths.getOrDefault(context, context) + "/" + PATH_SINGLE, (rl, io) -> {
            dl.singleData.put(rl, dataPack);
        });

        var defaultRl = Identifier.fromNamespaceAndPath(ModCommon.MOD_ID, this.contextPaths.getOrDefault(context, context) + "/" + PATH_DEFAULT + dl.fileSuffix);
        var defaultData = dataPack.getResource(dl.packType, defaultRl);

        if(defaultData != null) {
            dl.defaultData = Map.entry(defaultRl, dataPack);
        }
    }

    private Identifier findGroupsKey(String trainerId, Map<Identifier, PackResources> groups) {
        Identifier key = null;
        var longestGroupId = "";

        for(var groupsEntry : groups.entrySet()) {
            var groupsId = PathUtils.filename(groupsEntry.getKey().getPath());

            if(groupsId.length() > longestGroupId.length() && (trainerId.equals(groupsId) || trainerId.startsWith(groupsId + "_"))) {
                key = groupsEntry.getKey();
                longestGroupId = groupsId;
            }
        }

        return key;
    }

    protected void reload(ResourceManager resourceManager) {
        this.reload(resourceManager, true);
    }

    protected void reload(ResourceManager resourceManager, boolean closeResources) {
        this.init(resourceManager);

        try {
            if(this.packType.equals(PackType.SERVER_DATA)) {
                // load and register trainer types
                TrainerType.clear();
                this.listTrainerTypes((rl, io) -> {
                    var id = PathUtils.filename(rl.getPath());
                    TrainerType.register(id, this.loadTrainerType(id).get());
                });

                // load the default dialog for general purpose chats
                this.loadResource("", "dialogs",
                    ChatUtils::initDefault,
                    new TypeToken<Map<String, Text[]>>() {});
            }
        } finally {
            if(closeResources) {
                this.close();
            }
        }
    }

    @Override
    protected Void prepare(ResourceManager resourceManager, ProfilerFiller profilerFiller) {
        return null;
    }

    @Override
    protected void apply(Void object, ResourceManager resourceManager, ProfilerFiller profilerFiller) {
        this.reload(resourceManager);
    }
}

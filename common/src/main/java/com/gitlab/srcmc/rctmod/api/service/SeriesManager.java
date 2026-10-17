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

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.gitlab.srcmc.rctapi.api.util.Text;
import com.gitlab.srcmc.rctmod.ModCommon;
import com.gitlab.srcmc.rctmod.api.data.pack.SeriesMetaData;
import com.gitlab.srcmc.rctmod.api.utils.JsonUtils;
import com.gitlab.srcmc.rctmod.api.utils.LangKeys;
import com.gitlab.srcmc.rctmod.api.utils.PathUtils;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

public class SeriesManager implements Serializable {
    private static final long serialVersionUID = 0L;

    public static final String EMPTY_SERIES_ID = "empty";
    public static final String FREEROAM_SERIES_ID = "freeroam";

    public transient final SeriesGraph UNKNOWN_SERIES = new SeriesGraph(new SeriesMetaData(Text.empty()));

    public transient final SeriesGraph EMPTY_SERIES = new SeriesGraph(new SeriesMetaData(
        Text.translatable(LangKeys.SERIES_TITLE(EMPTY_SERIES_ID)),
        Text.translatable(LangKeys.SERIES_DESCRIPTION(EMPTY_SERIES_ID)), 0));

    public transient final SeriesGraph FREEROAM_SERIES = new SeriesGraph(new SeriesMetaData(
        Text.translatable(LangKeys.SERIES_TITLE(FREEROAM_SERIES_ID)),
        Text.translatable(LangKeys.SERIES_DESCRIPTION(FREEROAM_SERIES_ID)), 0));

    private Map<String, SeriesGraph> seriesGraphs = new HashMap<>();

    public void copyFrom(SeriesManager sm) {
        this.seriesGraphs = sm.seriesGraphs;
    }

    /** JSON snapshot used only for the server-to-client network protocol. */
    JsonObject toNetworkJson() {
        var root = new JsonObject();
        var graphs = new JsonArray();
        this.seriesGraphs.forEach((id, graph) -> {
            if(EMPTY_SERIES_ID.equals(id) || FREEROAM_SERIES_ID.equals(id)) return;
            var graphJson = new JsonObject();
            graphJson.addProperty("id", id);
            graphJson.add("metadata", JsonUtils.GSON.toJsonTree(graph.metaData));
            var nodes = new JsonArray();
            graph.map.values().forEach(node -> {
                var nodeJson = new JsonObject();
                nodeJson.addProperty("id", node.trainerId);
                nodeJson.addProperty("optional", node.optional);
                nodeJson.add("ancestors", strings(node.ancestors));
                nodeJson.add("successors", strings(node.successors));
                nodeJson.add("siblings", strings(node.siblings));
                nodes.add(nodeJson);
            });
            graphJson.add("nodes", nodes);
            graphs.add(graphJson);
        });
        root.add("graphs", graphs);
        return root;
    }

    void loadNetworkJson(JsonObject root) {
        var graphsJson = root.getAsJsonArray("graphs");
        if(graphsJson == null || graphsJson.size() > 256) throw new IllegalArgumentException("Invalid series graph list");
        var loaded = new HashMap<String, SeriesGraph>();
        for(var graphElement : graphsJson) {
            var graphJson = graphElement.getAsJsonObject();
            String id = graphJson.get("id").getAsString();
            if(id.length() > 256 || loaded.containsKey(id) || EMPTY_SERIES_ID.equals(id) || FREEROAM_SERIES_ID.equals(id)) {
                throw new IllegalArgumentException("Invalid or duplicate series id");
            }
            var metadata = JsonUtils.GSON.fromJson(graphJson.get("metadata"), SeriesMetaData.class);
            var graph = new SeriesGraph(metadata);
            var nodesJson = graphJson.getAsJsonArray("nodes");
            if(nodesJson == null || nodesJson.size() > 2048) throw new IllegalArgumentException("Invalid trainer node list");
            var nodeRelations = new HashMap<String, JsonObject>();
            for(var nodeElement : nodesJson) {
                var nodeJson = nodeElement.getAsJsonObject();
                String trainerId = nodeJson.get("id").getAsString();
                if(trainerId.length() > 512 || graph.map.containsKey(trainerId)) throw new IllegalArgumentException("Invalid or duplicate trainer id");
                var node = new TrainerNode(trainerId, nodeJson.get("optional").getAsBoolean());
                graph.map.put(trainerId, node);
                nodeRelations.put(trainerId, nodeJson);
            }
            nodeRelations.forEach((trainerId, nodeJson) -> {
                var node = graph.map.get(trainerId);
                connect(node.ancestors, nodeJson.getAsJsonArray("ancestors"), graph.map);
                connect(node.successors, nodeJson.getAsJsonArray("successors"), graph.map);
                connect(node.siblings, nodeJson.getAsJsonArray("siblings"), graph.map);
            });
            validateAcyclic(graph.map.values());
            graph.sortGraph();
            loaded.put(id, graph);
        }
        this.seriesGraphs = Collections.unmodifiableMap(loaded);
    }

    private static JsonArray strings(Set<TrainerNode> nodes) {
        var values = new JsonArray();
        nodes.forEach(node -> values.add(node.trainerId));
        return values;
    }

    private static void connect(Set<TrainerNode> destination, JsonArray ids, Map<String, TrainerNode> nodes) {
        if(ids == null || ids.size() > nodes.size()) throw new IllegalArgumentException("Invalid trainer graph edge list");
        ids.forEach(id -> {
            var target = nodes.get(id.getAsString());
            if(target == null) throw new IllegalArgumentException("Unknown trainer graph edge target");
            destination.add(target);
        });
    }

    private static void validateAcyclic(java.util.Collection<TrainerNode> nodes) {
        for(var node : nodes) {
            if(node.successors.stream().anyMatch(target -> !target.ancestors.contains(node))
                || node.ancestors.stream().anyMatch(source -> !source.successors.contains(node))
                || node.siblings.stream().anyMatch(sibling -> !sibling.siblings.contains(node))) {
                throw new IllegalArgumentException("Inconsistent trainer progression graph edges");
            }
        }
        var indegree = new HashMap<TrainerNode, Integer>();
        var queue = new java.util.ArrayDeque<TrainerNode>();
        nodes.forEach(node -> indegree.put(node, node.successors.size()));
        indegree.forEach((node, degree) -> { if(degree == 0) queue.add(node); });
        int visited = 0;
        while(!queue.isEmpty()) {
            var node = queue.removeFirst();
            visited++;
            node.ancestors.forEach(ancestor -> {
                int remaining = indegree.compute(ancestor, (key, value) -> value - 1);
                if(remaining == 0) queue.add(ancestor);
            });
        }
        if(visited != nodes.size()) throw new IllegalArgumentException("Cyclic trainer progression graph");
    }

    public Set<String> getSeriesIds() {
        return this.seriesGraphs.keySet();
    }

    public SeriesGraph getGraph(String seriesId) {
        return (seriesId == null || seriesId.isBlank() || seriesId.equals(EMPTY_SERIES_ID))
            ? this.EMPTY_SERIES
            : (FREEROAM_SERIES_ID.equals(seriesId)
                ? this.FREEROAM_SERIES
                : this.seriesGraphs.getOrDefault(seriesId, this.UNKNOWN_SERIES));
    }

    void onLoad(TrainerManager tm) {
        this.EMPTY_SERIES.clear();
        this.FREEROAM_SERIES.clear();

        var seriesGraphs = new HashMap<String, SeriesGraph>();
        seriesGraphs.put(EMPTY_SERIES_ID, EMPTY_SERIES);
        seriesGraphs.put(FREEROAM_SERIES_ID, FREEROAM_SERIES);

        // gather series ids
        tm.listSeries((rl, io) -> {
            var sid = PathUtils.filename(rl.getPath());

            if(sid.equals(EMPTY_SERIES_ID)) {
                throw new IllegalStateException(String.format("series id '%s' already occupied by empty series", EMPTY_SERIES_ID));
            }

            if(sid.equals(FREEROAM_SERIES_ID)) {
                throw new IllegalStateException(String.format("series id '%s' already occupied by freeroam series", FREEROAM_SERIES_ID));
            }
            
            if(seriesGraphs.put(sid, new SeriesGraph(tm.loadSeries(sid).get())) != null) {
                ModCommon.LOG.warn(String.format("duplicate series '%s'", sid));
            }
        });

        // gather series ids and create trainer nodes
        tm.getAllData().forEach(e -> {
            e.getValue().getSeries().forEach(sid -> {
                var sg = seriesGraphs.computeIfAbsent(sid, SeriesGraph::new);
                sg.map.put(e.getKey(), new TrainerNode(e.getKey(), e.getValue().isOptional()));
            });
        });

        // create nodes for trainers that belong to all series
        tm.getAllData()
            .filter(e -> e.getValue().getSeries().findFirst().isEmpty())
            .forEach(e -> seriesGraphs.values().stream().forEach(sd -> sd.map.put(e.getKey(), new TrainerNode(e.getKey(), e.getValue().isOptional()))));

        // build graph
        tm.getAllData().forEach(e -> {
            var seriesIds = e.getValue().getSeries().findFirst().isPresent()
                ? e.getValue().getSeries()
                : seriesGraphs.keySet().stream();

            seriesIds.forEach(sid -> {
                var sg = seriesGraphs.get(sid);
                var st = e.getValue().getSubstitutes();
                var rd = e.getValue().getRequiredDefeats(sid);
                var nd = sg.map.get(e.getKey());

                st.forEach(tid -> {
                    var other = sg.map.get(tid);

                    if(other != null) {
                        nd.siblings.add(other);
                    }
                });

                rd.forEach(tids -> {
                    tids.forEach(tid -> {
                        var other = sg.map.get(tid);

                        if(other != null) {
                            nd.successors.add(other);
                            other.ancestors.add(nd);
                            tids.stream().filter(tid2 -> tid2 != tid)
                                .map(tid2 -> sg.map.get(tid2))
                                .filter(tn -> tn != null)
                                .forEach(other.siblings::add);
                        }
                    });
                });
            });
        });

        this.seriesGraphs = Collections.unmodifiableMap(seriesGraphs);
        this.seriesGraphs.values().forEach(SeriesGraph::sortGraph);
    }

    public class SeriesGraph implements Serializable {
        private static final long serialVersionUID = 0L;

        private Map<String, TrainerNode> map = new HashMap<>();
        private List<TrainerNode> list = new ArrayList<>();            
        private SeriesMetaData metaData;

        SeriesGraph(String seriesId) {
            this(new SeriesMetaData(
                Text.translatable(LangKeys.SERIES_TITLE(seriesId)),
                Text.translatable(LangKeys.SERIES_DESCRIPTION(seriesId))));
        }

        SeriesGraph(SeriesMetaData metaData) {
            this.metaData = metaData;
        }

        SeriesGraph(SeriesGraph origin) {
            this.metaData = origin.metaData;
        }

        void clear() {
            this.map = new HashMap<>();
            this.list = new ArrayList<>();
        }

        public SeriesMetaData getMetaData() {
            return this.metaData;
        }

        public Stream<TrainerNode> stream() {
            return this.list.stream();
        }

        public TrainerNode get(String trainerId) {
            return this.map.get(trainerId);
        }

        public boolean contains(String trainerId) {
            return this.map.containsKey(trainerId);
        }

        public int size() {
            return this.list.size();
        }

        public SeriesGraph getNext(Set<String> defeats) {
            return this.getNext(defeats, false, false);
        }

        public SeriesGraph getNext(boolean includeOptionals) {
            return this.getNext(includeOptionals, false);
        }

        public SeriesGraph getNext(boolean includeOptionals, boolean includeSingles) {
            return this.getNext(Set.of(), includeOptionals, includeSingles);
        }

        public SeriesGraph getNext(Set<String> defeats, boolean includeOptionals) {
            return this.getNext(defeats, includeOptionals, false);
        }

        public SeriesGraph getNext(Set<String> defeats, boolean includeOptionals, boolean includeSingles) {
            var copy = new SeriesGraph(this);

            this.list.stream()
                .filter(tn -> (includeSingles || !tn.isAlone())
                    && (includeOptionals || !tn.isOptional()) && !tn.isDefeated(defeats)
                    && tn.successors.stream().allMatch(suc -> suc.isDefeated(defeats)))
                .forEach(tn -> {
                    copy.list.add(tn);
                    copy.map.put(tn.trainerId, tn);
                });

            return copy;
        }

        public SeriesGraph getRemaining(Set<String> defeats) {
            return this.getRemaining(defeats, false);
        }

        public SeriesGraph getRemaining(boolean includeOptionals) {
            return this.getRemaining(includeOptionals, false);
        }

        public SeriesGraph getRemaining(boolean includeOptionals, boolean includeSingles) {
            return this.getRemaining(Set.of(), includeOptionals, includeSingles);
        }

        public SeriesGraph getRemaining(Set<String> defeats, boolean includeOptionals) {
            return this.getRemaining(defeats, includeOptionals, false);
        }

        public SeriesGraph getRemaining(Set<String> defeats, boolean includeOptionals, boolean includeSingles) {
            return this.getRemaining(defeats, includeOptionals, includeSingles, false);
        }

        public SeriesGraph getRemaining(Set<String> defeats, boolean includeOptionals, boolean includeSingles, boolean excludeSiblings) {
            var copy = new SeriesGraph(this);

            this.list.stream()
                .filter(tn -> (includeSingles || !tn.isAlone())
                    && (includeOptionals || !tn.isOptional()) && !tn.isDefeated(defeats))
                .forEach(tn -> {
                    if(!excludeSiblings || tn.siblings().map(sib -> sib.id()).noneMatch(copy.map.keySet()::contains)) {
                        copy.list.add(tn);
                        copy.map.put(tn.trainerId, tn);
                    }
                });

            return copy;
        }

        // topological
        private void sortGraph() {
            var list = List.copyOf(this.map.values());
            var succ = new HashMap<TrainerNode, Integer>();

            // get rid of trainers that don't have any edges
            var alone = list.stream()
                .filter(TrainerNode::isAlone)
                .sorted((tn1, tn2) -> tn1.trainerId.compareTo(tn2.trainerId)).toList();

            list = list.stream()
                .filter(tn -> !tn.isAlone())
                .collect(Collectors.toList());

            // initialize edge counts
            list.stream()
                .filter(tn -> tn.ancestors.isEmpty())
                .forEach(tn -> this.initCount(tn, succ));

            var sorted = new ArrayList<TrainerNode>();
            var batch = new ArrayList<TrainerNode>();
            
            while(list.size() > 0) {
                var it = list.iterator();

                while(it.hasNext()) {
                    var next = it.next();

                    if(succ.compute(next, (k, v) -> v - 1) < 0) {
                        batch.add(next);
                        it.remove();
                    }

                    next.seal();
                }

                batch.sort((tn1, tn2) -> tn1.trainerId.compareTo(tn2.trainerId));
                sorted.addAll(batch);
                batch.clear();
            }

            list.addAll(sorted);
            list.addAll(alone);
            this.list = List.copyOf(list);
        }

        private void initCount(TrainerNode start, Map<TrainerNode, Integer> succ) {
            var c = succ.computeIfAbsent(start, k -> 0);

            start.successors.forEach(stn -> {
                succ.compute(stn, (k, v) -> v == null ? c + 1 : Math.max(c + 1, v));
                this.initCount(stn, succ);
            });
        }
        
        @Override
        public String toString() {
            var sb = new StringBuilder();
            this.list.stream().forEach(tn -> sb.append(" -> ").append(tn.trainerId));
            return sb.toString();
        }
    }

    public class TrainerNode implements Serializable {
        private static final long serialVersionUID = 0L;
        
        private Set<TrainerNode> ancestors = new LinkedHashSet<>();
        private Set<TrainerNode> successors = new LinkedHashSet<>();
        private Set<TrainerNode> siblings = new LinkedHashSet<>();
        private String trainerId;
        private boolean optional;

        private boolean sealedAlone;
        private boolean sealedOptional;
        private boolean sealed;

        public TrainerNode(String trainerId, boolean optional) {
            this.trainerId = trainerId;
            this.optional = optional;
        }

        public String id() {
            return this.trainerId;
        }

        /**
         * Trainers earlier in progression.
         */
        public Stream<TrainerNode> successors() {
            return this.successors.stream();
        }

        /**
         * Trainers later in progression.
         */
        public Stream<TrainerNode> ancestors() {
            return this.ancestors.stream();
        }

        public Stream<TrainerNode> siblings() {
            return this.siblings.stream();
        }

        public boolean isAlone() {
            return this.isAlone(new HashSet<>());
        }

        public boolean isOptional() {
            return this.isOptional(new HashSet<>());
        }

        public boolean isDefeated(Set<String> trainerIds) {
            return this.isDefeated(trainerIds, new HashSet<>());
        }

        private boolean isAlone(Set<TrainerNode> visited) {
            if(this.sealed) {
                return this.sealedAlone;
            }

            visited.add(this);

            return this.ancestors.isEmpty() && this.successors.isEmpty() && this.siblings.stream()
                .filter(sib -> !visited.contains(sib))
                .allMatch(sib -> sib.isAlone(visited));
        }

        private boolean isOptional(Set<TrainerNode> visited) {
            if(this.sealed) {
                return this.sealedOptional;
            }

            return visited.add(this) && (this.optional
                || this.siblings.stream().anyMatch(sib -> sib.isOptional(visited))
                || this.successors.stream().anyMatch(suc -> suc.isOptional(visited)));
        }

        private boolean isDefeated(Set<String> trainerIds, Set<TrainerNode> visited) {
            return visited.add(this) && (trainerIds.contains(this.trainerId)
                || this.siblings.stream().anyMatch(sib -> sib.isDefeated(trainerIds, visited))
                || this.ancestors.stream().anyMatch(anc -> anc.isDefeated(trainerIds, visited)));
        }

        private void seal() {
            this.sealedAlone = this.isAlone();
            this.sealedOptional = this.isOptional();
            this.sealed = true;
        }

        @Override
        public String toString() {
            return this.id();
        }
    }
}

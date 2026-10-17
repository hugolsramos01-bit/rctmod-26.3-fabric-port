package com.gitlab.srcmc.rctmod.api.utils.collections;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

class Collection2dDeserializerTest {
    private final Gson gson = new GsonBuilder()
        .registerTypeAdapter(StringList2d.class, StringList2d.createDeserializer())
        .registerTypeAdapter(StringSet2d.class, StringSet2d.createDeserializer())
        .registerTypeAdapter(StringSetList.class, StringSetList.createDeserializer())
        .create();

    @Test
    void stringListDeserializerSupportsScalarFlatAndNestedArrays() {
        assertEquals(List.of(List.of("one")), this.gson.fromJson("\"one\"", StringList2d.class));
        assertEquals(List.of(List.of("one"), List.of("two")),
            this.gson.fromJson("[\"one\",\"two\"]", StringList2d.class));
        assertEquals(List.of(List.of("one", "two"), List.of("three")),
            this.gson.fromJson("[[\"one\",\"two\"],\"three\",null]", StringList2d.class));
    }

    @Test
    void setBackedDeserializersRetainSetSemantics() {
        assertEquals(Set.of(Set.of("one", "two")),
            this.gson.fromJson("[[\"one\",\"two\",\"one\"]]", StringSet2d.class));
        assertEquals(List.of(Set.of("one", "two"), Set.of("three")),
            this.gson.fromJson("[[\"one\",\"two\",\"one\"],\"three\"]", StringSetList.class));
    }
}

package com.gitlab.srcmc.rctmod.api.data.save;

import java.nio.file.Path;
import java.util.function.Function;
import java.util.function.Supplier;

import com.mojang.serialization.Codec;
import com.gitlab.srcmc.rctmod.ModCommon;

import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.Level;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.storage.SavedDataStorage;

/** Helpers for preserving RCT's existing NBT payloads with the SavedDataType API. */
public final class SavedDataCodecs {
    private SavedDataCodecs() {}

    public static <T extends SavedData> Codec<T> codec(
        Function<CompoundTag, T> decoder,
        Function<T, CompoundTag> encoder
    ) {
        return CompoundTag.CODEC.xmap(
            decoder,
            value -> encoder.apply(value));
    }

    /**
     * The new storage API resolves IDs under data/<namespace>/. Keep a stable namespaced ID,
     * while callers pass the old flat filename (without .dat) for one-time compatibility reads.
     */
    public static <T extends SavedData> SavedDataType<T> type(
        String oldFlatFileName,
        Supplier<T> constructor,
        Codec<T> codec
    ) {
        return new SavedDataType<>(
            Identifier.fromNamespaceAndPath(ModCommon.MOD_ID, oldFlatFileName),
            constructor,
            codec,
            DataFixTypes.LEVEL);
    }

    /** Reads a pre-SavedDataType flat file if present. The caller should only use this on cache miss. */
    public static <T extends SavedData> T readLegacy(
        SavedDataStorage storage,
        Path oldFile,
        SavedDataType<T> type
    ) {
        try {
            if(!oldFile.toFile().isFile()) {
                return null;
            }

            var root = storage.readTagFromDisk(
                oldFile,
                type.dataFixType(),
                SharedConstants.getCurrentVersion().dataVersion().version());
            var payload = root.getCompound("data").orElseGet(CompoundTag::new);
            return type.codec().parse(NbtOps.INSTANCE, payload)
                .resultOrPartial(error -> ModCommon.LOG.error("Failed decoding legacy saved data {}: {}", oldFile, error))
                .orElse(null);
        } catch(Exception error) {
            ModCommon.LOG.error("Failed reading legacy saved data {}", oldFile, error);
            return null;
        }
    }

    public static <T extends SavedData> T getOrCreate(
        SavedDataStorage storage,
        SavedDataType<T> type,
        Path oldFile
    ) {
        var existing = storage.get(type);
        if(existing != null) {
            return existing;
        }

        var legacy = readLegacy(storage, oldFile, type);
        if(legacy != null) {
            storage.set(type, legacy);
            return legacy;
        }

        return storage.computeIfAbsent(type);
    }

    public static Path dimensionDataFile(Path worldRoot, ResourceKey<Level> dimension, String oldFileName) {
        var dimensionRoot = worldRoot;
        if(dimension.equals(Level.NETHER)) {
            dimensionRoot = worldRoot.resolve("DIM-1");
        } else if(dimension.equals(Level.END)) {
            dimensionRoot = worldRoot.resolve("DIM1");
        } else if(!dimension.equals(Level.OVERWORLD)) {
            var location = dimension.identifier();
            dimensionRoot = worldRoot.resolve("dimensions")
                .resolve(location.getNamespace()).resolve(location.getPath());
        }

        return dimensionRoot.resolve("data").resolve(oldFileName + ".dat");
    }
}

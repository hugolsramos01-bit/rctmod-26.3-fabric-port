package com.gitlab.srcmc.rctmod.client.renderer;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import com.gitlab.srcmc.rctmod.ModCommon;
import com.gitlab.srcmc.rctmod.mixins.client.SkinTextureDownloaderInvoker;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/** Optional appearance metadata; existing RCT skins keep their original texture and model. */
public final class TrainerAppearanceResolver {
    public record Appearance(Identifier texture, boolean slim) {}
    // A renderer is rebuilt on resource reload, so this cache follows the resource-pack lifetime.
    private final Map<Identifier, Appearance> cache = new HashMap<>();

    public Appearance resolve(Identifier texture) {
        return cache.computeIfAbsent(texture, this::load);
    }

    private Appearance load(Identifier texture) {
        var client = Minecraft.getInstance();
        var resources = client.getResourceManager();
        var metadata = resources.getResource(Identifier.fromNamespaceAndPath(
            texture.getNamespace(), texture.getPath() + ".mcmeta"));
        if (metadata.isEmpty()) return new Appearance(texture, false);
        try (var reader = new InputStreamReader(metadata.get().open(), StandardCharsets.UTF_8)) {
            var root = JsonParser.parseReader(reader).getAsJsonObject();
            if (!root.has("rct_trainer")) return new Appearance(texture, false);
            var settings = root.getAsJsonObject("rct_trainer");
            String model = settings.has("model") ? settings.get("model").getAsString() : "classic";
            if (!model.equals("classic") && !model.equals("slim"))
                throw new IllegalArgumentException("Unknown trainer model: " + model);
            boolean slim = model.equals("slim");
            boolean legacy = settings.has("legacy") && settings.get("legacy").getAsBoolean();
            boolean convertArms = settings.has("convert_classic_arms")
                && settings.get("convert_classic_arms").getAsBoolean();
            if (convertArms && !slim) throw new IllegalArgumentException("Arm conversion requires slim model");
            if (!legacy && !convertArms) return new Appearance(texture, slim);
            try (var input = resources.getResourceOrThrow(texture).open()) {
                NativeImage image = NativeImage.read(input);
                try {
                    if (legacy) {
                        image = SkinTextureDownloaderInvoker.rctmod$processLegacySkin(image, texture.toString());
                    }
                    if (image == null || image.getWidth() != 64 || image.getHeight() != 64)
                        throw new IllegalArgumentException("Converted trainer skin must be 64x64");
                    if (convertArms) convertArms(image);
                    Identifier generated = Identifier.fromNamespaceAndPath("rctmod",
                        "generated/trainers/" + texture.getNamespace() + "/" + texture.getPath());
                    client.getTextureManager().register(generated,
                        new DynamicTexture(() -> "RCT trainer " + texture, image));
                    image = null; // TextureManager now owns the image.
                    return new Appearance(generated, slim);
                } finally {
                    if (image != null) image.close();
                }
            }
        } catch (Exception failure) {
            ModCommon.LOG.error("Invalid trainer appearance metadata for {}; keeping original skin", texture, failure);
            return new Appearance(texture, false);
        }
    }

    /** Repack every arm face into Alex UVs; does not stretch unrelated parts of the skin. */
    private static void convertArms(NativeImage image) {
        try (var source = new NativeImage(64, 64, true)) {
            source.copyFrom(image);
            for (int[] origin : new int[][] {{40, 16}, {40, 32}, {32, 48}, {48, 48}}) {
                int x = origin[0], y = origin[1];
                image.fillRect(x, y, 16, 16, 0);
                face(source, image, x + 4, y, 4, 4, x + 4, y, 3);
                face(source, image, x + 8, y, 4, 4, x + 7, y, 3);
                face(source, image, x, y + 4, 4, 12, x, y + 4, 4);
                face(source, image, x + 4, y + 4, 4, 12, x + 4, y + 4, 3);
                face(source, image, x + 8, y + 4, 4, 12, x + 7, y + 4, 4);
                face(source, image, x + 12, y + 4, 4, 12, x + 11, y + 4, 3);
            }
        }
    }

    private static void face(NativeImage source, NativeImage target, int sx, int sy,
                             int sw, int height, int dx, int dy, int width) {
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++)
                target.setPixel(dx + x, dy + y,
                    source.getPixel(sx + (2 * x + 1) * sw / (2 * width), sy + y));
    }
}

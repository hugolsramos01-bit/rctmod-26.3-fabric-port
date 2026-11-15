package com.gitlab.srcmc.rctmod.mixins.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.SkinTextureDownloader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Reuse Minecraft's legacy skin conversion, including mirrored limbs and alpha rules. */
@Mixin(SkinTextureDownloader.class)
public interface SkinTextureDownloaderInvoker {
    @Invoker("processLegacySkin")
    static NativeImage rctmod$processLegacySkin(NativeImage image, String name) {
        throw new AssertionError("Mixin invoker was not applied");
    }
}

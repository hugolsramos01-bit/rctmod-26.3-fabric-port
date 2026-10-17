/*
 * This file is part of Radical Cobblemon Trainers.
 * Copyright (c) 2026, HDainester, All rights reserved.
 *
 * Radical Cobblemon Trainers can be redistributed and/or modified under the terms of the
 * Mod Community License (MCOML).
 */
package com.gitlab.srcmc.rctmod.mixins.client;

import com.gitlab.srcmc.rctmod.ModRegistries;
import com.gitlab.srcmc.rctmod.client.renderer.TargetArrowRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class ItemRendererMixin {
    @Inject(method = "submitArmWithItem", at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V",
            ordinal = 1,
            shift = At.Shift.AFTER))
    private void rctmod$submitTrainerCardTargetArrow(PlayerRenderState playerState,
            FirstPersonHandsAndItemsRenderState handsState, float partialTick, float swingProgress,
            InteractionHand hand, float swing, ItemStack itemStack, float equipProgress,
            PoseStack poseStack, SubmitNodeCollector collector, int packedLight, CallbackInfo ci) {
        if (itemStack.is(ModRegistries.Items.TRAINER_CARD.get())) {
            var avatarState = playerState.avatarRenderState;
            if (avatarState != null) {
                boolean leftHand = (hand == InteractionHand.MAIN_HAND) == (avatarState.mainArm == HumanoidArm.LEFT);
                TargetArrowRenderer.getInstance().render(collector, poseStack, leftHand, partialTick);
            }
        }
    }
}

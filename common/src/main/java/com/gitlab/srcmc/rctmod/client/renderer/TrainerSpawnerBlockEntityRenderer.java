/*
 * This file is part of Radical Cobblemon Trainers.
 * Copyright (c) 2026, HDainester, All rights reserved.
 *
 * Radical Cobblemon Trainers can be redistributed and/or modified under the terms of the
 * Mod Community License (MCOML).
 */
package com.gitlab.srcmc.rctmod.client.renderer;

import java.util.ArrayList;
import java.util.List;
import org.joml.Quaternionf;
import com.gitlab.srcmc.rctmod.world.blocks.TrainerSpawnerBlock;
import com.gitlab.srcmc.rctmod.world.blocks.entities.TrainerSpawnerBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public class TrainerSpawnerBlockEntityRenderer implements BlockEntityRenderer<TrainerSpawnerBlockEntity, TrainerSpawnerBlockEntityRenderer.State> {
    private static final double PI2 = 2 * org.joml.Math.PI;

    public TrainerSpawnerBlockEntityRenderer(Context context) {
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(TrainerSpawnerBlockEntity be, State state, float partialTick, Vec3 cameraPos,
                                  ModelFeatureRenderer.CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(be, state, partialTick, cameraPos, breakProgress);
        var items = be.getRenderItems();
        var level = be.getLevel();
        state.items.clear();
        if (level == null) return;

        var itemOwner = new ItemOwner() {
            @Override
            public Level level() {
                return level;
            }

            @Override
            public Vec3 position() {
                return Vec3.atCenterOf(be.getBlockPos());
            }

            @Override
            public float getVisualRotationYInDegrees() {
                return 0f;
            }
        };

        for (var item : items) {
            var itemState = new ItemStackRenderState();
            Minecraft.getInstance().getItemModelResolver().updateForTopItem(
                itemState, item.getDefaultInstance(), ItemDisplayContext.GROUND, level, itemOwner, 0);
            state.items.add(itemState);
        }

        double t = (level.getGameTime() + partialTick) / (TrainerSpawnerBlock.isBoosted(be.getBlockState()) ? 20.0 : 60.0);
        int wholeTicks = (int)t;
        be.renderState.targetP = ((wholeTicks % 2) + (t - wholeTicks)) * org.joml.Math.PI;
        be.renderState.p = wlerp(be.renderState.p, be.renderState.targetP, 0.05, PI2);
        state.rotation = be.renderState.p;
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState cameraState) {
        double count = state.items.size();
        double rotation = state.rotation;
        float translationY = (float)(0.425 + org.joml.Math.sin(rotation / 2) * 0.05);
        Quaternionf rotationY = new Quaternionf().rotateLocalY((float)rotation);

        for (int index = 0; index < state.items.size(); index++) {
            double x = count > 1 ? 0.5 + 0.15 * org.joml.Math.cos(rotation + PI2 * index / count) : 0.5;
            double z = count > 1 ? 0.5 + 0.15 * org.joml.Math.sin(rotation + PI2 * index / count) : 0.5;
            poseStack.pushPose();
            poseStack.translate(x, translationY, z);
            poseStack.scale(0.75f, 0.75f, 0.75f);
            poseStack.rotate(rotationY);
            state.items.get(index).submit(poseStack, collector, state.lightCoords, 0, 0);
            poseStack.popPose();
        }
    }

    private static double wlerp(double from, double to, double amount, double max) {
        double delta = from > to ? to + max - from : to - from;
        double result = from + delta * amount;
        return result > max ? result - max : result;
    }

    public static class State extends BlockEntityRenderState {
        private final List<ItemStackRenderState> items = new ArrayList<>();
        private double rotation;
    }
}

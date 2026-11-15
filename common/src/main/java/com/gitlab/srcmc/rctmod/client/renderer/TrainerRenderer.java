/*
 * This file is part of Radical Cobblemon Trainers.
 * Copyright (c) 2026, HDainester, All rights reserved.
 *
 * Radical Cobblemon Trainers can be redistributed and/or modified under the terms of the
 * Mod Community License (MCOML).
 */
package com.gitlab.srcmc.rctmod.client.renderer;

import com.gitlab.srcmc.rctmod.client.ModClient;
import com.gitlab.srcmc.rctmod.world.entities.TrainerMob;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;

public class TrainerRenderer extends HumanoidMobRenderer<TrainerMob, TrainerRenderer.TrainerRenderState, TrainerModel> {
    private static final Identifier FALLBACK_TEXTURE = Identifier.withDefaultNamespace("textures/entity/player/wide/steve.png");
    private final TrainerModel classicModel;
    private final TrainerModel slimModel;
    private final TrainerAppearanceResolver appearances = new TrainerAppearanceResolver();

    public TrainerRenderer(EntityRendererProvider.Context context) {
        super(context, new TrainerModel(context.bakeLayer(ModelLayers.PLAYER)), 0.4f);
        classicModel = this.model;
        slimModel = new TrainerModel(context.bakeLayer(ModelLayers.PLAYER_SLIM));
        for (boolean slim : new boolean[] {false, true}) {
            ArmorModelSet<HumanoidModel<TrainerRenderState>> armorModels = ArmorModelSet.bake(
                slim ? ModelLayers.PLAYER_SLIM_ARMOR : ModelLayers.PLAYER_ARMOR,
                context.getModelSet(), part -> new HumanoidModel<TrainerRenderState>(part));
            this.addLayer(new HumanoidArmorLayer<TrainerRenderState, TrainerModel, HumanoidModel<TrainerRenderState>>(
                this, armorModels, context.getEquipmentRenderer()) {
                @Override
                public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light,
                                   TrainerRenderState state, float yRot, float xRot) {
                    if (state.slim == slim) super.submit(poseStack, collector, light, state, yRot, xRot);
                }
            });
        }
    }

    @Override
    public TrainerRenderState createRenderState() {
        return new TrainerRenderState();
    }

    @Override
    protected float getShadowRadius(TrainerRenderState state) {
        return state.boundingBoxWidth / 1.5f;
    }

    @Override
    public void extractRenderState(TrainerMob mob, TrainerRenderState state, float partialTick) {
        super.extractRenderState(mob, state, partialTick);
        var appearance = appearances.resolve(ModClient.RESOURCE_MANAGER
            .findResource(mob.getTrainerId(), "textures").orElse(FALLBACK_TEXTURE));
        state.texture = appearance.texture();
        state.slim = appearance.slim();
        state.speechBubble = mob.getActiveMessage() == null ? null : mob.getActiveMessage().bubble(mob, this.getFont());
    }

    @Override
    public Identifier getTextureLocation(TrainerRenderState state) {
        return state.texture;
    }

    @Override
    public void submit(TrainerRenderState state, PoseStack poseStack, SubmitNodeCollector collector, net.minecraft.client.renderer.state.level.CameraRenderState cameraState) {
        this.model = state.slim ? slimModel : classicModel;
        super.submit(state, poseStack, collector, cameraState);
        SpeechBubbleRenderHelper.submit(state.speechBubble, state, poseStack, collector, cameraState);
    }

    /** Render-state payload kept with the frame snapshot, rather than read during submit. */
    public static class TrainerRenderState extends HumanoidRenderState {
        public boolean slim;
        public boolean showHat = true;
        public boolean showJacket = true;
        public boolean showLeftPants = true;
        public boolean showRightPants = true;
        public boolean showLeftSleeve = true;
        public boolean showRightSleeve = true;
        public Identifier texture = FALLBACK_TEXTURE;
        public TrainerMob.Message.SpeechBubble speechBubble;
    }
}

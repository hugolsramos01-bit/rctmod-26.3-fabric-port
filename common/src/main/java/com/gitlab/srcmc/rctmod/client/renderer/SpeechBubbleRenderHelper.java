/*
 * This file is part of Radical Cobblemon Trainers.
 * Copyright (c) 2026, HDainester, All rights reserved.
 *
 * Radical Cobblemon Trainers can be redistributed and/or modified under the terms of the
 * Mod Community License (MCOML).
 */
package com.gitlab.srcmc.rctmod.client.renderer;

import com.gitlab.srcmc.rctmod.world.entities.TrainerMob.Message.SpeechBubble;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;

public final class SpeechBubbleRenderHelper {
    private static final float HEIGHT_OFFSET = 0.55f;
    private static final float TEXT_SCALE = 0.02f;
    private static final int TEXT_BACKGROUND = 0x00000000;
    private static final int FULL_BRIGHT_LIGHT = 0x00F000F0;
    private static final int NO_OVERLAY = 0;
    private static final float BACKGROUND_Z = -0.01f;

    private SpeechBubbleRenderHelper() {}

    public static void submit(SpeechBubble bubble, EntityRenderState entity, PoseStack poseStack,
                              SubmitNodeCollector collector, CameraRenderState cameraState) {
        if (bubble == null) return;

        float alpha = bubble.alpha();
        if (alpha <= 0f) return;

        poseStack.pushPose();
        poseStack.translate(0, entity.boundingBoxHeight + HEIGHT_OFFSET, 0);
        poseStack.rotate(cameraState.orientation);
        poseStack.scale(TEXT_SCALE, -TEXT_SCALE, TEXT_SCALE);

        float right = bubble.left + bubble.width;
        float bottom = bubble.top + bubble.height;
        int alphaByte = (int)Math.ceil(alpha * 255f);
        collector.submitCustomGeometry(poseStack, SpeechBubbleRenderTypes.background(bubble.texture),
            (pose, vertices) -> submitBackground(vertices, pose, bubble.left, bubble.top, right, bottom, alphaByte));

        float textY = bubble.yOff + bubble.top + bubble.vPadding;
        for (var line : bubble.lines()) {
            int lineWidth = bubble.font.width(line);
            float textX = bubble.xOff - lineWidth / 2f;
            int color = scaleAlpha(bubble.textureInfo.complement(), alpha);
            if (lineWidth > bubble.maxTextWidth && lineWidth > 0) {
                poseStack.pushPose();
                poseStack.translate(0, textY, 0);
                poseStack.scale(bubble.maxTextWidth / lineWidth, 1f, 1f);
                collector.submitText(poseStack, -lineWidth / 2f, 0, line, false, Font.DisplayMode.NORMAL,
                    FULL_BRIGHT_LIGHT, color, scaleAlpha(TEXT_BACKGROUND, alpha), 0);
                poseStack.popPose();
            } else {
                collector.submitText(poseStack, textX, textY, line, false, Font.DisplayMode.NORMAL,
                    FULL_BRIGHT_LIGHT, color, scaleAlpha(TEXT_BACKGROUND, alpha), 0);
            }
            textY += bubble.font.lineHeight;
        }
        poseStack.popPose();
    }

    private static void submitBackground(VertexConsumer vertices, PoseStack.Pose pose,
                                         float left, float top, float right, float bottom, int alpha) {
        putVertex(vertices, pose, left, top, BACKGROUND_Z, 0f, 0f, alpha);
        putVertex(vertices, pose, left, bottom, BACKGROUND_Z, 0f, 1f, alpha);
        putVertex(vertices, pose, right, bottom, BACKGROUND_Z, 1f, 1f, alpha);
        putVertex(vertices, pose, right, top, BACKGROUND_Z, 1f, 0f, alpha);
    }

    private static void putVertex(VertexConsumer vertices, PoseStack.Pose pose, float x, float y, float z,
                                  float u, float v, int alpha) {
        vertices.addVertex(pose, x, y, z)
            .setColor(255, 255, 255, alpha)
            .setUv(u, v)
            .setOverlay(NO_OVERLAY)
            .setLight(FULL_BRIGHT_LIGHT)
            .setNormal(pose, 0f, 0f, 1f);
    }

    private static int scaleAlpha(int color, float scale) {
        int alpha = (int)Math.max(4, ((color >>> 24) & 0xFF) * scale);
        return (alpha << 24) | (color & 0x00FFFFFF);
    }
}

/*
 * This file is part of Radical Cobblemon Trainers.
 * Copyright (c) 2026, HDainester, All rights reserved.
 *
 * Radical Cobblemon Trainers can be redistributed and/or modified under the terms of the
 * Mod Community License (MCOML).
 */
package com.gitlab.srcmc.rctmod.client.renderer;

import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

/** Render types backed by Minecraft's registered 26.3 render pipelines. */
public final class SpeechBubbleRenderTypes {
    private SpeechBubbleRenderTypes() {}

    public static RenderType background(Identifier texture) {
        return RenderTypes.entityTranslucent(texture);
    }

    public static RenderType text(Identifier texture) {
        return RenderTypes.text(texture);
    }
}

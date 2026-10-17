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
package com.gitlab.srcmc.rctmod.client.screens.widgets;

import java.util.function.Consumer;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractScrollArea;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;

public abstract class TrainerDataWidget extends AbstractScrollArea implements IPaginated {
    public static final float INNER_SCALE = 0.65f;
    protected Font font;

    public TrainerDataWidget(int x, int y, int w, int h, Font font) {
        super(x, y, w, h, Component.empty(), AbstractScrollArea.defaultSettings(9));
        this.font = font;
    }

    public int getInnerPadding() {
        return 4;
    }

    public double getScrollAmount() {
        return this.scrollAmount();
    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        if(super.isMouseOver(mouseX, mouseY)) {
            return true;
        }

        return this.isActive() && !this.scrollable()
            && mouseX >= this.getRight() && mouseX < this.getRight() + 8
            && mouseY >= this.getY() && mouseY < this.getBottom();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if(this.updateScrolling(event)) {
            return true;
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    protected int contentHeight() {
        return this.getContentHeight();
    }

    protected int getContentHeight() {
        // Include the same screen-space padding used when translating the content.
        return (int)Math.ceil(this.innerContentHeight() * INNER_SCALE) + 2 * this.getInnerPadding();
    }

    protected int innerContentHeight() {
        return this.getHeight() - 8;
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float delta) {
        if(this.scrollable()) {
            guiGraphics.fill(this.getX(), this.getY(), this.getX() + this.getWidth(), this.getY() + this.getHeight(), 0x80000000);
        }
        guiGraphics.fill(this.getX(), this.getY(), this.getX() + this.getWidth(), this.getY() + 1, -8355712);
        guiGraphics.fill(this.getX(), this.getY() + this.getHeight() - 1, this.getX() + this.getWidth(), this.getY() + this.getHeight(), -8355712);
        guiGraphics.fill(this.getX(), this.getY(), this.getX() + 1, this.getY() + this.getHeight(), -8355712);
        guiGraphics.fill(this.getX() + this.getWidth() - 1, this.getY(), this.getX() + this.getWidth(), this.getY() + this.getHeight(), -8355712);

        guiGraphics.enableScissor(this.getX(), this.getY(), this.getX() + this.getWidth(), this.getY() + this.getHeight());
        guiGraphics.pose().pushMatrix();
        guiGraphics.pose().translate(this.getX() + getInnerPadding(), this.getY() + getInnerPadding() - (float)this.scrollAmount());
        guiGraphics.pose().scale(INNER_SCALE, INNER_SCALE);
        this.renderPage(guiGraphics, mouseX, mouseY, delta);
        guiGraphics.pose().popMatrix();
        guiGraphics.disableScissor();

        if(this.scrollable()) {
            this.extractScrollbar(guiGraphics, mouseX, mouseY);
        } else {
            int x = this.getX() + this.getWidth();
            int y = this.getY();
            guiGraphics.fill(x, y, x + 8, y + this.getHeight(), -8355712);
            guiGraphics.fill(x, y, x + 7, y + this.getHeight() - 1, -4144960);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput arg0) {
        // TODO
    }

    public double localX(double absX) {
        return (absX - this.getX()) / INNER_SCALE - this.getInnerPadding();
    }

    public double localY(double absY) {
        return (absY - this.getY() + this.scrollAmount()) / INNER_SCALE - this.getInnerPadding();
    }

    protected static<T> MutableComponent toComponent(T value) {
        return ((value instanceof MutableComponent c) ? c : Component.literal(String.valueOf(value))).withStyle(ChatFormatting.GREEN);
    }

    protected abstract void renderPage(GuiGraphicsExtractor guiGraphics, int x, int y, float f);

    public class HoverElement<T extends Renderable & GuiEventListener> implements Renderable {
        public final T element;
        private final Consumer<T> onHoverStart;
        private final Consumer<T> onHoverEnd;

        public HoverElement(T element, Consumer<T> onHoverStart, Consumer<T> onHoverEnd) {
            this.element = element;
            this.onHoverStart = onHoverStart;
            this.onHoverEnd = onHoverEnd;
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor guiGraphics, int x, int y, float f) {
            if(this.element.isMouseOver(localX(x), localY(y))) {
                this.onHoverStart.accept(this.element);
            } else {
                this.onHoverEnd.accept(this.element);
            }

            this.element.extractRenderState(guiGraphics, x, y, f);
        }
    }
}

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
package com.gitlab.srcmc.rctmod.client.screens.widgets.text;

import java.util.ArrayList;
import java.util.List;

import com.gitlab.srcmc.rctmod.client.screens.widgets.TrainerDataWidget;

import net.minecraft.util.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.TextAlignment;
import net.minecraft.client.gui.GuiGraphicsExtractor.HoveredTextEffects;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

public class MultiStyleStringWidget extends StringWidget {
   private static final double PI_HALF = Math.PI/2;
   private static final double PI_DOUBLE = 2*Math.PI;

   private final List<Component> styles = new ArrayList<>();
   private TrainerDataWidget owner;
   private boolean scrolling;
   private float alignX;

   public MultiStyleStringWidget(TrainerDataWidget owner, Component c, Font f) {
      super(c, f);
      this.styles.add(c);
      this.owner = owner;
      this.active = true;
   }

   public MultiStyleStringWidget(TrainerDataWidget owner, int x, int y, Component c, Font f) {
      super(x, y, c, f);
      this.styles.add(c);
      this.owner = owner;
      this.active = true;
   }

   public MultiStyleStringWidget(TrainerDataWidget owner, int x, int y, int w, int h, Component c, Font f) {
      super(x, y, w, h, c, f);
      this.styles.add(c);
      this.owner = owner;
      this.active = true;
   }

   @Override
   public int getWidth() {
      return this.width;
   }

   @Override
   public void setMessage(Component component) {
      var width = this.getWidth();
      super.setMessage(component);
      this.setWidth(width);
   }

   public MultiStyleStringWidget addStyle(Style style) {
      this.styles.add(this.styles.get(0).copy().withStyle(style));
      return this;
   }

   public void setStyle(int i) {
      this.setMessage(this.styles.get(Math.max(0, Math.min(this.styles.size() - 1, i))));
   }

   public MultiStyleStringWidget scrolling() {
      return this.scrolling(true);
   }

   public MultiStyleStringWidget scrolling(boolean value) {
      this.scrolling = value;
      return this;
   }

   public MultiStyleStringWidget alignRight() {
      this.alignX = 1.0f;
      return this;
   }

   public MultiStyleStringWidget alignLeft() {
      this.alignX = 0f;
      return this;
   }

   public MultiStyleStringWidget alignCenter() {
      this.alignX = 0.5f;
      return this;
   }

   @Override
   public void extractWidgetRenderState(GuiGraphicsExtractor guiGraphics, int i, int j, float c) {
      var component = this.getMessage();
      var font = this.getFont();
      var w = this.getWidth();
      var tw = font.width(component);
      var x = this.getX() + Math.round(this.alignX * (w - tw));
      var h = this.getHeight();
      var y = this.getY() + (h - 9) / 2;

      if(tw > w) {
         if(this.scrolling && this.isHovered(guiGraphics, i, j)) {
            var r = tw - w;
            var d = Util.getMillis() / 1000.0;
            var e = Math.max(r * 0.5, 3.0);
            var f = Math.sin(PI_HALF * Math.cos(PI_DOUBLE * d / e)) / 2.0 + 0.5;
            var g = Mth.lerp(f, 0.0, r);

            var x1 = this.absX();
            var x2 = x1 + this.absWidth();
            var y1 = this.absY();
            var y2 = y1 + this.absHeight();

            guiGraphics.enableScissor(x1, y1, x2, y2);
            guiGraphics.textRendererForWidget(this, HoveredTextEffects.TOOLTIP_AND_CURSOR).accept(x - (int)(g + 0.5), y, component);
            guiGraphics.disableScissor();
         } else {
            guiGraphics.textRendererForWidget(this, HoveredTextEffects.TOOLTIP_AND_CURSOR).accept(x, y, clip(component, w));
         }
      } else {
         guiGraphics.textRendererForWidget(this, HoveredTextEffects.TOOLTIP_AND_CURSOR).accept(x, y, component);
      }
   }

   protected int absX() {
      return (int)(this.owner.getX() + this.getX() * TrainerDataWidget.INNER_SCALE + 0.5f) + this.owner.getInnerPadding();
   }

   protected int absY() {
      return (int)(this.owner.getY() + this.getY() * TrainerDataWidget.INNER_SCALE - this.owner.getScrollAmount()) + this.owner.getInnerPadding();
   }

   protected int absWidth() {
      return (int)(this.getWidth() * TrainerDataWidget.INNER_SCALE /*+ 0.5f */);
   }

   protected int absHeight() {
      return this.getHeight();
   }

   public boolean isHovered(GuiGraphicsExtractor guiGraphics, int i, int j) {
      return this.isMouseOver(this.owner.localX(i), this.owner.localY(j));
   }

   private FormattedCharSequence clip(Component component, int w) {
      var font = this.getFont();
      var formattedText = font.substrByWidth(component, w - font.width(CommonComponents.ELLIPSIS));
      return Language.getInstance().getVisualOrder(FormattedText.composite(new FormattedText[]{formattedText, CommonComponents.ELLIPSIS}));
   }
}

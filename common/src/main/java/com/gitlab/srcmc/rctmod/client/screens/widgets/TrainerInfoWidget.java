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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import com.gitlab.srcmc.rctapi.api.util.Locations;
import com.gitlab.srcmc.rctmod.api.RCTMod;
import com.gitlab.srcmc.rctmod.api.data.pack.TrainerMobData;
import com.gitlab.srcmc.rctmod.api.data.sync.PlayerState;
import com.gitlab.srcmc.rctmod.api.utils.LangKeys;
import com.gitlab.srcmc.rctmod.client.screens.widgets.TrainerListWidget.EntryState;
import com.gitlab.srcmc.rctmod.client.screens.widgets.text.MultiStyleStringWidget;
import com.gitlab.srcmc.rctmod.client.screens.widgets.text.TextUtils;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.components.Renderable;
import com.gitlab.srcmc.rctmod.client.screens.widgets.text.AutoScaledStringWidget;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;

public class TrainerInfoWidget extends TrainerDataWidget {
    private static final int MAX_SPECIES_LENGTH = 28;
    private static final int MAX_BIOME_LENGTH = 24;

    public class PageContent {
        public final Component title;
        public final List<Renderable> renderables = new ArrayList<>();
        protected int height;

        private PageContent(Component title, Renderable... renderables) {
            this.title = title;

            for(var r : renderables) {
                this.renderables.add(r);
            }
        }
    }

    private Consumer<Integer> backClickedHandler;
    private String trainerId;
    private int page;

    private EntryState entryState;
    private TrainerMobData trainer;
    private int innerHeight;
    private int w, h, y;

    private List<PageContent> contents = new ArrayList<>();
    private HoverElement<MultiStyleStringWidget> back;
    private MultiStyleStringWidget number, name;
    private boolean obfuscated;
    private int ticks;

    public TrainerInfoWidget(int x, int y, int w, int h, Font font) {
        super(x, y, w, h, font);
    }

    public void tick() {
        if((this.entryState == EntryState.DISCOVERED_KEY || this.entryState == EntryState.HIDDEN_KEY) && this.name != null && this.ticks % TrainerListWidget.OBFUSCATION_INTERVAL_TICKS == 0) {
            var msg = this.name.getMessage().plainCopy().withStyle(ChatFormatting.GREEN);
            this.obfuscated = !this.obfuscated;

            if(this.obfuscated) {
                msg = msg.withStyle(ChatFormatting.OBFUSCATED);
            }

            this.name.setMessage(msg);
        }

        ++this.ticks;
    }

    public void initTrainerInfo(int trainerNr, String trainerId, EntryState entryState) {
        this.trainer = RCTMod.getInstance().getTrainerManager().getData(trainerId);
        this.trainerId = trainerId;
        this.entryState = entryState;

        this.w = (int)((this.getWidth() - 8)/INNER_SCALE);
        this.h = this.getHeight() / 6;
        this.y = 0;

        var displayName = entryState == EntryState.UNKNOWN ? "???" : trainer.getTrainerTeam().getName().getComponent().getString();
        var backX = (int)(this.w*0.9);

        this.back = new HoverElement<>(
            new MultiStyleStringWidget(this, backX, this.y, this.w - backX, h, toComponent("[X]"), this.font).addStyle(Style.EMPTY.withColor(ChatFormatting.RED)).alignRight(),
            msw -> msw.setStyle(1), msw -> msw.setStyle(0));

        this.number = new MultiStyleStringWidget(this, 0, this.y, this.w, this.h, toComponent(String.format("%04d: ", trainerNr)), this.font).alignLeft();
        this.name = new MultiStyleStringWidget(this, (int)(this.w*0.18), this.y, (int)(this.w*0.72), this.h, entryState == EntryState.HIDDEN_KEY ? toComponent(displayName)
            .withStyle(ChatFormatting.OBFUSCATED) : toComponent(displayName), this.font)
            .scrolling().alignLeft();

        this.back.element.active = true;
        this.contents.clear();
        this.contents.add(initOverviewPage());

        if(entryState != EntryState.UNKNOWN) {
            this.contents.add(initSpawningPage());
        }

        if(entryState == EntryState.DISCOVERED) {
            this.contents.add(initTeamPage());
            // this.contents.add(initLootPage()); // TODO: maybe
        }

        this.setPage(0);
        this.updateInnerHeight();
    }

    private PageContent initPage(Component title) {
        return new PageContent(title, this.number, this.name, this.back);
    }

    private PageContent initOverviewPage() {
        var pc = initPage(Component.translatable(LangKeys.GUI_TRAINER_CARD_OVERVIEW));
        var curSeries = PlayerState.get(Minecraft.getInstance().player).getCurrentSeries();
        this.y = 0;

        pc.renderables.add(new AutoScaledStringWidget(8, this.y += this.h, this.w, this.h, toComponent(String.format("%s: ", Component.translatable(LangKeys.GUI_TRAINER_CARD_TYPE).getString())), this.font).alignLeft());
        pc.renderables.add(new AutoScaledStringWidget(8, this.y, (int)(this.w*0.9), this.h, toComponent(this.trainer.getType().name().getComponent().getString()), this.font).alignRight());

        var player = Minecraft.getInstance().player;
        var reqCap = this.trainer.getRequiredLevelCap(player);
        var rewCap = this.trainer.getRewardLevelCap(player);

        pc.renderables.add(new AutoScaledStringWidget(8, this.y += this.h, this.w, this.h, toComponent(String.format("%s: ", Component.translatable(LangKeys.GUI_TRAINER_CARD_LEVEL_CAP).getString())), this.font).alignLeft());
        pc.renderables.add(new AutoScaledStringWidget(8, this.y, (int)(this.w*0.9), this.h, toComponent(String.format("%d -> %d", reqCap, Math.max(reqCap, rewCap))), this.font).alignRight());
        
        var tm = RCTMod.getInstance().getTrainerManager();
        var first = new boolean[]{true};

        this.trainer.getMissingRequirements(Set.of()).map(tm::getData).filter(tmd -> tmd.isOfSeries(curSeries)).sorted((tmd1, tmd2) -> {
            var c = Integer.compare(tmd1.getRequiredLevelCap(player), tmd2.getRequiredLevelCap(player));
            return c == 0 ? tmd1.getTrainerTeam().getName().compareTo(tmd2.getTrainerTeam().getName()) : c;
        }).forEach(tmd -> {
            if(first[0]) {
                pc.renderables.add(new AutoScaledStringWidget(8, this.y += this.h , this.w, this.h, toComponent(Component.translatable(LangKeys.GUI_TRAINER_CARD_REQUIRED_TRAINERS).getString()), this.font).alignLeft());
                first[0] = false;
            }

            pc.renderables.add(new AutoScaledStringWidget(16, this.y += this.h , this.w, this.h, toComponent(String.format("%s", tmd.getTrainerTeam().getName())), this.font).alignLeft());
        });

        var firstSeries = new boolean[]{true};
        var sm = RCTMod.getInstance().getSeriesManager();
        this.trainer.getMissingSeriesRequirements(Collections.emptyMap()).forEach(sid -> {
            if(firstSeries[0]) {
                pc.renderables.add(new AutoScaledStringWidget(8, this.y += this.h, this.w, this.h, toComponent(Component.translatable(LangKeys.GUI_TRAINER_CARD_REQUIRED_SERIES).getString()), this.font).alignLeft());
                firstSeries[0] = false;
            }
            var title = sm.getGraph(sid).getMetaData().title();
            pc.renderables.add(new AutoScaledStringWidget(16, this.y += this.h, this.w, this.h, toComponent(title.getComponent().getString()), this.font).alignLeft());
        });

        pc.height = this.y + this.h;
        return pc;
    }

    private PageContent initSpawningPage() {
        var pc = initPage(Component.translatable(LangKeys.GUI_TRAINER_CARD_SPAWNING));
        var mc = Minecraft.getInstance();
        var reg = mc.level.registryAccess().lookupOrThrow(Registries.BIOME);
        var config = RCTMod.getInstance().getServerConfig();
        var biomes = new PriorityQueue<Identifier>((r1, r2) -> {
            int i = r1.getNamespace().compareTo(r2.getNamespace());
            return i == 0 ? r1.getPath().compareTo(r2.getPath()) : i;
        });

        this.y = 0;
        var sigItem = BuiltInRegistries.ITEM.get(Identifier.parse(this.trainer.getSignatureItem())).map(net.minecraft.core.Holder::value).orElse(Items.AIR);
        
        if(sigItem != null && !Items.AIR.equals(sigItem)) {
            pc.renderables.add(new AutoScaledStringWidget(8, this.y += this.h , this.w, this.h, toComponent(Component.translatable(LangKeys.GUI_TRAINER_CARD_SIGNATURE_ITEM)), this.font).alignLeft());
            pc.renderables.add(new AutoScaledStringWidget(16, this.y += this.h, this.w, this.h, toComponent(sigItem.getDefaultInstance().getHoverName().getString()), this.font).alignLeft());
        }

        pc.renderables.add(new AutoScaledStringWidget(8, this.y += this.h , this.w, this.h, toComponent(Component.translatable(LangKeys.GUI_TRAINER_CARD_BIOMES)), this.font).alignLeft());

        reg.listElements().forEach(holder -> {
            var tags = holder.tags()
                .map(t -> t.location().getNamespace() + ":" + t.location().getPath())
                .collect(Collectors.toSet());

            // given tags without namespace match with any namespace
            holder.tags()
                .map(t -> t.location().getPath())
                .forEach(t -> tags.add(t));

            if(config.biomeTagBlacklist().stream().noneMatch(tags::contains)
                && this.trainer.getBiomeTagBlacklist().stream().noneMatch(tags::contains)
                && (config.biomeTagWhitelist().isEmpty() || config.biomeTagWhitelist().stream().anyMatch(tags::contains))
                && (this.trainer.getBiomeTagWhitelist().isEmpty() || this.trainer.getBiomeTagWhitelist().stream().anyMatch(tags::contains)))
            {
                // see DebugScreenOverlay#printBiome
                biomes.offer((Identifier)holder.unwrap().map(
                    r -> r.identifier(), b -> Identifier.fromNamespaceAndPath("[unregistered]", b.toString())));
            }
        });

        var namespace = "";

        while(!biomes.isEmpty()) {
            var rs = biomes.poll();

            if(!namespace.equals(rs.getNamespace())) {
                pc.renderables.add(new AutoScaledStringWidget(16, this.y += this.h , this.w, this.h, toComponent(TextUtils.trim(rs.getNamespace(), MAX_BIOME_LENGTH)), this.font).alignLeft());
                namespace = rs.getNamespace();
            }

            pc.renderables.add(new AutoScaledStringWidget(20, this.y += this.h , this.w, this.h, toComponent(TextUtils.trim(rs.getPath(), MAX_BIOME_LENGTH)), this.font).alignLeft());
        }

        pc.height = this.y + this.h;
        return pc;
    }

    private PageContent initTeamPage() {
        var pc = initPage(Component.translatable(LangKeys.GUI_TRAINER_CARD_TEAM));
        this.y = 0;
        pc.height = this.y + this.h;

        this.trainer.getTrainerTeam().getTeam().forEach(poke -> {
            pc.renderables.add(new AutoScaledStringWidget(8, this.y += this.h , this.w, this.h, toComponent(TextUtils.trim(Locations.withoutNamespace(poke.getSpecies()), MAX_SPECIES_LENGTH)), this.font).alignLeft());
            pc.renderables.add(new AutoScaledStringWidget(8, this.y, (int)(this.w*0.9), this.h, toComponent(poke.getLevel()), this.font).alignRight());
        });

        return pc;
    }

    // private PageContent initLootPage() {
    //     var pc = initPage(Component.translatable(LangKeys.GUI_TRAINER_CARD_LOOT));
    //     this.y = this.identity == null ? 0 : this.h;
    //     pc.height = this.y + this.h;
    //     return pc;
    // }

    public String getTrainerId() {
        return this.trainerId;
    }

    public PageContent getPageContent(int page) {
        return this.contents.get(page);
    }

    @Override
    protected void renderPage(GuiGraphicsExtractor guiGraphics, int x, int y, float f) {
        for(var r : this.getPageContent(this.getPage()).renderables) {
            r.extractRenderState(guiGraphics, x, y, f);
        }
    }

    @Override
    public int getPage() {
        return this.page;
    }

    @Override
    public int getMaxPage() {
        return this.contents.size() - 1;
    }

    @Override
    public void setPage(int page) {
        if(page != this.page) {
            this.page = Math.max(0, Math.min(this.contents.size() - 1, page));
            this.updateInnerHeight();
            this.setScrollAmount(0);
        }
    }

    public void setOnBackClicked(Consumer<Integer> backClickedHandler) {
        this.backClickedHandler = backClickedHandler;
    }

    @Override
    protected int innerContentHeight() {
        return this.innerHeight;
    }

    private void updateInnerHeight() {
        this.innerHeight = Math.max((int)((this.getHeight() - 8)/INNER_SCALE), this.getPageContent(this.getPage()).height);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if(super.mouseClicked(event, doubleClick)) {
            if(this.backClickedHandler != null) {
                var x = localX(event.x());
                var y = localY(event.y());

                if(this.back.element.mouseClicked(new MouseButtonEvent(x, y, event.buttonInfo()), doubleClick)) {
                    this.backClickedHandler.accept(event.button());
                }
            }

            return true;
        }

        return false;
    }
}

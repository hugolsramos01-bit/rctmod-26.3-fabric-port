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
package com.gitlab.srcmc.rctmod.world.loot.conditions;

import java.util.function.BiFunction;

import com.gitlab.srcmc.rctmod.ModRegistries;
import com.gitlab.srcmc.rctmod.api.RCTMod;
import com.gitlab.srcmc.rctmod.world.entities.TrainerMob;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

public record DefeatCountCondition(Comparator comparator, int count) implements LootItemCondition {

    public static final MapCodec<DefeatCountCondition> CODEC = RecordCodecBuilder.mapCodec(
        instance -> instance.group(
            Comparator.CODEC.optionalFieldOf("comparator", Comparator.EQUAL).forGetter(DefeatCountCondition::comparator),
            Codec.INT.optionalFieldOf("count", 1).forGetter(DefeatCountCondition::count)
        ).apply(instance, DefeatCountCondition::new)
    );

    public MapCodec<DefeatCountCondition> codec() {
        return CODEC;
    }

    public boolean test(LootContext lootContext) {
        var player = lootContext.getOptional(LootContextParams.LAST_DAMAGE_PLAYER);

        if(player != null && lootContext.getOptional(LootContextParams.THIS_ENTITY) instanceof TrainerMob mob) {
            return this.comparator.test(RCTMod.getInstance().getTrainerManager().getBattleMemory(mob).getDefeatByCount(mob.getTrainerId(), player), this.count);
        }
        
        return false;
    }

    public enum Comparator implements StringRepresentable {
        EQUAL("==", (a, b) -> a.equals(b)),
        LESS("<", (a, b) -> a < b),
        LESS_OR_EQUAL("<=", (a, b) -> a <= b),
        GREATER(">", (a, b) -> a > b),
        GREATER_OR_EQUAL(">=", (a, b) -> a >= b),
        MODULO("%", (a, b) -> a % b == 0);

        public static final Codec<Comparator> CODEC = StringRepresentable.fromEnum(Comparator::values);
        private BiFunction<Integer, Integer, Boolean> testFunc;
        private String name;

        Comparator(String name, BiFunction<Integer, Integer, Boolean> testFunc) {
            this.testFunc = testFunc;
            this.name = name;
        }

        public boolean test(int a, int b) {
            return this.testFunc.apply(a, b);
        }

        @Override
        public String getSerializedName() {
            return this.name;
        }
    }
}

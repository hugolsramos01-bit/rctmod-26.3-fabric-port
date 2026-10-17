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
package com.gitlab.srcmc.rctmod;

import com.gitlab.srcmc.rctmod.advancements.criteria.CustomCriterionTrigger;
import com.gitlab.srcmc.rctmod.advancements.criteria.DefeatCountTrigger;
import com.gitlab.srcmc.rctmod.commands.arguments.TokenArgumentType;
import com.gitlab.srcmc.rctmod.world.blocks.TrainerRepelRodBlock;
import com.gitlab.srcmc.rctmod.world.blocks.TrainerSpawnerBlock;
import com.gitlab.srcmc.rctmod.world.blocks.entities.TrainerRepelRodBlockEntity;
import com.gitlab.srcmc.rctmod.world.blocks.entities.TrainerSpawnerBlockEntity;
import com.gitlab.srcmc.rctmod.world.entities.TrainerAssociation;
import com.gitlab.srcmc.rctmod.world.entities.TrainerMob;
import com.gitlab.srcmc.rctmod.world.items.TrainerCard;
import com.gitlab.srcmc.rctmod.world.loot.conditions.DefeatCountCondition;
import com.gitlab.srcmc.rctmod.world.loot.conditions.LevelRangeCondition;
import com.mojang.serialization.MapCodec;
import dev.architectury.registry.CreativeTabRegistry;
import dev.architectury.registry.level.entity.EntityAttributeRegistry;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.advancements.triggers.CriterionTrigger;
import net.minecraft.commands.synchronization.ArgumentTypeInfo;
import net.minecraft.commands.synchronization.SingletonArgumentInfo;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.TicketType;
import com.gitlab.srcmc.rctmod.api.service.TrainerSpawner;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

public final class ModRegistries {
    public class ArgumentTypes {
        public static final DeferredRegister<ArgumentTypeInfo<?, ?>> REGISTRY = DeferredRegister.create(ModCommon.MOD_ID, Registries.COMMAND_ARGUMENT_TYPE);
        public static final RegistrySupplier<ArgumentTypeInfo<TokenArgumentType, ?>> TOKEN_ARGUMENT_TYPE;

        static {
            TOKEN_ARGUMENT_TYPE = REGISTRY.register(location("token_argument_type"), () -> SingletonArgumentInfo.contextFree(TokenArgumentType::token));
        }
    }
    
    public class Entities {
        public static final DeferredRegister<EntityType<?>> REGISTRY = DeferredRegister.create(ModCommon.MOD_ID, Registries.ENTITY_TYPE);
        public static final RegistrySupplier<EntityType<TrainerMob>> TRAINER;
        public static final RegistrySupplier<EntityType<TrainerAssociation>> TRAINER_ASSOCIATION;

        static {
            TRAINER = REGISTRY.register(location("trainer"), TrainerMob::getEntityType);
            TRAINER_ASSOCIATION = REGISTRY.register(location("trainer_association"), TrainerAssociation::getEntityType);
        }
    }

    public class Items {
        public static final DeferredRegister<Item> REGISTRY = DeferredRegister.create(ModCommon.MOD_ID, Registries.ITEM);
        public static final RegistrySupplier<TrainerCard> TRAINER_CARD;
        public static final RegistrySupplier<BlockItem> TRAINER_SPAWNER;
        public static final RegistrySupplier<BlockItem> TRAINER_REPEL_ROD;

        static {
            TRAINER_CARD = REGISTRY.register(location("trainer_card"), () -> new TrainerCard(itemProperties("trainer_card")));
            TRAINER_SPAWNER = REGISTRY.register(location("trainer_spawner"), () -> new BlockItem(Blocks.TRAINER_SPAWNER.get(), itemProperties("trainer_spawner").useBlockDescriptionPrefix()));
            TRAINER_REPEL_ROD = REGISTRY.register(location("trainer_repel_rod"), () -> new BlockItem(Blocks.TRAINER_REPEL_ROD.get(), itemProperties("trainer_repel_rod").useBlockDescriptionPrefix()));
        }
    }

    public class Blocks {
        public static final DeferredRegister<Block> REGISTRY = DeferredRegister.create(ModCommon.MOD_ID, Registries.BLOCK);
        public static final RegistrySupplier<TrainerSpawnerBlock> TRAINER_SPAWNER;
        public static final RegistrySupplier<TrainerRepelRodBlock> TRAINER_REPEL_ROD;

        static {
            TRAINER_SPAWNER = REGISTRY.register(location("trainer_spawner"), TrainerSpawnerBlock::new);
            TRAINER_REPEL_ROD = REGISTRY.register(location("trainer_repel_rod"), TrainerRepelRodBlock::new);
        }
    }

    public class TicketTypes {
        public static final DeferredRegister<TicketType> REGISTRY = DeferredRegister.create(ModCommon.MOD_ID, Registries.TICKET_TYPE);
        public static final RegistrySupplier<TicketType> PERSISTENT_TRAINER = REGISTRY.register(
            location("persistent_trainer"), () -> TrainerSpawner.PERSISTENT_TRAINER_TICKET);
    }

    public class BlockEntityTypes {
        public static final DeferredRegister<BlockEntityType<?>> REGISTRY = DeferredRegister.create(ModCommon.MOD_ID, Registries.BLOCK_ENTITY_TYPE);
        public static final RegistrySupplier<BlockEntityType<TrainerSpawnerBlockEntity>> TRAINER_SPAWNER;
        public static final RegistrySupplier<BlockEntityType<TrainerRepelRodBlockEntity>> TRAINER_REPEL_ROD;

        static {
            TRAINER_SPAWNER = REGISTRY.register(location("trainer_spawner"), () -> new BlockEntityType<>(TrainerSpawnerBlockEntity::new, java.util.Set.of(Blocks.TRAINER_SPAWNER.get())));
            TRAINER_REPEL_ROD = REGISTRY.register(location("trainer_repel_rod"), () -> new BlockEntityType<>(TrainerRepelRodBlockEntity::new, java.util.Set.of(Blocks.TRAINER_REPEL_ROD.get())));
        }
    }
    
    public class LootItemConditions {
        public static final DeferredRegister<MapCodec<? extends LootItemCondition>> REGISTRY = DeferredRegister.create(ModCommon.MOD_ID, Registries.LOOT_CONDITION_TYPE);
        public static final RegistrySupplier<MapCodec<? extends LootItemCondition>> LEVEL_RANGE;
        public static final RegistrySupplier<MapCodec<? extends LootItemCondition>> DEFEAT_COUNT;

        static {
            LEVEL_RANGE = REGISTRY.register(location("level_range"), () -> LevelRangeCondition.CODEC);
            DEFEAT_COUNT = REGISTRY.register(location("defeat_count"), () -> DefeatCountCondition.CODEC);
        }
    }

    public class CriteriaTriggers {
        public static final DeferredRegister<CriterionTrigger<?>> REGISTRY = DeferredRegister.create(ModCommon.MOD_ID, Registries.TRIGGER_TYPE);
        public static final RegistrySupplier<CustomCriterionTrigger> CUSTOM;
        public static final RegistrySupplier<DefeatCountTrigger> DEFEAT_COUNT;

        static {
            CUSTOM = REGISTRY.register(location("custom"), CustomCriterionTrigger::new);
            DEFEAT_COUNT = REGISTRY.register(location("defeat_count"), DefeatCountTrigger::new);
        }
    }

    public class CreativeTabs {
        public static final DeferredRegister<CreativeModeTab> REGISTRY = DeferredRegister.create(ModCommon.MOD_ID, Registries.CREATIVE_MODE_TAB);
        public static final RegistrySupplier<CreativeModeTab> CREATIVE_TAB;

        static {
            CREATIVE_TAB = REGISTRY.register(location("creative_tab"), () -> CreativeTabRegistry.create(builder -> builder
                .icon(() -> Items.TRAINER_CARD.get().getDefaultInstance())
                .title(Component.translatable("itemGroup." + ModCommon.MOD_ID))
                .displayItems((context, entries) ->{
                    entries.accept(Items.TRAINER_CARD.get().getDefaultInstance());
                    entries.accept(Items.TRAINER_SPAWNER.get().getDefaultInstance());
                    entries.accept(Items.TRAINER_REPEL_ROD.get().getDefaultInstance());
                }).build()));
        }
    }

    public static void init() {
        ModRegistries.init(false);
    }

    public static void init(boolean skipArgumentType) {
        if(!ModRegistries.initialized) {
            if(!skipArgumentType) {
                ArgumentTypes.REGISTRY.register();
            }

            TicketTypes.REGISTRY.register();
            Entities.REGISTRY.register();
            Blocks.REGISTRY.register();
            Items.REGISTRY.register();
            BlockEntityTypes.REGISTRY.register();
            LootItemConditions.REGISTRY.register();
            CriteriaTriggers.REGISTRY.register();
            CreativeTabs.REGISTRY.register();
            EntityAttributeRegistry.register(Entities.TRAINER, TrainerMob::createAttributes);
            EntityAttributeRegistry.register(Entities.TRAINER_ASSOCIATION, TrainerAssociation::createAttributes);
            ModRegistries.initialized = true;
        }
    }

    private static Item.Properties itemProperties(String key) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, location(key)));
    }

    public static Identifier location(String key) {
        return Identifier.fromNamespaceAndPath(ModCommon.MOD_ID, key);
    }

    private static boolean initialized;
    private ModRegistries() {}
}

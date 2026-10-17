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
package com.gitlab.srcmc.rctmod.network;

import java.io.ByteArrayOutputStream;

import com.gitlab.srcmc.rctmod.ModCommon;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.resources.Identifier;

public class BatchedPayload {
    public static final int DEFAULT_BATCH_SIZE = (int)Math.pow(2, 18);
    public static final int MAX_BATCHES = 1024;
    public static final int MAX_PAYLOAD_BYTES = 64 * 1024 * 1024;

    public final StreamCodec<RegistryFriendlyByteBuf, Payload> CODEC = StreamCodec.of(
        (b, v) -> {
            b.writeInt(v.remainingBatches());
            b.writeByteArray(v.bytes());
        },
        b -> {
            var i = b.readInt();
            if(i < 0 || i >= MAX_BATCHES) throw new IllegalArgumentException("Invalid remaining batch count: " + i);
            var a = b.readByteArray(DEFAULT_BATCH_SIZE);
            if(a.length > DEFAULT_BATCH_SIZE) throw new IllegalArgumentException("Payload batch too large: " + a.length);
            return new Payload(a, i);
        }
    );

    public class Payload implements CustomPacketPayload {
        private byte[] bytes;
        private int remainingBatches;

        Payload(byte[] bytes, int remainingBatches) {
            this.bytes = bytes;
            this.remainingBatches = remainingBatches;
        }

        public byte[] bytes() {
            return this.bytes;
        }

        public int remainingBatches() {
            return this.remainingBatches;
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public final Type<Payload> TYPE;

    BatchedPayload(Type<Payload> type) {
        TYPE = type;
    }

    public Payload payload(byte[] bytes) {
        return payload(bytes, 0);
    }

    public Payload payload(byte[] bytes, int remainingBatches) {
        if(bytes.length > DEFAULT_BATCH_SIZE || remainingBatches < 0 || remainingBatches >= MAX_BATCHES) {
            throw new IllegalArgumentException("Invalid payload chunk");
        }
        return new Payload(bytes, remainingBatches);
    }

    public Payload[] payloads(byte[] bytes) {
        return this.payloads(bytes, DEFAULT_BATCH_SIZE);
    }

    public Payload[] payloads(byte[] bytes, int batchSize) {
        if(batchSize < 1 || batchSize > DEFAULT_BATCH_SIZE) throw new IllegalArgumentException("Invalid batch size: " + batchSize);
        if(bytes.length > MAX_PAYLOAD_BYTES) throw new IllegalArgumentException("Payload too large: " + bytes.length);
        int count = Math.max(1, (bytes.length + batchSize - 1) / batchSize);
        if(count > MAX_BATCHES) throw new IllegalArgumentException("Too many payload batches: " + count);
        var pls = new Payload[count];
        for(int i = 0; i < count; i++) {
            int from = i * batchSize;
            int to = Math.min(bytes.length, from + batchSize);
            pls[i] = new Payload(java.util.Arrays.copyOfRange(bytes, from, to), count - i - 1);
        }
        return pls;
    }

    public static byte[] combine(Payload[] payloads) {
        if(payloads == null || payloads.length == 0 || payloads.length > MAX_BATCHES) {
            throw new IllegalArgumentException("Invalid batch count");
        }
        var out = new ByteArrayOutputStream();
        for(int i = 0; i < payloads.length; i++) {
            var payload = payloads[i];
            if(payload == null || payload.remainingBatches() != payloads.length - i - 1) {
                throw new IllegalArgumentException("Payload batches are incomplete or out of order");
            }
            byte[] chunk = payload.bytes();
            if(chunk.length > DEFAULT_BATCH_SIZE || out.size() + chunk.length > MAX_PAYLOAD_BYTES) {
                throw new IllegalArgumentException("Payload exceeds size limits");
            }
            out.writeBytes(chunk);
        }
        return out.toByteArray();
    }

    public static BatchedPayload create(String id) {
        return new BatchedPayload(new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(ModCommon.MOD_ID, id)));
    }
}

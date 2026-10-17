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
package com.gitlab.srcmc.rctmod.network.utils;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public record FileData(String filename, byte[] data) {
    private static final int VERSION = 1;
    private static final int MAX_FILENAME_BYTES = 4096;
    private static final int MAX_FILE_BYTES = 64 * 1024 * 1024;

    public byte[] encode() {
        byte[] name = filename.getBytes(StandardCharsets.UTF_8);
        if(name.length > MAX_FILENAME_BYTES || data.length > MAX_FILE_BYTES) throw new IllegalArgumentException("File download exceeds protocol limits");
        try {
            var bytes = new ByteArrayOutputStream();
            var out = new DataOutputStream(bytes);
            out.writeInt(VERSION);
            out.writeInt(name.length);
            out.write(name);
            out.writeInt(data.length);
            out.write(data);
            return bytes.toByteArray();
        } catch(IOException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public static FileData decode(byte[] bytes) {
        try {
            var in = new DataInputStream(new ByteArrayInputStream(bytes));
            if(in.readInt() != VERSION) throw new IllegalArgumentException("Unsupported file download protocol version");
            int nameLength = in.readInt();
            if(nameLength < 1 || nameLength > MAX_FILENAME_BYTES || nameLength > in.available()) throw new IllegalArgumentException("Invalid file name length");
            String filename = new String(in.readNBytes(nameLength), StandardCharsets.UTF_8);
            int dataLength = in.readInt();
            if(dataLength < 0 || dataLength > MAX_FILE_BYTES || dataLength != in.available()) throw new IllegalArgumentException("Invalid file data length");
            byte[] data = in.readNBytes(dataLength);
            if(in.available() != 0) throw new IllegalArgumentException("Unexpected trailing file data");
            return new FileData(filename, data);
        } catch(IOException e) {
            throw new IllegalArgumentException("Truncated file download payload", e);
        }
    }
}

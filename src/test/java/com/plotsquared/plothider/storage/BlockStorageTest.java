/*
 * PlotHider, an addon to hide plots for the PlotSquared plugin for Minecraft.
 * Copyright (C) IntellectualSites <https://intellectualsites.com>
 * Copyright (C) IntellectualSites team and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.plotsquared.plothider.storage;

import com.plotsquared.plothider.storage.palette.PalettedContainerType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BlockStorageTest {

    private static final ChunkSectionFormat V1_21_11 = new ChunkSectionFormat(PalettedContainerType.NOISE_BIOMES, false, (byte) 15);
    private static final ChunkSectionFormat V26_1 = new ChunkSectionFormat(PalettedContainerType.NOISE_BIOMES, true, (byte) 15);
    private static final ChunkSectionFormat V26_4 = new ChunkSectionFormat(PalettedContainerType.BLOCK_BIOMES, true, (byte) 16);

    /**
     * Serializes a section where the block at index i has the state {@code firstState + i % states}.
     */
    private static byte[] section(ChunkSectionFormat format, int firstState, int states, int blockBits, int biomeBits) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BlockStorage.writeShort(out, (short) 4096);
        if (format.hasFluidCount()) {
            BlockStorage.writeShort(out, (short) 7);
        }
        container(out, 4096, firstState, states, blockBits, 8);
        PalettedContainerType type = format.biomeType();
        container(out, type.getSize(), 40, biomeBits == 0 ? 1 : 2, biomeBits, type.getMaxPaletteBits());
        return out.toByteArray();
    }

    private static void container(
            ByteArrayOutputStream out, int size, int first, int states, int bits, int maxPaletteBits
    ) {
        out.write(bits);
        if (bits == 0) {
            BlockStorage.writeVarInt(out, first);
        } else if (bits <= maxPaletteBits) {
            BlockStorage.writeVarInt(out, states);
            for (int i = 0; i < states; i++) {
                BlockStorage.writeVarInt(out, first + i);
            }
        }
        int perLong = bits == 0 ? 1 : 64 / bits;
        long[] data = new long[bits == 0 ? 0 : (size + perLong - 1) / perLong];
        for (int i = 0; i < size && bits != 0; i++) {
            long value = (bits <= maxPaletteBits ? 0 : first) + i % states;
            data[i / perLong] |= value << (i % perLong * bits);
        }
        BlockStorage.writeLongs(out, data);
    }

    private static byte[] write(BlockStorage storage) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        storage.write(out);
        return out.toByteArray();
    }

    @ParameterizedTest
    @CsvSource({
            "1, 0, 0", "16, 4, 1", "32, 5, 2", "256, 8, 3", "300, 15, 7", "300, 15, 9"
    })
    void hidesColumnInEveryFormat(int states, int blockBits, int biomeBits) throws IOException {
        for (ChunkSectionFormat format : new ChunkSectionFormat[]{V1_21_11, V26_1, V26_4}) {
            byte[] bytes = section(format, 20000, states, blockBits, biomeBits);
            ByteArrayInputStream in = new ByteArrayInputStream(bytes);
            BlockStorage storage = BlockStorage.read(in, format);
            assertEquals(0, in.available());
            assertArrayEquals(bytes, write(storage));

            for (int y = 0; y < 16; y++) {
                storage.setBlock(3, y, 5, 0);
            }

            in = new ByteArrayInputStream(write(storage));
            BlockStorage hidden = BlockStorage.read(in, format);
            assertEquals(0, in.available());
            for (int i = 0; i < 4096; i++) {
                int x = i & 15, z = i >> 4 & 15, y = i >> 8;
                assertEquals(x == 3 && z == 5 ? 0 : 20000 + i % states, hidden.getBlock(x, y, z));
            }
        }
    }

    @Test
    void singleValuedSectionGrowsToFourBits() throws IOException {
        BlockStorage storage = BlockStorage.read(new ByteArrayInputStream(section(V1_21_11, 1, 1, 0, 0)), V1_21_11);
        storage.setBlock(0, 0, 0, 0);
        assertEquals(4, write(storage)[2]);
    }

    @Test
    void truncatedDataIsRejected() {
        byte[] bytes = section(V1_21_11, 1, 16, 4, 0);
        assertThrows(EOFException.class, () -> BlockStorage.read(new ByteArrayInputStream(bytes, 0, 1000), V1_21_11));
    }
}

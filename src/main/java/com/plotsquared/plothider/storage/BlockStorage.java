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

import com.plotsquared.plothider.storage.palette.PalettedContainer;
import com.plotsquared.plothider.storage.palette.PalettedContainerType;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class BlockStorage {
    private final ChunkSectionFormat format;
    private final FlexibleStorage storage;
    private short blockCount;
    private short fluidCount;

    private BlockStorage(ChunkSectionFormat format) {
        this.format = format;
        this.storage = new FlexibleStorage();
    }

    /**
     * Reads a single chunk section.
     */
    public static BlockStorage read(ByteArrayInputStream buffer, ChunkSectionFormat format) throws IOException {
        BlockStorage section = new BlockStorage(format);
        section.blockCount = readShort(buffer);
        if (format.hasFluidCount()) {
            section.fluidCount = readShort(buffer);
        }
        section.storage.setBlocksPalletedContainer(readContainer(buffer, PalettedContainerType.BLOCKS));
        section.storage.setBiomesPalletedContainer(readContainer(buffer, format.biomeType()));
        return section;
    }

    public void write(ByteArrayOutputStream out) {
        writeShort(out, this.blockCount);
        if (format.hasFluidCount()) {
            // Not adjusted when removing blocks: the client only uses it to skip sections without any fluid.
            writeShort(out, this.fluidCount);
        }
        storage.write(out);
    }

    private static PalettedContainer readContainer(ByteArrayInputStream buffer, PalettedContainerType type) throws IOException {
        byte bitsPerEntry = (byte) readByte(buffer);
        if (bitsPerEntry < 0 || bitsPerEntry > Integer.SIZE) {
            throw new IOException("Invalid bits per entry: " + bitsPerEntry);
        }

        List<Integer> states = new ArrayList<>();
        if (bitsPerEntry == 0) {
            // Single-valued, the palette has no length.
            states.add(readVarInt(buffer));
        } else if (bitsPerEntry <= type.getMaxPaletteBits()) {
            int paletteLength = readVarInt(buffer);
            for (int i = 0; i < paletteLength; i++) {
                states.add(readVarInt(buffer));
            }
        }

        // The length is not sent and has to be derived.
        int dataLength = PalettedContainer.getDataLength(type.getSize(), bitsPerEntry);
        return PalettedContainer.build(type, bitsPerEntry, states, readLongs(buffer, dataLength));
    }

    public int getBlock(int x, int y, int z) {
        return getState(this.storage.getBlocksPalletedContainer(), index(x, y, z));
    }

    private static int getState(PalettedContainer container, int index) {
        int id = container.get(index);
        if (!container.hasPalette()) {
            return id;
        }
        return id < container.getStates().size() ? container.getStates().get(id) : PalettedContainer.AIR;
    }

    public void setBlock(int x, int y, int z, int state) {
        PalettedContainer container = this.storage.getBlocksPalletedContainer();
        int id = state;
        if (container.hasPalette()) {
            id = container.getStates().indexOf(state);
            if (id == -1) {
                if (container.getStates().size() >= 1 << container.getBitsPerEntry()) {
                    container = grow(container);
                    this.storage.setBlocksPalletedContainer(container);
                }
                id = state;
                if (container.hasPalette()) {
                    id = container.getStates().size();
                    container.getStates().add(state);
                }
            }
        }

        container.set(index(x, y, z), id);

        if (state == PalettedContainer.AIR)
            blockCount--;
    }

    /**
     * Copies the blocks to a container with space for at least one more state.
     */
    private PalettedContainer grow(PalettedContainer old) {
        PalettedContainerType type = PalettedContainerType.BLOCKS;
        byte bits = (byte) Math.max(old.getBitsPerEntry() + 1, type.getMinPaletteBits());
        boolean palette = bits <= type.getMaxPaletteBits();
        if (!palette) {
            bits = format.globalBlockBits();
        }

        PalettedContainer grown = PalettedContainer.build(
                type,
                bits,
                palette ? new ArrayList<>(old.getStates()) : new ArrayList<>(),
                new long[PalettedContainer.getDataLength(type.getSize(), bits)]
        );
        for (int index = 0; index < type.getSize(); index++) {
            grown.set(index, palette ? old.get(index) : getState(old, index));
        }
        return grown;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o)
            return true;
        if (!(o instanceof BlockStorage that))
            return false;
        return blockCount == that.blockCount && fluidCount == that.fluidCount && format.equals(that.format)
                && storage.equals(that.storage);
    }

    @Override
    public int hashCode() {
        return Objects.hash(format, blockCount, fluidCount, storage);
    }

    private static int index(int x, int y, int z) {
        return y << 8 | z << 4 | (x);
    }

    private static int readByte(InputStream stream) throws IOException {
        int value = stream.read();
        if (value == -1) {
            throw new EOFException("Unexpected end of chunk data");
        }
        return value;
    }

    private static short readShort(InputStream stream) throws IOException {
        return (short) (readByte(stream) << 8 | readByte(stream));
    }

    private static int readVarInt(InputStream stream) throws IOException {
        int i = 0;
        int j = 0;

        byte b0;
        do {
            b0 = (byte) readByte(stream);
            i |= (b0 & 127) << j++ * 7;
            if (j > 5) {
                throw new RuntimeException("VarInt too big");
            }
        } while ((b0 & 128) == 128);

        return i;
    }

    private static long[] readLongs(ByteArrayInputStream buffer, int length) throws IOException {
        if (length < 0 || length > buffer.available() / Long.BYTES) {
            throw new EOFException("Chunk data is too short to contain " + length + " longs");
        }

        long[] l = new long[length];
        ByteBuffer.wrap(buffer.readNBytes(length * Long.BYTES)).asLongBuffer().get(l);
        return l;
    }

    public static void writeShort(ByteArrayOutputStream out, short s) {
        out.write((s >> 8) & 0xFF);
        out.write(s & 0xFF);
    }

    public static void writeVarInt(ByteArrayOutputStream out, int i) {
        while ((i & ~0x7F) != 0) {
            out.write((i & 0x7F) | 0x80);
            i >>>= 7;
        }

        out.write(i);
    }

    public static void writeLongs(ByteArrayOutputStream out, long[] l) {
        for (long value : l) {
            writeLong(out, value);
        }
    }

    public static void writeLong(ByteArrayOutputStream out, long l) {
        out.write((byte) (l >>> 56));
        out.write((byte) (l >>> 48));
        out.write((byte) (l >>> 40));
        out.write((byte) (l >>> 32));
        out.write((byte) (l >>> 24));
        out.write((byte) (l >>> 16));
        out.write((byte) (l >>> 8));
        out.write((byte) (l));
    }
}

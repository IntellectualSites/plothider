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
package com.plotsquared.plothider.storage.palette;

public enum PalettedContainerType {

    BLOCKS(16 * 16 * 16, 4, 8),
    /**
     * Biomes in a resolution of 4x4x4 blocks.
     */
    NOISE_BIOMES(4 * 4 * 4, 1, 3),
    /**
     * Biomes stored for each individual block (26.4+).
     */
    BLOCK_BIOMES(16 * 16 * 16, 1, 8);

    private final int size;
    private final int minPaletteBits;
    private final int maxPaletteBits;

    PalettedContainerType(int size, int minPaletteBits, int maxPaletteBits) {
        this.size = size;
        this.minPaletteBits = minPaletteBits;
        this.maxPaletteBits = maxPaletteBits;
    }

    /**
     * Amount of entries in a chunk section.
     */
    public int getSize() {
        return size;
    }

    /**
     * Lowest amount of bits per entry the client accepts for a palette with more than one value.
     */
    public int getMinPaletteBits() {
        return minPaletteBits;
    }

    /**
     * Highest amount of bits per entry for which a palette is used. Above that, entries are global ids.
     */
    public int getMaxPaletteBits() {
        return maxPaletteBits;
    }

}

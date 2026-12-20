package dev.insanepacket.core;

import java.util.List;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;

/**
 * Main-thread snapshot of one chunk. Paletted containers are deep-copied on
 * the client thread so the serializer can read them from a worker thread.
 */
public final class ChunkSnapshot {

    public final String dimension;
    public final int chunkX;
    public final int chunkZ;
    public final List<Section> sections;
    public final List<BlockEntity> blockEntities;

    public ChunkSnapshot(String dimension, int chunkX, int chunkZ,
                         List<Section> sections, List<BlockEntity> blockEntities) {
        this.dimension = dimension;
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.sections = sections;
        this.blockEntities = blockEntities;
    }

    public static final class Section {
        public final int sectionY;
        public final int baseY;
        public final PalettedContainer<BlockState> states;

        public Section(int sectionY, int baseY, PalettedContainer<BlockState> states) {
            this.sectionY = sectionY;
            this.baseY = baseY;
            this.states = states;
        }
    }
}

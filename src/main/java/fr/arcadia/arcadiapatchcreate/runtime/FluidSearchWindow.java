package fr.arcadia.arcadiapatchcreate.runtime;

import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import org.jetbrains.annotations.Nullable;

/**
 * Answers what a hose pulley search asks of each position - is it loaded, which fluid is there -
 * with one chunk lookup per chunk instead of two per position.
 *
 * <p>An instance lives for a single search call. Nothing loads or unloads a chunk during that
 * call, with one exception: reading a position whose chunk is still on its way in makes the server
 * wait for it, and waiting runs pending chunk work. Such a read goes through the level, as Create's
 * own does, and the window then forgets what it knew.
 */
public final class FluidSearchWindow {

    /** Four by four chunks, enough for a body 64 blocks wide to never share a slot. */
    private static final int SLOTS = 16;

    private final ServerLevel level;
    private final ServerChunkCache chunkSource;
    @Nullable
    private final FluidValidationRecord record;

    private final boolean[] known = new boolean[SLOTS];
    private final long[] chunkPositions = new long[SLOTS];
    private final boolean[] loaded = new boolean[SLOTS];
    private final LevelChunk[] chunks = new LevelChunk[SLOTS];

    public FluidSearchWindow(ServerLevel level, @Nullable FluidValidationRecord record) {
        this.level = level;
        this.chunkSource = level.getChunkSource();
        this.record = record;
        if (record != null) {
            record.searchRan();
        }
    }

    /** Same answer as {@code Level.isLoaded(pos)}. */
    public boolean isLoaded(BlockPos pos) {
        if (!level.isOutsideBuildHeight(pos)) {
            int slot = slot(pos);
            if (loaded[slot]) {
                if (record != null) {
                    LevelChunk chunk = chunks[slot];
                    if (chunk == null) {
                        record.discard();
                    } else {
                        record.read(chunk, level.getSectionIndex(pos.getY()));
                    }
                }
                return true;
            }
        }
        if (record != null) {
            record.discard();
        }
        return false;
    }

    /** Same answer as {@code Level.getFluidState(pos)}, for a position that {@link #isLoaded} accepted. */
    public FluidState getFluidState(BlockPos pos) {
        LevelChunk chunk = chunks[slot(pos)];
        if (chunk != null) {
            return chunk.getFluidState(pos);
        }
        FluidState fluidState = level.getFluidState(pos);
        Arrays.fill(known, false);
        return fluidState;
    }

    private int slot(BlockPos pos) {
        int chunkX = pos.getX() >> 4;
        int chunkZ = pos.getZ() >> 4;
        int slot = (chunkX & 3) << 2 | (chunkZ & 3);
        long chunkPos = ChunkPos.asLong(chunkX, chunkZ);
        if (!known[slot] || chunkPositions[slot] != chunkPos) {
            known[slot] = true;
            chunkPositions[slot] = chunkPos;
            loaded[slot] = chunkSource.hasChunk(chunkX, chunkZ);
            chunks[slot] = loaded[slot] ? chunkSource.getChunkNow(chunkX, chunkZ) : null;
        }
        return slot;
    }
}

package fr.arcadia.arcadiapatchcreate.runtime;

import fr.arcadia.arcadiapatchcreate.bridge.FluidChangeCounter;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.Fluid;
import org.jetbrains.annotations.Nullable;

/**
 * What one check of an over-threshold fluid body read from the world, and how many ticks it took.
 *
 * <p>A hose pulley search asks two things of a position: is it loaded, and which fluid is there.
 * While every chunk section it looked at is still the same loaded object and none of them saw a
 * fluid change, searching again would walk the same blocks and reach the same verdict after the
 * same number of ticks. The pulley can then wait those ticks out instead of walking ten thousand
 * blocks to learn what it already knows.
 */
public final class FluidValidationRecord {

    /** A body spread over more sections than this is searched every time. */
    private static final int MAX_SECTIONS = 128;

    private final BlockPos root;
    @Nullable
    private final Fluid fluid;
    private final int maxBlocks;
    private final int maxRange;

    private final List<WeakReference<LevelChunkSection>> sections = new ArrayList<>();
    private final LongArrayList chunks = new LongArrayList();
    private final IntArrayList sectionIndexes = new IntArrayList();
    private final IntArrayList fluidChanges = new IntArrayList();

    // Only while recording, so that a finished record holds no chunk in memory.
    @Nullable
    private ReferenceOpenHashSet<LevelChunkSection> seen = new ReferenceOpenHashSet<>();
    @Nullable
    private LevelChunkSection lastSeen;

    private boolean discarded;
    private int ticks;
    private int searches;

    public FluidValidationRecord(BlockPos root, @Nullable Fluid fluid, int maxBlocks, int maxRange) {
        this.root = root;
        this.fluid = fluid;
        this.maxBlocks = maxBlocks;
        this.maxRange = maxRange;
    }

    public BlockPos root() {
        return root;
    }

    public int ticks() {
        return ticks;
    }

    public void tick() {
        ticks++;
    }

    void searchRan() {
        searches++;
    }

    void read(LevelChunk chunk, int sectionIndex) {
        LevelChunkSection section = chunk.getSection(sectionIndex);
        if (section == lastSeen || discarded) {
            return;
        }
        lastSeen = section;
        if (!seen.add(section)) {
            return;
        }
        if (sections.size() == MAX_SECTIONS || !(section instanceof FluidChangeCounter counter)) {
            discard();
            return;
        }
        sections.add(new WeakReference<>(section));
        chunks.add(chunk.getPos().toLong());
        sectionIndexes.add(sectionIndex);
        fluidChanges.add(counter.arcadiaPatchCreate$fluidChanges());
    }

    /** The search met something that cannot be told from the sections alone, such as an unloaded chunk. */
    void discard() {
        discarded = true;
    }

    /** True when every tick of the check went through a search that reported its reads here. */
    public boolean isComplete() {
        return !discarded && searches == ticks;
    }

    public FluidValidationRecord sealed() {
        seen = null;
        lastSeen = null;
        return this;
    }

    public boolean covers(BlockPos root, @Nullable Fluid fluid, int maxBlocks, int maxRange) {
        return this.root.equals(root) && this.fluid == fluid && this.maxBlocks == maxBlocks
            && this.maxRange == maxRange;
    }

    public boolean isUnchanged(ServerLevel level) {
        ServerChunkCache chunkSource = level.getChunkSource();
        long checkedChunk = ChunkPos.INVALID_CHUNK_POS;
        LevelChunk chunk = null;
        for (int i = 0; i < sections.size(); i++) {
            LevelChunkSection section = sections.get(i).get();
            if (section == null) {
                return false;
            }
            long chunkPos = chunks.getLong(i);
            if (chunkPos != checkedChunk) {
                int chunkX = ChunkPos.getX(chunkPos);
                int chunkZ = ChunkPos.getZ(chunkPos);
                if (!chunkSource.hasChunk(chunkX, chunkZ)) {
                    return false;
                }
                chunk = chunkSource.getChunkNow(chunkX, chunkZ);
                checkedChunk = chunkPos;
            }
            if (chunk == null || chunk.getSection(sectionIndexes.getInt(i)) != section) {
                return false;
            }
            if (((FluidChangeCounter) section).arcadiaPatchCreate$fluidChanges() != fluidChanges.getInt(i)) {
                return false;
            }
        }
        return true;
    }
}

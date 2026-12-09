package dev.featuresconcept.snapshot3x3;

import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.shorts.Short2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.fluid.Fluid;
import net.minecraft.fluid.FluidState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.structure.StructureStart;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.ChunkTickScheduler;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import net.minecraft.world.biome.source.BiomeArray;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.chunk.UpgradeData;
import net.minecraft.world.gen.GenerationStep;
import net.minecraft.world.gen.feature.StructureFeature;

public final class OverlayChunk extends ProtoChunk {
    public interface Region {
        boolean isStructureStep();
        void setStructureStep(boolean structureStep);
    }

    private final Chunk base;
    private final Region region;
    private final FeatureDelta delta = new FeatureDelta();
    private int maxSectionY;
    private boolean blockTicksTouched, fluidTicksTouched;

    public OverlayChunk(Chunk base, Region region) {
        super(base.getPos(), UpgradeData.NO_UPGRADE_DATA);
        this.base = base;
        this.region = region;
        this.maxSectionY = base.getHighestNonEmptySectionYOffset();
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        int y = pos.getY();
        if (World.isHeightInvalid(y)) return Blocks.VOID_AIR.getDefaultState();
        int v = delta.blocks.get(FeatureDelta.pack(pos.getX(), y, pos.getZ()));
        return v != -1 ? Block.getStateFromRawId(v & 0xFFFFFF) : base.getBlockState(pos);
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @Override
    public BlockState setBlockState(BlockPos pos, BlockState state, boolean moved) {
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        if (World.isHeightInvalid(y)) return Blocks.VOID_AIR.getDefaultState();
        short key = FeatureDelta.pack(x, y, z);
        int p = FeatureDelta.priority(state, region.isStructureStep());
        int prevVal = delta.blocks.get(key);
        int prio = prevVal == -1 ? p : Math.max(p, prevVal >>> 24);
        delta.blocks.put(key, FeatureDelta.packEntry(state, prio));
        if (!state.isAir() && (y & ~15) > maxSectionY) maxSectionY = y & ~15;
        for (Map.Entry<Heightmap.Type, Heightmap> e : getHeightmaps()) e.getValue().trackUpdate(x & 15, y, z & 15, state);
        return prevVal != -1 ? Block.getStateFromRawId(prevVal & 0xFFFFFF) : base.getBlockState(pos);
    }

    @Override public int getHighestNonEmptySectionYOffset() { return maxSectionY; }

    @Override
    public int sampleHeightmap(Heightmap.Type type, int x, int z) {
        return type == Heightmap.Type.OCEAN_FLOOR_WG || type == Heightmap.Type.WORLD_SURFACE_WG
                ? base.sampleHeightmap(type, x, z) : super.sampleHeightmap(type, x, z);
    }

    @Override public ChunkTickScheduler<Block> getBlockTickScheduler() { blockTicksTouched = true; return super.getBlockTickScheduler(); }
    @Override public ChunkTickScheduler<Fluid> getFluidTickScheduler() { fluidTicksTouched = true; return super.getFluidTickScheduler(); }

    @Override public ChunkStatus getStatus() { return base.getStatus(); }
    @Override public BiomeArray getBiomeArray() { return base.getBiomeArray(); }
    @Override public StructureStart<?> getStructureStart(StructureFeature<?> s) { return base.getStructureStart(s); }
    @Override public Map<StructureFeature<?>, StructureStart<?>> getStructureStarts() { return base.getStructureStarts(); }
    @Override public LongSet getStructureReferences(StructureFeature<?> s) { return base.getStructureReferences(s); }
    @Override public Map<StructureFeature<?>, LongSet> getStructureReferences() { return base.getStructureReferences(); }
    @Override public BitSet getCarvingMask(GenerationStep.Carver c) { return base instanceof ProtoChunk ? ((ProtoChunk) base).getCarvingMask(c) : null; }

    public FeatureDelta toDelta() {
        for (BlockPos p : getBlockEntityPositions()) {
            CompoundTag tag = getPackedBlockEntityTag(p);
            if (tag != null) {
                if (delta.blockEntities == null) delta.blockEntities = new Short2ObjectOpenHashMap<>();
                delta.blockEntities.put(FeatureDelta.pack(p.getX(), p.getY(), p.getZ()), tag);
            }
        }
        if (!getEntities().isEmpty()) delta.entities = new ArrayList<>(getEntities());
        if (blockTicksTouched) delta.blockTicks = FeatureDelta.nonEmpty(super.getBlockTickScheduler().toNbt());
        if (fluidTicksTouched) delta.fluidTicks = FeatureDelta.nonEmpty(super.getFluidTickScheduler().toNbt());
        delta.postProcessing = FeatureDelta.packSections(getPostProcessingLists());
        return delta.isEmpty() ? null : delta;
    }
}

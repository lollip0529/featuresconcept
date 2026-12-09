package dev.featuresconcept.snapshot3x3;

import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.shorts.Short2IntMap;
import it.unimi.dsi.fastutil.shorts.Short2IntOpenHashMap;
import it.unimi.dsi.fastutil.shorts.Short2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.shorts.ShortList;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.Material;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.nbt.ShortTag;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.ChunkTickScheduler;
import net.minecraft.world.Heightmap;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.ProtoChunk;

public final class FeatureDelta {
    public interface Holder {
        AtomicReferenceArray<FeatureDelta> deltas();
        void setDeltas(AtomicReferenceArray<FeatureDelta> deltas);
        default FeatureDelta takeDelta(int slot) {
            AtomicReferenceArray<FeatureDelta> d = deltas();
            return d == null ? null : d.getAndSet(slot, null);
        }
    }

    public static final int[] ORDER = {0, 1, 2, 3, 5, 6, 7, 8, 4};
    private static final EnumSet<Heightmap.Type> POST_CARVER = EnumSet.of(
            Heightmap.Type.MOTION_BLOCKING, Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,
            Heightmap.Type.OCEAN_FLOOR, Heightmap.Type.WORLD_SURFACE
    );

    public final Short2IntOpenHashMap blocks = new Short2IntOpenHashMap();
    public Short2ObjectOpenHashMap<CompoundTag> blockEntities;
    public List<CompoundTag> entities;
    public ListTag blockTicks, fluidTicks, postProcessing;

    public FeatureDelta() {
        blocks.defaultReturnValue(-1);
    }

    public static short pack(int x, int y, int z) {
        return (short) ((y << 8) | ((z & 15) << 4) | (x & 15));
    }

    public static int packEntry(BlockState state, int priority) {
        return (priority << 24) | Block.getRawIdFromState(state);
    }

    public static int priority(BlockState state, boolean structure) {
        if (structure) return 3;
        if (state.isAir()) return 0;
        Material m = state.getMaterial();
        return m == Material.LEAVES || m == Material.PLANT || m == Material.REPLACEABLE_PLANT
                || m == Material.SNOW_LAYER || state.isOf(Blocks.NETHER_WART_BLOCK) || state.isOf(Blocks.WARPED_WART_BLOCK)
                ? 1 : 2;
    }

    public boolean isEmpty() {
        return blocks.isEmpty() && (blockEntities == null || blockEntities.isEmpty())
                && (entities == null || entities.isEmpty())
                && blockTicks == null && fluidTicks == null && postProcessing == null;
    }

    public static void merge(ServerWorld world, ProtoChunk target, List<Chunk> surrounding) {
        if (surrounding.size() != 9) return;
        ChunkPos pos = target.getPos();
        int bx = pos.getStartX(), bz = pos.getStartZ();
        Short2IntOpenHashMap merged = new Short2IntOpenHashMap();
        merged.defaultReturnValue(-1);
        Short2ObjectOpenHashMap<CompoundTag> bes = null;

        for (int idx : ORDER) {
            FeatureDelta d = ((Holder) surrounding.get(idx)).takeDelta(8 - idx);
            if (d == null) continue;
            for (Short2IntMap.Entry e : d.blocks.short2IntEntrySet()) {
                short k = e.getShortKey();
                int v = e.getIntValue(), cur = merged.get(k);
                if (cur == -1 || (v >>> 24) >= (cur >>> 24)) {
                    merged.put(k, v);
                    CompoundTag be = d.blockEntities == null ? null : d.blockEntities.get(k);
                    if (be != null) {
                        if (bes == null) bes = new Short2ObjectOpenHashMap<>();
                        bes.put(k, be);
                    } else if (bes != null) {
                        bes.remove(k);
                    }
                }
            }
            if (d.entities != null) d.entities.forEach(target::addEntity);
            if (d.blockTicks != null) replayTicks(d.blockTicks, pos, target.getBlockTickScheduler());
            if (d.fluidTicks != null) replayTicks(d.fluidTicks, pos, target.getFluidTickScheduler());
            if (d.postProcessing != null) {
                for (int sy = 0; sy < d.postProcessing.size(); sy++) {
                    ListTag sec = d.postProcessing.getList(sy);
                    for (int j = 0; j < sec.size(); j++) target.markBlockForPostProcessing(sec.getShort(j), sy);
                }
            }
        }

        if (!merged.isEmpty()) {
            ChunkStatus prev = target.getStatus();
            target.setStatus(ChunkStatus.LIQUID_CARVERS);
            BlockPos.Mutable bp = new BlockPos.Mutable();
            for (Short2IntMap.Entry e : merged.short2IntEntrySet()) {
                int k = e.getShortKey() & 0xFFFF;
                bp.set(bx + (k & 15), k >>> 8, bz + ((k >>> 4) & 15));
                BlockState next = Block.getStateFromRawId(e.getIntValue() & 0xFFFFFF);
                BlockState old = target.setBlockState(bp, next, false);
                if (old != null && old != next) world.onBlockChanged(bp, old, next);
            }
            if (bes != null) bes.values().forEach(target::addPendingBlockEntityTag);
            target.setStatus(prev);
        }
        Heightmap.populateHeightmaps(target, POST_CARVER);
    }

    private static <T> void replayTicks(ListTag ticks, ChunkPos pos, ChunkTickScheduler<T> dst) {
        for (int sy = 0; sy < ticks.size(); sy++) {
            ListTag sec = ticks.getList(sy);
            for (int j = 0; j < sec.size(); j++) dst.schedule(ProtoChunk.joinBlockPos(sec.getShort(j), sy, pos), null, 0);
        }
    }

    public static ListTag packSections(ShortList[] lists) {
        boolean any = false;
        for (ShortList l : lists) if (l != null && !l.isEmpty()) { any = true; break; }
        if (!any) return null;
        ListTag out = new ListTag();
        for (ShortList l : lists) {
            ListTag sec = new ListTag();
            if (l != null) for (int i = 0; i < l.size(); i++) sec.add(ShortTag.of(l.getShort(i)));
            out.add(sec);
        }
        return out;
    }

    public static ListTag nonEmpty(ListTag tag) {
        for (int i = 0; i < tag.size(); i++) if (!tag.getList(i).isEmpty()) return tag;
        return null;
    }

    public CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();
        if (!blocks.isEmpty()) {
            ListTag pal = new ListTag();
            Object2IntOpenHashMap<BlockState> palIdx = new Object2IntOpenHashMap<>();
            palIdx.defaultReturnValue(-1);
            int[] data = new int[blocks.size() * 2];
            int n = 0;
            for (Short2IntMap.Entry e : blocks.short2IntEntrySet()) {
                int v = e.getIntValue();
                BlockState state = Block.getStateFromRawId(v & 0xFFFFFF);
                int idx = palIdx.getInt(state);
                if (idx < 0) {
                    idx = pal.size();
                    palIdx.put(state, idx);
                    pal.add(NbtHelper.fromBlockState(state));
                }
                data[n++] = (e.getShortKey() & 0xFFFF) | ((v >>> 24) << 16);
                data[n++] = idx;
            }
            tag.put("P", pal);
            tag.putIntArray("B", data);
        }
        if (blockEntities != null && !blockEntities.isEmpty()) {
            ListTag bes = new ListTag();
            bes.addAll(blockEntities.values());
            tag.put("BE", bes);
        }
        if (entities != null && !entities.isEmpty()) {
            ListTag ents = new ListTag();
            ents.addAll(entities);
            tag.put("E", ents);
        }
        if (blockTicks != null) tag.put("BT", blockTicks);
        if (fluidTicks != null) tag.put("FT", fluidTicks);
        if (postProcessing != null) tag.put("PP", postProcessing);
        return tag;
    }

    public static FeatureDelta fromTag(CompoundTag tag) {
        FeatureDelta d = new FeatureDelta();
        if (tag.contains("B", 11)) {
            ListTag palTag = tag.getList("P", 10);
            int[] pal = new int[palTag.size()];
            for (int i = 0; i < pal.length; i++) pal[i] = Block.getRawIdFromState(NbtHelper.toBlockState(palTag.getCompound(i)));
            int[] data = tag.getIntArray("B");
            for (int i = 0; i < data.length; i += 2) {
                d.blocks.put((short) (data[i] & 0xFFFF), ((data[i] >>> 16) << 24) | pal[data[i + 1]]);
            }
        }
        if (tag.contains("BE", 9)) {
            ListTag bes = tag.getList("BE", 10);
            d.blockEntities = new Short2ObjectOpenHashMap<>(bes.size());
            for (int i = 0; i < bes.size(); i++) {
                CompoundTag be = bes.getCompound(i);
                d.blockEntities.put(pack(be.getInt("x"), be.getInt("y"), be.getInt("z")), be);
            }
        }
        if (tag.contains("E", 9)) {
            ListTag ents = tag.getList("E", 10);
            d.entities = new ArrayList<>(ents.size());
            for (int i = 0; i < ents.size(); i++) d.entities.add(ents.getCompound(i));
        }
        if (tag.contains("BT", 9)) d.blockTicks = tag.getList("BT", 9);
        if (tag.contains("FT", 9)) d.fluidTicks = tag.getList("FT", 9);
        if (tag.contains("PP", 9)) d.postProcessing = tag.getList("PP", 9);
        return d;
    }
}

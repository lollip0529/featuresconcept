package dev.featuresconcept.mixin.snapshot3x3;

import dev.featuresconcept.snapshot3x3.FeatureDelta;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.StructureManager;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.ChunkSerializer;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.poi.PointOfInterestStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkSerializer.class)
public abstract class ChunkSerializerMixin {
    @Unique private static final String KEY = "Tree3x3Deltas";

    @Inject(method = "serialize", at = @At("RETURN"))
    private static void saveDeltas(ServerWorld world, Chunk chunk, CallbackInfoReturnable<CompoundTag> cir) {
        if (!(chunk instanceof FeatureDelta.Holder)) return;
        AtomicReferenceArray<FeatureDelta> deltas = ((FeatureDelta.Holder) chunk).deltas();
        if (deltas == null) return;
        CompoundTag out = null;
        for (int i = 0; i < 9; i++) {
            FeatureDelta d = deltas.get(i);
            if (d != null && !d.isEmpty()) {
                if (out == null) out = new CompoundTag();
                out.put(Integer.toString(i), d.toTag());
            }
        }
        if (out != null) cir.getReturnValue().getCompound("Level").put(KEY, out);
    }

    @Inject(method = "deserialize", at = @At("RETURN"))
    private static void loadDeltas(ServerWorld world, StructureManager sm, PointOfInterestStorage poi, ChunkPos pos, CompoundTag tag, CallbackInfoReturnable<ProtoChunk> cir) {
        CompoundTag level = tag.getCompound("Level");
        if (!level.contains(KEY, 10)) return;
        CompoundTag in = level.getCompound(KEY);
        AtomicReferenceArray<FeatureDelta> deltas = new AtomicReferenceArray<>(9);
        for (int i = 0; i < 9; i++) {
            String k = Integer.toString(i);
            if (in.contains(k, 10)) deltas.set(i, FeatureDelta.fromTag(in.getCompound(k)));
        }
        ((FeatureDelta.Holder) cir.getReturnValue()).setDeltas(deltas);
    }
}

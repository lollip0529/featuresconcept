package dev.featuresconcept.mixin.snapshot3x3;

import dev.featuresconcept.snapshot3x3.FeatureDelta;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.world.chunk.ProtoChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ProtoChunk.class)
public abstract class ProtoChunkMixin implements FeatureDelta.Holder {
    @Unique private AtomicReferenceArray<FeatureDelta> pendingDeltas;

    @Override public AtomicReferenceArray<FeatureDelta> deltas() { return pendingDeltas; }
    @Override public void setDeltas(AtomicReferenceArray<FeatureDelta> d) { pendingDeltas = d; }
}

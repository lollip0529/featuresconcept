package dev.featuresconcept.mixin.snapshot3x3;

import dev.featuresconcept.snapshot3x3.FeatureDelta;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.world.chunk.ReadOnlyChunk;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ReadOnlyChunk.class)
public abstract class ReadOnlyChunkMixin implements FeatureDelta.Holder {
    @Shadow @Final private WorldChunk wrapped;

    @Override public AtomicReferenceArray<FeatureDelta> deltas() { return ((FeatureDelta.Holder) wrapped).deltas(); }
    @Override public void setDeltas(AtomicReferenceArray<FeatureDelta> d) { ((FeatureDelta.Holder) wrapped).setDeltas(d); }
}

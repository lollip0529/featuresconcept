package dev.featuresconcept.mixin.snapshot3x3;

import dev.featuresconcept.snapshot3x3.FeatureDelta;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldChunk.class)
public abstract class WorldChunkMixin implements FeatureDelta.Holder {
    @Unique private AtomicReferenceArray<FeatureDelta> pendingDeltas;

    @Inject(method = "<init>(Lnet/minecraft/world/World;Lnet/minecraft/world/chunk/ProtoChunk;)V", at = @At("TAIL"))
    private void copyDeltas(World world, ProtoChunk proto, CallbackInfo ci) {
        pendingDeltas = ((FeatureDelta.Holder) proto).deltas();
    }

    @Override public AtomicReferenceArray<FeatureDelta> deltas() { return pendingDeltas; }
    @Override public void setDeltas(AtomicReferenceArray<FeatureDelta> d) { pendingDeltas = d; }
}

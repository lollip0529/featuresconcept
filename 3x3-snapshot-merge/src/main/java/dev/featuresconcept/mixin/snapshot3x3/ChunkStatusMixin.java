package dev.featuresconcept.mixin.snapshot3x3;

import com.mojang.datafixers.util.Either;
import dev.featuresconcept.snapshot3x3.FeatureDelta;
import dev.featuresconcept.snapshot3x3.OverlayChunk;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.Function;
import net.minecraft.server.world.ChunkHolder;
import net.minecraft.server.world.ServerLightingProvider;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.StructureManager;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkStatus.class)
public abstract class ChunkStatusMixin {
    @Inject(method = "runGenerationTask", at = @At("HEAD"), cancellable = true)
    private void runIsolated(
            ServerWorld world, ChunkGenerator gen, StructureManager sm, ServerLightingProvider light,
            Function<Chunk, CompletableFuture<Either<Chunk, ChunkHolder.Unloaded>>> toFull,
            List<Chunk> chunks, CallbackInfoReturnable<CompletableFuture<Either<Chunk, ChunkHolder.Unloaded>>> cir
    ) {
        ChunkStatus self = (ChunkStatus) (Object) this;
        Chunk center = chunks.get(chunks.size() / 2);

        if (self == ChunkStatus.FEATURES) {
            ProtoChunk proto = (ProtoChunk) center;
            proto.setLightingProvider(light);
            if (!center.getStatus().isAtLeast(ChunkStatus.FEATURES)) {
                int w = MathHelper.floor(Math.sqrt(chunks.size())), mid = w / 2;
                List<Chunk> wrapped = new ArrayList<>(chunks);
                ChunkRegion region = new ChunkRegion(world, wrapped);
                OverlayChunk[] overlays = new OverlayChunk[9];
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int i = (mid + dx) + (mid + dz) * w;
                        OverlayChunk oc = new OverlayChunk(chunks.get(i), (OverlayChunk.Region) region);
                        wrapped.set(i, oc);
                        overlays[(dx + 1) + (dz + 1) * 3] = oc;
                    }
                }
                gen.generateFeatures(region, world.getStructureAccessor().method_29951(region));

                AtomicReferenceArray<FeatureDelta> deltas = new AtomicReferenceArray<>(9);
                boolean any = false;
                for (int i = 0; i < 9; i++) {
                    FeatureDelta d = overlays[i].toDelta();
                    if (d != null) {
                        deltas.set(i, d);
                        any = true;
                    }
                }
                if (any) ((FeatureDelta.Holder) proto).setDeltas(deltas);
                proto.setStatus(ChunkStatus.FEATURES);
            }
            cir.setReturnValue(CompletableFuture.completedFuture(Either.left(center)));
        } else if (self == ChunkStatus.LIGHT && !center.getStatus().isAtLeast(ChunkStatus.LIGHT) && center instanceof ProtoChunk) {
            FeatureDelta.merge(world, (ProtoChunk) center, chunks);
        }
    }
}

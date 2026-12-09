package dev.featuresconcept.mixin.snapshot3x3;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.world.ChunkHolder;
import net.minecraft.server.world.ThreadedAnvilChunkStorage;
import net.minecraft.util.thread.ThreadExecutor;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.ProtoChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ThreadedAnvilChunkStorage.class)
public abstract class ThreadedAnvilChunkStorageMixin {
    @Shadow private volatile Long2ObjectLinkedOpenHashMap<ChunkHolder> chunkHolders;
    @Shadow @Final private ThreadExecutor<Runnable> mainThreadExecutor;
    @Shadow private boolean save(Chunk chunk) { throw new AssertionError(); }

    @Inject(method = "save(Z)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/world/ThreadedAnvilChunkStorage;unloadChunks(Ljava/util/function/BooleanSupplier;)V"))
    private void saveProtoChunks(boolean flush, CallbackInfo ci) {
        for (ChunkHolder holder : chunkHolders.values()) {
            CompletableFuture<Chunk> f;
            do {
                f = holder.getFuture();
                mainThreadExecutor.runTasks(f::isDone);
            } while (f != holder.getFuture());
            Chunk chunk = f.join();
            if (chunk instanceof ProtoChunk && chunk.getStatus().isAtLeast(ChunkStatus.FEATURES)) save(chunk);
        }
    }
}

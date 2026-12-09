package dev.featuresconcept.mixin.wave3x3;

import com.mojang.datafixers.util.Either;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.world.ChunkHolder;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.server.world.ThreadedAnvilChunkStorage;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.thread.ThreadExecutor;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.ProtoChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ThreadedAnvilChunkStorage.class)
public abstract class ThreadedAnvilChunkStorageMixin {
    @Unique private static final ChunkTicketType<Long> ORDER = ChunkTicketType.create("feature_order", Long::compare);
    @Unique private static final int RADIUS = -ChunkStatus.getTargetGenerationRadius(ChunkStatus.FEATURES);
    @Unique private static final int LEVEL = 33 - RADIUS;
    @Unique private static final int[][][] WAITS = {
            {}, {{-1, 0}}, {{-1, 0}, {1, 0}},
            {{-1, 0}, {1, 1}}, {{1, -1}}, {{0, 1}},
            {{0, -1}}, {{1, -1}}, {{-1, -1}, {0, 1}}
    };

    @Shadow @Final private ServerWorld world;
    @Shadow @Final private ThreadExecutor<Runnable> mainThreadExecutor;
    @Shadow private volatile Long2ObjectLinkedOpenHashMap<ChunkHolder> chunkHolders;
    @Shadow protected abstract ChunkHolder getCurrentChunkHolder(long pos);
    @Shadow private boolean save(Chunk chunk) { throw new AssertionError(); }
    @Shadow private CompletableFuture<Either<Chunk, ChunkHolder.Unloaded>> generateChunk(ChunkHolder holder, ChunkStatus status) { throw new AssertionError(); }

    @Unique private long ticketId;
    @Unique private boolean ordered;

    @Inject(method = "generateChunk", at = @At("HEAD"), cancellable = true)
    private void orderFeatures(ChunkHolder holder, ChunkStatus status, CallbackInfoReturnable<CompletableFuture<Either<Chunk, ChunkHolder.Unloaded>>> cir) {
        if (status != ChunkStatus.FEATURES || ordered) return;
        ChunkPos pos = holder.getPos();
        int x = pos.x, z = pos.z;
        int[][] w = WAITS[Math.floorMod(x, 3) + 3 * Math.floorMod(z, 3)];
        if (w.length == 0) return;

        CompletableFuture<Either<Chunk, ChunkHolder.Unloaded>> a = await(x + w[0][0], z + w[0][1]);
        CompletableFuture<Either<Chunk, ChunkHolder.Unloaded>> b = w.length > 1 ? await(x + w[1][0], z + w[1][1]) : null;
        if (a == null && b == null) return;

        CompletableFuture<Either<Chunk, ChunkHolder.Unloaded>> deps =
                a == null ? b : b == null ? a : a.thenCombine(b, (l, r) -> l.left().isPresent() ? r : l);
        cir.setReturnValue(deps.thenComposeAsync(either -> {
            if (!either.left().isPresent() || !ChunkHolder.getTargetGenerationStatus(holder.getLevel()).isAtLeast(ChunkStatus.FEATURES)) {
                return ChunkHolder.UNLOADED_CHUNK_FUTURE;
            }
            ordered = true;
            try {
                return generateChunk(holder, ChunkStatus.FEATURES);
            } finally {
                ordered = false;
            }
        }, mainThreadExecutor));
    }

    @Unique
    private CompletableFuture<Either<Chunk, ChunkHolder.Unloaded>> await(int x, int z) {
        long key = ChunkPos.toLong(x, z);
        ChunkHolder cur = getCurrentChunkHolder(key);
        if (cur != null && cur.getFuture(ChunkStatus.FEATURES).getNow(ChunkHolder.UNLOADED_CHUNK).left().isPresent()) return null;
        ChunkPos pos = new ChunkPos(x, z);
        Long id = ++ticketId;
        world.getChunkManager().addTicket(ORDER, pos, RADIUS, id);
        ThreadedAnvilChunkStorage self = (ThreadedAnvilChunkStorage) (Object) this;
        CompletableFuture<Either<Chunk, ChunkHolder.Unloaded>> f = cur != null && cur.getLevel() <= LEVEL
                ? cur.createFuture(ChunkStatus.FEATURES, self)
                : CompletableFuture.completedFuture(null).thenComposeAsync(v -> {
                    ChunkHolder h = getCurrentChunkHolder(key);
                    return h == null ? ChunkHolder.UNLOADED_CHUNK_FUTURE : h.createFuture(ChunkStatus.FEATURES, self);
                }, mainThreadExecutor);
        f.whenCompleteAsync((r, t) -> world.getChunkManager().removeTicket(ORDER, pos, RADIUS, id), mainThreadExecutor);
        return f;
    }

    @Inject(method = "save(Z)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/world/ThreadedAnvilChunkStorage;unloadChunks(Ljava/util/function/BooleanSupplier;)V"))
    private void saveProtoChunks(boolean flush, CallbackInfo ci) {
        for (ChunkHolder holder : chunkHolders.values()) {
            CompletableFuture<Chunk> f;
            do {
                f = holder.getFuture();
                mainThreadExecutor.runTasks(f::isDone);
            } while (f != holder.getFuture());
            Chunk chunk = f.join();
            if (chunk instanceof ProtoChunk && chunk.getStatus().isAtLeast(ChunkStatus.LIQUID_CARVERS)) save(chunk);
        }
    }
}

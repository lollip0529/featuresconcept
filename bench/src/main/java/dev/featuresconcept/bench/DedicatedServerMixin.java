package dev.featuresconcept.bench;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import net.minecraft.block.Block;
import net.minecraft.server.dedicated.MinecraftDedicatedServer;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerChunkManager;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MinecraftDedicatedServer.class)
public abstract class DedicatedServerMixin {
    private static final int X0 = 20, Z0 = 0, N = 38, M = 3;
    private static final ChunkTicketType<ChunkPos> TICKET = ChunkTicketType.create("bench", Comparator.comparingLong(ChunkPos::toLong));

    @Inject(method = "setupServer", at = @At("RETURN"))
    private void runBench(CallbackInfoReturnable<Boolean> cir) {
        String mode = System.getProperty("bench.mode");
        if (mode == null) return;
        MinecraftDedicatedServer server = (MinecraftDedicatedServer) (Object) this;
        ServerWorld[] worlds = {server.getWorld(World.OVERWORLD), server.getWorld(World.NETHER)};
        try {
            if (mode.equals("perf")) {
                for (int i = 0; i < 4; i++) for (ServerWorld w : worlds) perf(w, 300 + i * 80, i);
            } else if (mode.equals("stream")) {
                for (ServerWorld w : worlds) stream(w, 200, 200, 32);
            } else if (mode.equals("half")) {
                for (ServerWorld w : worlds) half(w);
            } else {
                File out = new File(System.getProperty("bench.out", "out.bin"));
                try (DataOutputStream dos = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(out), 1 << 20))) {
                    for (ServerWorld w : worlds) dump(w, mode, dos);
                }
            }
            System.out.println("BENCH_DONE");
        } catch (Throwable t) {
            t.printStackTrace();
            Runtime.getRuntime().halt(2);
        }
        Runtime.getRuntime().halt(0);
    }

    private static List<Integer> order(String mode) {
        List<Integer> list = new ArrayList<>(N * N);
        for (int i = 0; i < N * N; i++) list.add(i);
        if (mode.equals("e2w")) Collections.reverse(list);
        if (mode.equals("rnd") || mode.equals("half")) Collections.shuffle(list, new Random(42));
        return list;
    }

    private static void waitBox(ServerChunkManager cm, ChunkPos pos, int r) {
        for (boolean done = false; !done; ) {
            if (!cm.executeQueuedTasks()) Thread.yield();
            done = true;
            for (int x = -r; x <= r && done; x++) {
                for (int z = -r; z <= r; z++) {
                    if (cm.getWorldChunk(pos.x + x, pos.z + z) == null) { done = false; break; }
                }
            }
        }
    }

    private static void perf(ServerWorld world, int c, int i) {
        ServerChunkManager cm = world.getChunkManager();
        ChunkPos pos = new ChunkPos(c, i * 3 - c);
        long t0 = System.nanoTime();
        cm.addTicket(TICKET, pos, 10, pos);
        waitBox(cm, pos, 10);
        System.out.println("BENCH_PERF " + world.getRegistryKey().getValue().getPath() + " ms=" + (System.nanoTime() - t0) / 1_000_000);
    }

    private static void stream(ServerWorld world, int sx, int sz, int steps) {
        ServerChunkManager cm = world.getChunkManager();
        ChunkPos prev = new ChunkPos(sx, sz);
        cm.addTicket(TICKET, prev, 10, prev);
        waitBox(cm, prev, 10);
        String dim = world.getRegistryKey().getValue().getPath();
        for (int step = 1; step <= steps; step++) {
            ChunkPos next = new ChunkPos(sx + step, sz);
            long t0 = System.nanoTime();
            cm.addTicket(TICKET, next, 10, next);
            cm.removeTicket(TICKET, prev, 10, prev);
            waitBox(cm, next, 10);
            System.out.println("BENCH_STREAM " + dim + " ms=" + (System.nanoTime() - t0) / 1_000_000);
            prev = next;
        }
    }

    private static void half(ServerWorld world) {
        ChunkStatus[] stages = {ChunkStatus.LIQUID_CARVERS, ChunkStatus.FEATURES, ChunkStatus.LIGHT, ChunkStatus.FULL};
        Random rng = new Random(7);
        for (int k : order("half")) {
            int r = rng.nextInt(40);
            world.getChunk(X0 + k / N, Z0 + k % N, stages[r < 3 ? r + 1 : 0], true);
        }
        world.save(null, true, false);
    }

    private static void dump(ServerWorld world, String mode, DataOutputStream out) throws Exception {
        for (int k : order(mode)) world.getChunk(X0 + k / N, Z0 + k % N, ChunkStatus.FULL, true);
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int cx = X0 + M; cx < X0 + N - M; cx++) {
            for (int cz = Z0 + M; cz < Z0 + N - M; cz++) {
                Chunk chunk = world.getChunk(cx, cz, ChunkStatus.FULL, true);
                for (int i = 0; i < 65536; i++) {
                    out.writeShort(Block.getRawIdFromState(chunk.getBlockState(pos.set(i & 15, i >> 8, (i >> 4) & 15))));
                }
            }
        }
    }
}

package dev.featuresconcept.mixin.snapshot3x3;

import dev.featuresconcept.snapshot3x3.OverlayChunk;
import java.util.List;
import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.chunk.Chunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ChunkRegion.class)
public abstract class ChunkRegionOverlayMixin implements OverlayChunk.Region {
    @Shadow @Final private List<Chunk> chunks;
    @Unique private boolean structureStep;

    @Override public boolean isStructureStep() { return structureStep; }
    @Override public void setStructureStep(boolean v) { structureStep = v; }

    @Redirect(method = "setBlockState", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/world/ServerWorld;onBlockChanged(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/BlockState;Lnet/minecraft/block/BlockState;)V"))
    private void deferPoi(ServerWorld world, BlockPos pos, BlockState oldState, BlockState newState) {
        if (!(chunks.get(chunks.size() / 2) instanceof OverlayChunk)) world.onBlockChanged(pos, oldState, newState);
    }
}

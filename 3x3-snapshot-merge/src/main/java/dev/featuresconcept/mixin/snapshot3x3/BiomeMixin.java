package dev.featuresconcept.mixin.snapshot3x3;

import dev.featuresconcept.snapshot3x3.OverlayChunk;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.gen.ChunkRandom;
import net.minecraft.world.gen.GenerationStep;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Biome.class)
public abstract class BiomeMixin {
    @Inject(method = "generateFeatureStep", at = @At("HEAD"))
    private void trackStructureStep(GenerationStep.Feature step, StructureAccessor acc, ChunkGenerator gen, ServerWorldAccess world, long seed, ChunkRandom rand, BlockPos pos, CallbackInfo ci) {
        if (world instanceof OverlayChunk.Region) {
            ((OverlayChunk.Region) world).setStructureStep(step == GenerationStep.Feature.UNDERGROUND_STRUCTURES || step == GenerationStep.Feature.SURFACE_STRUCTURES);
        }
    }
}

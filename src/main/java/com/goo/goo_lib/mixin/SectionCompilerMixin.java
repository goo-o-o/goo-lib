package com.goo.goo_lib.mixin;

import com.goo.goo_lib.client.shader.runtime.ShaderTargetRegistry;
import com.goo.goo_lib.client.shader.runtime.WorldBlockShaderCache;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.chunk.RenderChunkRegion;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.AddSectionGeometryEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

@Mixin(SectionCompiler.class)
public class SectionCompilerMixin {

    @Inject(
            method = "compile(Lnet/minecraft/core/SectionPos;Lnet/minecraft/client/renderer/chunk/RenderChunkRegion;Lcom/mojang/blaze3d/vertex/VertexSorting;Lnet/minecraft/client/renderer/SectionBufferBuilderPack;Ljava/util/List;)Lnet/minecraft/client/renderer/chunk/SectionCompiler$Results;",
            at = @At("RETURN")
    )
    private void trackShadedBlocksInSection(
            SectionPos sectionPos, RenderChunkRegion region, VertexSorting vertexSorting,
            SectionBufferBuilderPack sectionBufferBuilderPack,
            List<AddSectionGeometryEvent.AdditionalSectionRenderer> additionalRenderers,
            CallbackInfoReturnable<SectionCompiler.Results> cir
    ) {
        if (!ShaderTargetRegistry.hasAnyBlockRegistrations()) return;

        BlockPos origin = sectionPos.origin();
        List<BlockPos> shadedPositions = null;
        for (BlockPos pos : BlockPos.betweenClosed(origin, origin.offset(15, 15, 15))) {
            BlockState state = region.getBlockState(pos);
            if (ShaderTargetRegistry.hasBlockEffects(state)) {
                if (shadedPositions == null) shadedPositions = new ArrayList<>();
                shadedPositions.add(pos.immutable());
            }
        }
        WorldBlockShaderCache.updateSection(sectionPos, shadedPositions);
    }
}

package com.prtsnote.airdrop.client;

import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.renderer.v1.model.ForwardingBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.fabricmc.fabric.api.rendering.data.v1.RenderAttachedBlockView;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Supplier;

/** Keeps landed crates in normal chunk rendering, including ambient occlusion and block PBR. */
public final class AirdropCrateModel extends ForwardingBakedModel {
    private AirdropCrateModel(BakedModel original) {
        this.wrapped = original;
    }

    public static void wrap(ModelLoadingPlugin.Context context) {
        context.modifyModelAfterBake().register((model, ctx) -> {
            if (ctx.id() instanceof ModelResourceLocation mrl
                    && mrl.getNamespace().equals("airdrop_supply_drops")
                    && mrl.getPath().equals("airdrop_crate")
                    && (mrl.getVariant().equals("food=false") || mrl.getVariant().equals("food=true"))) {
                return new AirdropCrateModel(model);
            }
            return model;
        });
    }

    @Override
    public boolean isVanillaAdapter() {
        return false;
    }

    @Override
    public void emitBlockQuads(BlockAndTintGetter blockView, BlockState state, BlockPos pos,
                               Supplier<RandomSource> randomSupplier, RenderContext renderContext) {
        Object data = blockView instanceof RenderAttachedBlockView view
                ? view.getBlockEntityRenderAttachment(pos) : null;
        ResourceLocation id = data instanceof ResourceLocation loc ? loc : null;
        BakedModel target = id == null ? wrapped : AirdropAppearanceResources.INSTANCE.crate(id);
        target.emitBlockQuads(blockView, state, pos, randomSupplier, renderContext);
    }
}

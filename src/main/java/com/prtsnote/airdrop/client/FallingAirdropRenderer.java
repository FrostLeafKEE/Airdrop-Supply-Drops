package com.prtsnote.airdrop.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.prtsnote.airdrop.world.entity.FallingAirdrop;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;

public final class FallingAirdropRenderer extends EntityRenderer<FallingAirdrop> {
    private static final ResourceLocation IVORY = TexturedBox.texture("canopy_ivory"), RED = TexturedBox.texture("canopy_red");
    private final BlockRenderDispatcher blocks;
    private net.minecraft.client.resources.model.BakedModel lastCanopy;
    private boolean usableCanopy;
    public FallingAirdropRenderer(EntityRendererProvider.Context context) {
        super(context);
        blocks = context.getBlockRenderDispatcher();
        shadowRadius = 0.6F;
    }

    @Override
    public boolean shouldRender(FallingAirdrop entity, net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z) {
        var rig = AirdropAppearanceResources.INSTANCE.rig(entity.appearance());
        float scale = entity.entityPayload() == null ? 1 : entity.entityPayload().parachuteScale();
        return entity.shouldRender(x, y, z) && frustum.isVisible(entity.getBoundingBox()
                .inflate(Math.max(2, rig.openWidth() * scale * 1.6), (rig.openHeight() + rig.openWidth() * 2.1) * scale,
                        Math.max(2, rig.openWidth() * scale * 1.6)));
    }

    @Override
    public void render(FallingAirdrop entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        float age = entity.deploymentTicks() + partialTick;
        float opening = net.minecraft.util.Mth.clamp((age - 10) / 20F, 0, 1);
        opening *= opening * (3 - 2 * opening);
        pose.pushPose();
        // Keep the crate below the belly until the physical descent clears the airframe.
        if (entity.entityPayload() == null && age < 10) {
            float t = age / 10;
            pose.translate(0, -.98 * (1 - t * t * (3 - 2 * t)), 0);
        }
        // Swing the whole suspension as a unit. No changes to collision or the saved landing column.
        float phase = (entity.tickCount + partialTick) * .069F + (entity.getId() & 31);
        pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees((float) Math.sin(phase) * 3 * opening));
        pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees((float) Math.sin(phase * .73 + .5) * 4 * opening));
        if (entity.entityPayload() == null) {
            pose.pushPose();
            pose.translate(-0.5, 0, -0.5);
            renderCrate(entity.appearance(), pose, buffers, light);
            pose.popPose();
        } else renderEntityPayload(entity, partialTick, pose, buffers, light);
        if (age >= 9) renderParachute(entity.appearance(), opening, entity.tickCount + partialTick, pose, buffers, light, entity.entityPayload());
        pose.popPose();
        super.render(entity, yaw, partialTick, pose, buffers, light);
    }

    private void renderEntityPayload(FallingAirdrop cargo, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        var nativeEntity = cargo.payloadPreview();
        if (nativeEntity == null) return;
        // This object is never added to ClientLevel and never ticks: no engine, physics, seats or packets in flight.
        nativeEntity.setPos(cargo.getPosition(partialTick));
        nativeEntity.xo = nativeEntity.getX(); nativeEntity.yo = nativeEntity.getY(); nativeEntity.zo = nativeEntity.getZ();
        nativeEntity.xOld = nativeEntity.getX(); nativeEntity.yOld = nativeEntity.getY(); nativeEntity.zOld = nativeEntity.getZ();
        nativeEntity.tickCount = cargo.tickCount;
        var renderer = net.minecraft.client.Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(nativeEntity);
        pose.pushPose();
        renderer.render(nativeEntity, 0, partialTick, pose, buffers, light);
        pose.popPose();
    }

    /** Uses the current baked model after each resource reload; never caches stale atlas sprites. */
    public void renderCrate(ResourceLocation appearance, PoseStack pose, MultiBufferSource buffers, int light) {
        drawCrate(appearance, pose, buffers, light);
    }

    static void drawCrate(ResourceLocation appearance, PoseStack pose, MultiBufferSource buffers, int light) {
        var blocks = net.minecraft.client.Minecraft.getInstance().getBlockRenderer();
        var model = AirdropAppearanceResources.INSTANCE.crate(appearance);
        var type = net.minecraft.client.renderer.RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS);
        blocks.getModelRenderer().renderModel(pose.last(), buffers.getBuffer(type), null, model,
                1, 1, 1, light, OverlayTexture.NO_OVERLAY, net.minecraftforge.client.model.data.ModelData.EMPTY, type);
    }

    public void renderParachute(float opening, float age, PoseStack pose, MultiBufferSource buffers, int light) {
        renderParachute(com.prtsnote.airdrop.data.AirdropAppearance.MINERAL, opening, age, pose, buffers, light);
    }

    public void renderParachute(ResourceLocation appearance, float opening, float age, PoseStack pose, MultiBufferSource buffers, int light) {
        renderParachute(appearance, opening, age, pose, buffers, light, null);
    }

    private void renderParachute(ResourceLocation appearance, float opening, float age, PoseStack pose, MultiBufferSource buffers, int light,
                                 com.prtsnote.airdrop.data.EntityAirdropPayload payload) {
        var rig = AirdropAppearanceResources.INSTANCE.rig(appearance);
        float scale = payload == null ? 1 : payload.parachuteScale();
        float width = net.minecraft.util.Mth.lerp(opening, rig.closedWidth(), rig.openWidth()) * scale;
        float height = net.minecraft.util.Mth.lerp(opening, rig.closedHeight(), rig.openHeight()) * scale
                + (payload == null ? 0 : payload.height());
        float verticalScale = net.minecraft.util.Mth.lerp(opening, rig.closedVerticalScale(), 1);
        // Canopy and suspension anchors share the same small inflation overshoot.
        width *= 1 + .06F * opening * (float) Math.sin(Math.PI * opening);
        float sway = (float) Math.sin(age * 0.07) * 2 * opening;
        var manager = net.minecraft.client.Minecraft.getInstance().getModelManager();
        var canopy = manager.getModel(AirdropAppearanceResources.INSTANCE.canopy(appearance));
        if (canopy != lastCanopy) {
            lastCanopy = canopy;
            usableCanopy = ParachuteResources.isUsableCanopy(canopy);
        }
        pose.pushPose();
        pose.translate(0, height, 0);
        pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(sway));
        if (!usableCanopy) {
            // A broken resource pack must not turn the delivery's parachute invisible.
            for (int panel = 0; panel < 5; panel++) {
                float rise = (2 - Math.abs(panel - 2)) * 0.2F * opening;
                TexturedBox.draw(panel == 2 ? RED : IVORY, pose, buffers, light,
                        -width / 2 + panel * width / 5, 0, -width / 2, width / 5, 0.12F + rise, width);
            }
        } else {
            pose.scale(width, rig.openWidth() * scale * verticalScale, width);
            pose.translate(-0.5, 0, -0.5);
            var type = net.minecraft.client.renderer.RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS);
            blocks.getModelRenderer().renderModel(pose.last(), buffers.getBuffer(type), null, canopy,
                    1, 1, 1, light, OverlayTexture.NO_OVERLAY, net.minecraftforge.client.model.data.ModelData.EMPTY, type);
        }
        pose.popPose();
        var rotation = new org.joml.Quaternionf().rotationZ(sway * net.minecraft.util.Mth.DEG_TO_RAD);
        for (var cord : rig.cords()) {
            var anchor = cord.canopy();
            var target = new org.joml.Vector3f((anchor.x() / 16 - 0.5F) * width,
                    anchor.y() / 16 * rig.openWidth() * scale * verticalScale, (anchor.z() / 16 - 0.5F) * width);
            target.rotate(rotation).add(0, height, 0);
            var start = cord.crate();
            var attachment = payload == null ? null : payload.attachments().get((start.x() > 0 ? 2 : 0) + (start.z() > 0 ? 1 : 0));
            float startX = attachment == null ? start.x() : (float) attachment.x;
            float startY = attachment == null ? start.y() : (float) attachment.y;
            float startZ = attachment == null ? start.z() : (float) attachment.z;
            var direction = target.sub(startX, startY, startZ);
            float length = direction.length();
            if (length < 0.0001F) continue;
            pose.pushPose();
            pose.translate(startX, startY, startZ);
            pose.mulPose(new org.joml.Quaternionf().rotationTo(new org.joml.Vector3f(0, 1, 0), direction.normalize()));
            float thickness = rig.cordWidth();
            TexturedBox.draw(rig.cordTexture(), pose, buffers, light,
                    -thickness / 2, 0, -thickness / 2, thickness, length, thickness);
            pose.popPose();
        }
    }

    @Override public ResourceLocation getTextureLocation(FallingAirdrop entity) { return TextureAtlas.LOCATION_BLOCKS; }
}

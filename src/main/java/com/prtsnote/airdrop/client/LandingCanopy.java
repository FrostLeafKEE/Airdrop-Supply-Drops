package com.prtsnote.airdrop.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.prtsnote.airdrop.world.entity.FallingAirdrop;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** A one-shot, client-only copy of the released canopy. No extra world entities or saved timers. */
public final class LandingCanopy extends Particle {
    private final ResourceLocation appearance;
    private final float scale, top, opening;

    private LandingCanopy(ClientLevel level, FallingAirdrop drop) {
        super(level, drop.getX(), drop.getY(), drop.getZ());
        appearance = drop.appearance();
        var payload = drop.entityPayload();
        scale = payload == null ? 1 : payload.parachuteScale();
        top = payload == null ? 1 : 1 + payload.height();
        float t = Mth.clamp((drop.deploymentTicks() - 10) / 20F, 0, 1);
        opening = t * t * (3 - 2 * t);
        lifetime = 26;
        hasPhysics = false;
    }

    public static void spawn(FallingAirdrop drop) {
        if (drop.level() instanceof ClientLevel level) {
            Minecraft.getInstance().particleEngine.add(new LandingCanopy(level, drop));
        }
    }

    @Override public ParticleRenderType getRenderType() { return ParticleRenderType.CUSTOM; }

    @Override public void render(VertexConsumer ignored, Camera camera, float partial) {
        var client = Minecraft.getInstance();
        var resources = AirdropAppearanceResources.INSTANCE;
        var model = client.getModelManager().getModel(resources.canopy(appearance));
        var rig = resources.rig(appearance);
        float t = Math.min(1, (age + partial) / lifetime);
        if (t >= 1) return;
        float fold = Math.min(1, t * 1.45F);
        fold = fold * fold * (3 - 2 * fold);
        float fade = 1 - Mth.clamp((t - .5F) * 2, 0, 1);
        float width = Mth.lerp(opening, rig.closedWidth(), rig.openWidth()) * scale;
        float height = Mth.lerp(opening, rig.closedHeight(), rig.openHeight()) * scale + top - 1;
        float loft = rig.openWidth() * scale * Mth.lerp(opening, rig.closedVerticalScale(), 1);
        var view = camera.getPosition();
        var pose = new PoseStack();
        pose.translate(x - view.x + width * .12 * fold, y - view.y + Mth.lerp(fold, height, top + .04F), z - view.z);
        pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(9 * (float) Math.sin(Math.PI * fold)));
        pose.scale(width * (1 - .55F * fold), loft * (1 - .92F * fold), width * (1 - .35F * fold));
        pose.translate(-.5, 0, -.5);
        var buffers = client.renderBuffers().bufferSource();
        var layer = RenderType.entityTranslucent(TextureAtlas.LOCATION_BLOCKS);
        var vertices = buffers.getBuffer(layer);
        int light = getLightColor(partial);
        // Draw every face of the same baked model, including resource packs with explicit cull faces.
        var sides = net.minecraft.core.Direction.values();
        for (int i = -1; i < sides.length; i++) {
            random.setSeed(42L);
            for (var quad : model.getQuads(null, i < 0 ? null : sides[i], random)) {
                emitQuadWithAlpha(vertices, pose.last(), quad, fade, light);
            }
        }
        buffers.endBatch(layer);
    }

    private static void emitQuadWithAlpha(VertexConsumer consumer, PoseStack.Pose pose,
                                          net.minecraft.client.renderer.block.model.BakedQuad quad,
                                          float alpha, int light) {
        int[] data = quad.getVertices();
        var normalDir = quad.getDirection().step();
        var matrix = pose.pose();
        var normalMatrix = pose.normal();
        int intAlpha = Mth.clamp(Math.round(alpha * 255F), 0, 255);
        int stride = data.length / 4;
        for (int v = 0; v < 4; v++) {
            int offset = v * stride;
            float vx = Float.intBitsToFloat(data[offset]);
            float vy = Float.intBitsToFloat(data[offset + 1]);
            float vz = Float.intBitsToFloat(data[offset + 2]);
            float u = Float.intBitsToFloat(data[offset + 4]);
            float uv = Float.intBitsToFloat(data[offset + 5]);
            consumer.vertex(matrix, vx, vy, vz)
                    .color(255, 255, 255, intAlpha)
                    .uv(u, uv)
                    .overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(light)
                    .normal(normalMatrix, normalDir.x(), normalDir.y(), normalDir.z())
                    .endVertex();
        }
    }
}

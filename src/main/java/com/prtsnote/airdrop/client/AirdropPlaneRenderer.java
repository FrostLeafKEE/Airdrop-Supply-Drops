package com.prtsnote.airdrop.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.prtsnote.airdrop.world.entity.AirdropPlane;
import com.prtsnote.airdrop.world.entity.AircraftAppearance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

public final class AirdropPlaneRenderer extends EntityRenderer<AirdropPlane> {
    private static final ResourceLocation BODY = TexturedBox.texture("aircraft_body"), FRAME = TexturedBox.texture("aircraft_frame"),
            GLASS = TexturedBox.texture("aircraft_glass"), RUBBER = TexturedBox.texture("aircraft_rubber"),
            ENGINE = TexturedBox.texture("aircraft_engine"), BLADE = TexturedBox.texture("aircraft_propeller");
    private static final ResourceLocation WHITE = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/misc/white.png");
    public AirdropPlaneRenderer(EntityRendererProvider.Context context) { super(context); }
    @Override public boolean shouldRender(AirdropPlane plane, Frustum frustum, double x, double y, double z) {
        return plane.visualPosition().distanceToSqr(x, y, z) < 512 * 512;
    }
    @Override public void render(AirdropPlane plane, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        double visualAge = plane.visualFlightAge(partial);
        var position = plane.visualPosition(partial);
        // LevelRenderer interpolates xOld/yOld/zOld, not Entity.getPosition's xo/yo/zo.
        // Cancel that raw packet interpolation before applying the smooth flight clock.
        pose.translate(position.x - Mth.lerp((double) partial,plane.xOld,plane.getX()),
                position.y - Mth.lerp((double) partial,plane.yOld,plane.getY()),
                position.z - Mth.lerp((double) partial,plane.zOld,plane.getZ()));
        pose.mulPose(Axis.YP.rotationDegrees(plane.heading()));
        var camera = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera();
        var body = AircraftAppearance.bodyAt(position.distanceToSqr(camera.getPosition()),
                com.prtsnote.airdrop.config.AirdropClientConfig.AIRCRAFT_LOD.get());
        drawParts(body, pose, buffers, light);
        if (body == AircraftAppearance.BODY) drawBay(plane, visualAge, pose, buffers, light);
        boolean far = body == AircraftAppearance.FAR_BODY;
        if (!far) {
            var propeller = body == AircraftAppearance.BODY ? AircraftAppearance.PROPELLER : AircraftAppearance.SIMPLE_PROPELLER;
            for (int side = -1; side <= 1; side += 2) {
                pose.pushPose();
                pose.translate(side * AircraftAppearance.ENGINE_X, AircraftAppearance.ENGINE_Y, AircraftAppearance.PROPELLER_Z);
                pose.mulPose(Axis.ZP.rotationDegrees((float) (visualAge * 45)));
                drawParts(propeller, pose, buffers, light);
                pose.popPose();
            }
        }
        for (var lamp : AircraftAppearance.LAMPS) drawLamp(lamp, visualAge, plane.heading(), pose, buffers, far);
        pose.popPose();
    }

    private static void drawBay(AirdropPlane plane, double visualAge, PoseStack pose, MultiBufferSource buffers, int light) {
        double release = visualAge - com.prtsnote.airdrop.server.AirdropEvents.RELEASE_TICK;
        float open = AircraftAppearance.doorOpening(release);
        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            pose.translate(side * .72, -.95, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(side * 84 * open));
            pose.translate(-side * .72, .95, 0);
            drawParts(side > 0 ? AircraftAppearance.PORT_DOOR : AircraftAppearance.STARBOARD_DOOR, pose, buffers, light);
            pose.popPose();
        }
        if (release >= -22 && release < 0 && !plane.crateAppearance().isEmpty()) {
            // Slide along the aircraft axis into the bay, then hand off to the real falling entity.
            double t = (release + 22) / 22;
            pose.pushPose();
            pose.translate(0, -.78 - .2 * t * t, 1.55 * (1 - t * t));
            pose.mulPose(Axis.YP.rotationDegrees(-plane.heading()));
            pose.translate(-.5, 0, -.5);
            FallingAirdropRenderer.drawCrate(com.prtsnote.airdrop.data.AirdropAppearance.saved(
                    plane.crateAppearance(), false), pose, buffers, light);
            pose.popPose();
        }
    }

    private static void drawParts(java.util.List<AircraftAppearance.Part> parts, PoseStack pose, MultiBufferSource buffers, int light) {
        for (var material : AircraftAppearance.Material.values()) {
            ResourceLocation texture = switch (material) {
                case BODY -> BODY; case FRAME -> FRAME; case GLASS -> GLASS; case RUBBER -> RUBBER;
                case ENGINE -> ENGINE; case BLADE -> BLADE;
            };
            VertexConsumer consumer = null;
            for (var part : parts) if (part.material() == material) {
                if (consumer == null) consumer = buffers.getBuffer(RenderType.entityCutoutNoCull(texture));
                for (var quad : part.faces()) drawTexturedQuad(consumer, pose, quad, light);
            }
        }
    }

    private void drawLamp(AircraftAppearance.Lamp lamp, double age, float heading, PoseStack pose, MultiBufferSource buffers, boolean far) {
        double intensity = AircraftAppearance.intensity(lamp, age);
        if (intensity <= 0.01) return;
        int r = (lamp.rgb() >> 16) & 255, g = (lamp.rgb() >> 8) & 255, b = lamp.rgb() & 255;
        var point = lamp.position();
        pose.pushPose();
        pose.translate(point.x(), point.y(), point.z());
        // The eyes shader preserves emission from every view direction; the entity emissive
        // shader still applies directional normal shading, dimming downward-facing lamps.
        var core = buffers.getBuffer(RenderType.eyes(WHITE));
        int alpha = (int) (intensity * 255);
        // Six emissive faces keep the fixture visible from above, below and behind.
        pose.pushPose();
        pose.scale(lamp.size(),lamp.size(),lamp.size());
        for (var face : AircraftAppearance.LIGHT_CORE.faces()) {
            drawQuad(core, pose, face, (int) (r*intensity),(int) (g*intensity),(int) (b*intensity),alpha,AircraftAppearance.FULL_BRIGHT);
        }
        pose.popPose();
        if (far) {
            pose.popPose();
            return;
        }
        // Undo the aircraft heading before orienting the soft glow toward the camera.
        pose.mulPose(Axis.YP.rotationDegrees(-heading));
        pose.mulPose(entityRenderDispatcher.cameraOrientation());
        float radius = lamp.size() * 3.2F;
        pose.scale(radius,radius,radius);
        // Eyes uses ONE/ONE additive blending: fade RGB itself toward the halo edge.
        // This keeps a soft circular glow without a smoke-shaped sprite or directional shading.
        for (var face : AircraftAppearance.LIGHT_HALO) {
            vertex(core,pose,face.a(),face.normal(),0.5F,0.5F,(int) (r*intensity*0.7),(int) (g*intensity*0.7),(int) (b*intensity*0.7),alpha,AircraftAppearance.FULL_BRIGHT);
            vertex(core,pose,face.b(),face.normal(),0.5F,0.5F,0,0,0,0,AircraftAppearance.FULL_BRIGHT);
            vertex(core,pose,face.c(),face.normal(),0.5F,0.5F,0,0,0,0,AircraftAppearance.FULL_BRIGHT);
            vertex(core,pose,face.d(),face.normal(),0.5F,0.5F,0,0,0,0,AircraftAppearance.FULL_BRIGHT);
        }
        pose.popPose();
    }

    private static void drawTexturedQuad(VertexConsumer consumer, PoseStack pose, AircraftAppearance.Quad quad, int light) {
        vertex(consumer,pose,quad.a(),quad.normal(),quad.ua().u(),quad.ua().v(),255,255,255,255,light);
        vertex(consumer,pose,quad.b(),quad.normal(),quad.ub().u(),quad.ub().v(),255,255,255,255,light);
        vertex(consumer,pose,quad.c(),quad.normal(),quad.uc().u(),quad.uc().v(),255,255,255,255,light);
        vertex(consumer,pose,quad.d(),quad.normal(),quad.ud().u(),quad.ud().v(),255,255,255,255,light);
    }

    private static void drawQuad(VertexConsumer consumer, PoseStack pose, AircraftAppearance.Quad quad, int r, int g, int b, int alpha, int light) {
        vertex(consumer, pose, quad.a(), quad.normal(), 0,1,r,g,b,alpha,light);
        vertex(consumer, pose, quad.b(), quad.normal(), 0,0,r,g,b,alpha,light);
        vertex(consumer, pose, quad.c(), quad.normal(), 1,0,r,g,b,alpha,light);
        vertex(consumer, pose, quad.d(), quad.normal(), 1,1,r,g,b,alpha,light);
    }

    private static void vertex(VertexConsumer consumer, PoseStack pose, AircraftAppearance.Point point, AircraftAppearance.Point normal,
                               float u, float v, int r, int g, int b, int alpha, int light) {
        var transform = pose.last();
        consumer.addVertex(transform.pose(),point.x(),point.y(),point.z()).setColor(r,g,b,alpha)
                .setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(transform,normal.x(),normal.y(),normal.z());
    }
    @Override public ResourceLocation getTextureLocation(AirdropPlane entity) { return BODY; }
}

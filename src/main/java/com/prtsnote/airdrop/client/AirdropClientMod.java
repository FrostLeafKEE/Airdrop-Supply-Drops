package com.prtsnote.airdrop.client;

import com.prtsnote.airdrop.config.AirdropClientConfig;
import com.prtsnote.airdrop.registry.ModEntities;
import com.prtsnote.airdrop.registry.ModMenuTypes;
import com.prtsnote.airdrop.registry.ModParticles;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.particle.v1.ParticleFactoryRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.server.packs.PackType;

public final class AirdropClientMod implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        AirdropClientConfig.load();

        ParticleFactoryRegistry.getInstance().register(ModParticles.RED_SMOKE, sprites ->
                (options, level, x, y, z, dx, dy, dz) -> AirdropClientConfig.emitSmoke()
                        ? new RedSmokeParticle(level, x, y, z, sprites, options) : null);

        EntityRendererRegistry.register(ModEntities.SIGNAL_FLARE,
                context -> new ThrownItemRenderer<>(context, .55F, true));
        EntityRendererRegistry.register(ModEntities.FALLING_AIRDROP, FallingAirdropRenderer::new);
        EntityRendererRegistry.register(ModEntities.PLANE, AirdropPlaneRenderer::new);

        MenuScreens.register(ModMenuTypes.AIRDROP_CRATE, AirdropCrateScreen::new);

        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(ParachuteResources.INSTANCE);
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(AirdropAppearanceResources.INSTANCE);

        ModelLoadingPlugin.register(pluginContext -> {
            AirdropAppearanceResources.registerModels(pluginContext);
            AirdropCrateModel.wrap(pluginContext);
        });

        ClientEntityEvents.ENTITY_LOAD.register(ClientSoundEvents::onEntityJoin);
        ClientTickEvents.END_CLIENT_TICK.register(ClientSoundEvents::clientTick);
    }
}

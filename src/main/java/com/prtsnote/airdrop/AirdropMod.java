package com.prtsnote.airdrop;

import com.prtsnote.airdrop.config.AirdropConfig;
import com.prtsnote.airdrop.data.AirdropTypes;
import com.prtsnote.airdrop.loot.SignalTubeLootModifier;
import com.prtsnote.airdrop.registry.ModBlockEntities;
import com.prtsnote.airdrop.registry.ModBlocks;
import com.prtsnote.airdrop.registry.ModEntities;
import com.prtsnote.airdrop.registry.ModItems;
import com.prtsnote.airdrop.registry.ModLootModifiers;
import com.prtsnote.airdrop.registry.ModMenuTypes;
import com.prtsnote.airdrop.registry.ModParticles;
import com.prtsnote.airdrop.registry.ModSounds;
import com.prtsnote.airdrop.server.AirdropEvents;
import com.prtsnote.airdrop.server.AirdropServer;
import com.prtsnote.airdrop.world.item.SignalTubeItem;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.item.CreativeModeTabs;

public final class AirdropMod implements ModInitializer {
    public static final String MOD_ID = "airdrop_supply_drops";

    @Override
    public void onInitialize() {
        ModBlocks.register();
        ModItems.register();
        ModBlockEntities.register();
        ModMenuTypes.register();
        ModEntities.register();
        ModSounds.register();
        ModParticles.register();
        ModLootModifiers.register();
        SignalTubeLootModifier.register();

        ResourceManagerHelper.get(PackType.SERVER_DATA).registerReloadListener(new AirdropTypes());

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                AirdropServer.onCommands(dispatcher));
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            AirdropConfig.load(server);
            AirdropServer.onStarted(server);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server ->
                AirdropEvents.get(server).stopSession(server));
        ServerLifecycleEvents.SERVER_STOPPED.register(AirdropServer::onStopped);
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resourceManager, success) -> {
            if (success) AirdropConfig.reload(server);
        });
        ServerTickEvents.END_SERVER_TICK.register(AirdropEvents::onTick);
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (entity instanceof com.prtsnote.airdrop.world.entity.FallingAirdrop drop) {
                drop.onServerLoaded(world);
            }
        });

        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(entries -> {
            entries.accept(SignalTubeItem.randomStack());
            for (String type : new String[]{"mineral", "food", "tools", "treasure"}) {
                entries.accept(SignalTubeItem.boundStack(
                        ResourceLocation.fromNamespaceAndPath(MOD_ID, type),
                        Component.translatable("airdrop_supply_drops.type." + type)));
            }
        });
    }
}

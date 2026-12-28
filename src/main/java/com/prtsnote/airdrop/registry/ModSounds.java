package com.prtsnote.airdrop.registry;

import com.prtsnote.airdrop.AirdropMod;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

public final class ModSounds {
    public static final SoundEvent ENGINE = register("aircraft_engine");
    public static final SoundEvent FLARE = register("flare_launch");
    public static final SoundEvent PARACHUTE = register("parachute_open");
    public static final SoundEvent LANDING = register("crate_land");
    public static final SoundEvent WIND = register("descent_wind");
    public static final SoundEvent SMOKE = register("smoke_hiss");

    private static SoundEvent register(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(AirdropMod.MOD_ID, name);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    public static void register() {}

    private ModSounds() {}
}

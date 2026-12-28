package com.prtsnote.airdrop.mixin;

import com.prtsnote.airdrop.client.ClientSoundEvents;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SoundEngine.class)
public abstract class SoundEngineMixin {
    @Inject(method = "reload", at = @At("TAIL"))
    private void airdrop$onSoundEngineReload(CallbackInfo ci) {
        ClientSoundEvents.onSoundEngineReload();
    }
}

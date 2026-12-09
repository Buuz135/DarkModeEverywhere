package com.buuz135.darkmodeeverywhere.mixins;

import com.buuz135.darkmodeeverywhere.ClassUtil;
import com.buuz135.darkmodeeverywhere.ClientProxy;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Supplier;

@Mixin(GameRenderer.class)
public abstract class GameRenderMixin {

    @Unique
    private static void darkModeEverywhere$replaceDefaultShader(CallbackInfoReturnable<ShaderInstance> cir, Supplier<ShaderInstance> replacer) {
        ShaderInstance replacement = replacer.get();
        if (replacement == null) return;
        cir.setReturnValue(replacer.get());
    }

    @Unique
    private static void darkModeEverywhere$replaceDefaultShaderWhenAppropriate(CallbackInfoReturnable<ShaderInstance> cir, Supplier<ShaderInstance> replacer) {
        if (ClientProxy.SELECTED_SHADER_VALUE == null) return;
        // Without an open screen only the world and the HUD are drawn, which are never meant to be darkened.
        // Bail out before the stack walk, which is expensive when HUD code calls setShader many times per frame.
        if (Minecraft.getInstance().screen == null) return;
        // The HUD keeps rendering behind open screens (chat, inventory, ...) and is not meant to be darkened either.
        if (ClientProxy.RENDERING_HUD) return;

        var callerClassName = ClassUtil.getCallerClassName();
        if (callerClassName == null) {
            darkModeEverywhere$replaceDefaultShader(cir, replacer);
            return;
        }

        boolean elementNameIsBlacklisted = ClientProxy.isElementNameBlacklisted(callerClassName);

        if (!elementNameIsBlacklisted) {
            darkModeEverywhere$replaceDefaultShader(cir, replacer);
        }
    }

    // Brackets the HUD call in GameRenderer.render rather than injecting into Gui.render, so that code other mods
    // inject into Gui.render (e.g. Fabric's HudRenderCallback at its TAIL) is covered as well.
    @Inject(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V"))
    private void darkModeEverywhere$beforeHud(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo ci) {
        ClientProxy.RENDERING_HUD = true;
    }

    @Inject(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V", shift = At.Shift.AFTER))
    private void darkModeEverywhere$afterHud(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo ci) {
        ClientProxy.RENDERING_HUD = false;
    }

    // If something caught an exception thrown inside Gui.render, the flag would stay set: reset it every frame.
    @Inject(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At("HEAD"))
    private void darkModeEverywhere$resetHud(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo ci) {
        ClientProxy.RENDERING_HUD = false;
    }

    @Inject(method = "getPositionTexShader", at = @At("HEAD"), cancellable = true)
    private static void getPositionTexShader(CallbackInfoReturnable<ShaderInstance> cir) {
        darkModeEverywhere$replaceDefaultShaderWhenAppropriate(cir, ClientProxy::getSelectedTexShader);
    }

    @Inject(method = "getPositionTexColorShader", at = @At("HEAD"), cancellable = true)
    private static void getPositionTexColorShader(CallbackInfoReturnable<ShaderInstance> cir) {
        darkModeEverywhere$replaceDefaultShaderWhenAppropriate(cir, ClientProxy::getSelectedTexColorShader);
    }
}

package com.junnio.mixin.client;

import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Remembers the camera matrices of each frame so the chest search can draw its
// outlines on the HUD, where shader packs (Iris) cannot paint over them.
@Mixin(LevelRenderer.class)
public class LevelRendererMixin {
    //? if >=1.21.11 {
    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void polym$captureMatrices(com.mojang.blaze3d.resource.GraphicsResourceAllocator allocator,
            net.minecraft.client.DeltaTracker deltaTracker, boolean renderBlockOutline, net.minecraft.client.Camera camera,
            org.joml.Matrix4f modelView, org.joml.Matrix4f projection, org.joml.Matrix4f cullingProjection,
            com.mojang.blaze3d.buffers.GpuBufferSlice fog, org.joml.Vector4f fogColor, boolean renderSky, CallbackInfo ci) {
        com.junnio.search.client.HighlightRenderer.capture(camera.position(), modelView, projection);
    }
    //?}
}

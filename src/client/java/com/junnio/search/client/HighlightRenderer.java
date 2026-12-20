package com.junnio.search.client;

//? if >=1.21.11 {
import com.junnio.search.SearchConstants;
import com.junnio.search.SearchHit;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.ShapeRenderer;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

// Draws a glowing box around every container that was found, visible through walls.
public final class HighlightRenderer {
    private static final RenderPipeline PIPELINE = RenderPipelines.register(
            RenderPipeline.builder(RenderPipelines.LINES_SNIPPET)
                    .withLocation(SearchConstants.id("pipeline/search_highlight"))
                    .withDepthWrite(false)
                    .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                    .build());
    private static final RenderType LINES_THROUGH_WALLS = RenderType.create(
            "polym_env_search_highlight", RenderSetup.builder(PIPELINE).createRenderSetup());

    // the last seconds of the 30 fade out
    private static final long FADE_MS = 5_000L;

    public static void init() {
        WorldRenderEvents.END_MAIN.register(HighlightRenderer::render);
    }

    private static void render(WorldRenderContext context) {
        long left = ChestSearchClient.highlightUntil - System.currentTimeMillis();
        Minecraft mc = Minecraft.getInstance();
        if (left <= 0 || mc.level == null || mc.level.dimension() != ChestSearchClient.highlightLevel
                || ChestSearchClient.hits.isEmpty()) {
            return;
        }
        float alpha = left >= FADE_MS ? 1.0f : left / (float) FADE_MS;
        // gentle pulse so the boxes catch the eye
        float pulse = 0.75f + 0.25f * (float) Math.sin(System.currentTimeMillis() / 250.0);
        int outer = ARGB.colorFromFloat(0.6f * alpha, 0.0f, 0.0f, 0.0f);
        int inner = ARGB.colorFromFloat(alpha, 1.0f, 0.82f * pulse + 0.18f, 0.1f);
        float width = mc.getWindow().getAppropriateLineWidth();

        Vec3 cam = context.worldState().cameraRenderState.pos;
        PoseStack poses = context.matrices();
        MultiBufferSource consumers = context.consumers();
        VertexConsumer lines = consumers.getBuffer(LINES_THROUGH_WALLS);
        for (SearchHit hit : ChestSearchClient.hits) {
            VoxelShape box = Shapes.create(boxOf(hit).inflate(0.02));
            ShapeRenderer.renderShape(poses, lines, box, -cam.x, -cam.y, -cam.z, outer, width * 3.0f);
            ShapeRenderer.renderShape(poses, lines, box, -cam.x, -cam.y, -cam.z, inner, width * 1.5f);
        }
        if (consumers instanceof MultiBufferSource.BufferSource source) {
            source.endBatch(LINES_THROUGH_WALLS);
        }
    }

    private static AABB boxOf(SearchHit hit) {
        BlockPos a = hit.pos();
        BlockPos b = hit.other().orElse(a);
        return new AABB(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()),
                Math.max(a.getX(), b.getX()) + 1, Math.max(a.getY(), b.getY()) + 1, Math.max(a.getZ(), b.getZ()) + 1);
    }

    private HighlightRenderer() {
    }
}
//?}

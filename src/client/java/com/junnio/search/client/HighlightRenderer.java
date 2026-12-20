package com.junnio.search.client;

//? if >=1.21.11 {
import com.junnio.search.SearchConstants;
import com.junnio.search.SearchHit;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;
import org.joml.Vector4f;

// Draws a glowing box around every container that was found, visible through walls.
// The boxes are projected to the screen and drawn on the HUD instead of in the world:
// shader packs (Iris) replace the world image at the end of the frame, which would
// erase anything drawn into the world without depth testing.
public final class HighlightRenderer {
    private static final Matrix3x2f IDENTITY = new Matrix3x2f();
    // the last seconds of the 30 fade out
    private static final long FADE_MS = 5_000L;
    // points closer than this (in clip space w, roughly blocks in front of the camera) are cut off
    private static final float NEAR = 0.05f;
    // the 12 edges of a box, as pairs of corner indices (bit 0 = x, bit 1 = y, bit 2 = z)
    private static final int[][] EDGES = {
            {0, 1}, {2, 3}, {4, 5}, {6, 7},
            {0, 2}, {1, 3}, {4, 6}, {5, 7},
            {0, 4}, {1, 5}, {2, 6}, {3, 7}
    };

    private static final Matrix4f viewProjection = new Matrix4f();
    private static Vec3 cameraPos;

    public static void init() {
        HudElementRegistry.addFirst(SearchConstants.id("search_highlight"), HighlightRenderer::render);
    }

    // Called at the start of every world frame with the matrices the world is drawn with.
    public static void capture(Vec3 camera, Matrix4f modelView, Matrix4f projection) {
        cameraPos = camera;
        viewProjection.set(projection).mul(modelView);
    }

    private static void render(GuiGraphics graphics, DeltaTracker delta) {
        long left = ChestSearchClient.highlightUntil - System.currentTimeMillis();
        Minecraft mc = Minecraft.getInstance();
        if (left <= 0 || cameraPos == null || mc.level == null
                || mc.level.dimension() != ChestSearchClient.highlightLevel || ChestSearchClient.hits.isEmpty()) {
            return;
        }
        float alpha = left >= FADE_MS ? 1.0f : left / (float) FADE_MS;
        // gentle pulse so the boxes catch the eye
        float pulse = 0.75f + 0.25f * (float) Math.sin(System.currentTimeMillis() / 250.0);
        int outer = ARGB.colorFromFloat(0.6f * alpha, 0.0f, 0.0f, 0.0f);
        int inner = ARGB.colorFromFloat(alpha, 1.0f, 0.82f * pulse + 0.18f, 0.1f);

        int screenW = graphics.guiWidth();
        int screenH = graphics.guiHeight();
        // line widths in real pixels, whatever the GUI scale
        float pixel = 1.0f / mc.getWindow().getGuiScale();
        float outerWidth = Math.max(6.0f * pixel, 1.0f);
        float innerWidth = Math.max(3.0f * pixel, 0.5f);

        Vector4f[] corners = new Vector4f[8];
        for (int i = 0; i < 8; i++) {
            corners[i] = new Vector4f();
        }
        float[] segment = new float[4];
        for (SearchHit hit : ChestSearchClient.hits) {
            BlockPos a = hit.pos();
            BlockPos b = hit.other().orElse(a);
            double minX = Math.min(a.getX(), b.getX()) - 0.02, maxX = Math.max(a.getX(), b.getX()) + 1.02;
            double minY = Math.min(a.getY(), b.getY()) - 0.02, maxY = Math.max(a.getY(), b.getY()) + 1.02;
            double minZ = Math.min(a.getZ(), b.getZ()) - 0.02, maxZ = Math.max(a.getZ(), b.getZ()) + 1.02;
            for (int i = 0; i < 8; i++) {
                corners[i].set((float) (((i & 1) == 0 ? minX : maxX) - cameraPos.x),
                        (float) (((i & 2) == 0 ? minY : maxY) - cameraPos.y),
                        (float) (((i & 4) == 0 ? minZ : maxZ) - cameraPos.z), 1.0f);
                viewProjection.transform(corners[i]);
            }
            for (int[] edge : EDGES) {
                if (project(corners[edge[0]], corners[edge[1]], screenW, screenH, segment)) {
                    graphics.guiRenderState.submitGuiElement(new Line(segment[0], segment[1], segment[2], segment[3], outerWidth, outer));
                    graphics.guiRenderState.submitGuiElement(new Line(segment[0], segment[1], segment[2], segment[3], innerWidth, inner));
                }
            }
        }
    }

    // Clips the edge to the part in front of the camera and writes its screen ends into out.
    private static boolean project(Vector4f p, Vector4f q, int screenW, int screenH, float[] out) {
        if (p.w < NEAR && q.w < NEAR) {
            return false;
        }
        float px = p.x, py = p.y, pw = p.w;
        float qx = q.x, qy = q.y, qw = q.w;
        if (pw < NEAR) {
            float t = (NEAR - pw) / (qw - pw);
            px += (qx - px) * t;
            py += (qy - py) * t;
            pw = NEAR;
        } else if (qw < NEAR) {
            float t = (NEAR - qw) / (pw - qw);
            qx += (px - qx) * t;
            qy += (py - qy) * t;
            qw = NEAR;
        }
        out[0] = (px / pw + 1.0f) * 0.5f * screenW;
        out[1] = (1.0f - py / pw) * 0.5f * screenH;
        out[2] = (qx / qw + 1.0f) * 0.5f * screenW;
        out[3] = (1.0f - qy / qw) * 0.5f * screenH;
        // skip edges far outside the screen (they would only cost fill time)
        float margin = Math.max(screenW, screenH) * 4.0f;
        for (float v : out) {
            if (Float.isNaN(v) || Math.abs(v) > margin) {
                return false;
            }
        }
        return true;
    }

    // A straight line on the GUI, drawn as a thin quad.
    private record Line(float x0, float y0, float x1, float y1, float width, int color) implements GuiElementRenderState {
        @Override
        public void buildVertices(VertexConsumer consumer) {
            float dx = x1 - x0;
            float dy = y1 - y0;
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            if (len < 1.0e-4f) {
                return;
            }
            float nx = -dy / len * width * 0.5f;
            float ny = dx / len * width * 0.5f;
            // extend the ends a little so the corners of a box meet cleanly
            float ex = dx / len * width * 0.5f;
            float ey = dy / len * width * 0.5f;
            // same winding as vanilla rectangles
            consumer.addVertexWith2DPose(IDENTITY, x0 - ex - nx, y0 - ey - ny).setColor(color);
            consumer.addVertexWith2DPose(IDENTITY, x0 - ex + nx, y0 - ey + ny).setColor(color);
            consumer.addVertexWith2DPose(IDENTITY, x1 + ex + nx, y1 + ey + ny).setColor(color);
            consumer.addVertexWith2DPose(IDENTITY, x1 + ex - nx, y1 + ey - ny).setColor(color);
        }

        @Override
        public RenderPipeline pipeline() {
            return RenderPipelines.GUI;
        }

        @Override
        public TextureSetup textureSetup() {
            return TextureSetup.noTexture();
        }

        @Override
        public ScreenRectangle scissorArea() {
            return null;
        }

        @Override
        public ScreenRectangle bounds() {
            int minX = (int) Math.floor(Math.min(x0, x1) - width);
            int minY = (int) Math.floor(Math.min(y0, y1) - width);
            int maxX = (int) Math.ceil(Math.max(x0, x1) + width);
            int maxY = (int) Math.ceil(Math.max(y0, y1) + width);
            return new ScreenRectangle(minX, minY, Math.max(1, maxX - minX), Math.max(1, maxY - minY));
        }
    }

    private HighlightRenderer() {
    }
}
//?}

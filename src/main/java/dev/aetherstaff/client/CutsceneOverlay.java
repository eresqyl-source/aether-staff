package dev.aetherstaff.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

/**
 * Everything you see during the cutscene, drawn as flat rectangles and vanilla font text.
 *
 * No textures, no custom render layers, no shaders: just fills. Timings are authored against a
 * 3.2 second timeline and scaled to whatever duration the packet asked for, so the shorter Lance
 * cutscene is the same sequence played faster.
 */
public final class CutsceneOverlay {

    private static final float BASE_MS = 3200.0F;

    private CutsceneOverlay() {
    }

    public static void draw(DrawContext context, MinecraftClient client, int tier, float elapsedMs, float totalMs) {
        if (totalMs <= 0.0F || client.getWindow() == null) {
            return;
        }

        // Rescale elapsed time onto the 3.2 s authoring timeline.
        float t = elapsedMs * (BASE_MS / totalMs);

        int w = client.getWindow().getScaledWidth();
        int h = client.getWindow().getScaledHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        float cx = w / 2.0F;
        float cy = h / 2.0F;
        float u = Math.min(w, h);

        drawSpeedLines(context, tier, t, w, h, cy);
        drawRings(context, tier, t, w, h, cx, cy, u);
        drawBloom(context, tier, t, w, h, cx, cy, u);
        drawWindUp(context, t, w, h, cx, cy);
        drawImpactFrames(context, t, w, h);
        drawLetterbox(context, t, w, h);
        drawTitle(context, client, tier, t, w, h, cx, cy);

        float fade = 1.0F - clamp((t - (BASE_MS - 260.0F)) / 260.0F);
        if (fade < 0.999F) {
            context.fill(0, 0, w, h, withAlpha(1.0F - fade, 0x000000));
        }
    }

    // ------------------------------------------------------------------ layers

    private static void drawSpeedLines(DrawContext context, int tier, float t, int w, int h, float cy) {
        float strength = env(t, 170.0F, 300.0F, 620.0F, 1150.0F);
        if (strength <= 0.02F) {
            return;
        }
        if (tier < 2) {
            strength *= 0.55F;
        }

        int lines = tier == 2 ? 64 : 36;
        for (int i = 0; i < lines; i++) {
            float y = ((i + hash(i, 1) * 0.95F) / lines) * h;
            float spread = 1.0F - Math.abs(y - cy) / (h / 2.0F);
            float length = (0.09F + hash(i, 2) * 0.32F + Math.max(0.0F, spread) * 0.2F) * w;
            int thickness = 1 + (int) (hash(i, 3) * 2.4F);
            int colour = withAlpha((0.05F + hash(i, 4) * 0.17F) * strength, 0xFFFFFF);

            int right = Math.min(w, (int) length);
            int top = MathHelper.clamp((int) y, 0, Math.max(0, h - thickness));
            context.fill(0, top, right, top + thickness, colour);
            context.fill(w - right, top, w, top + thickness, colour);
        }
    }

    private static void drawRings(DrawContext context, int tier, float t, int w, int h,
                                  float cx, float cy, float u) {
        if (tier < 1) {
            return;
        }

        int rings = tier == 2 ? 3 : 2;
        for (int k = 0; k < rings; k++) {
            float progress = (t - (250.0F + k * 130.0F)) / 1500.0F;
            if (progress <= 0.0F || progress >= 1.0F) {
                continue;
            }

            float eased = 1.0F - (1.0F - progress) * (1.0F - progress) * (1.0F - progress);
            float radius = u * 0.68F * eased;
            float alpha = (1.0F - progress) * (1.0F - progress) * 0.9F;
            if (alpha < 0.02F) {
                continue;
            }

            int dots = 36 + k * 12;
            float size = 2.0F + (1.0F - progress) * 2.0F;
            int colour = withAlpha(alpha, 0xCDF2FF);
            float twist = k * 0.5F + (1.0F - progress) * 0.9F;

            for (int i = 0; i < dots; i++) {
                double angle = (i / (double) dots) * MathHelper.TAU + twist;
                int px = (int) (cx + Math.cos(angle) * radius);
                int py = (int) (cy + Math.sin(angle) * radius * 0.72F);
                int half = (int) (size / 2.0F);
                context.fill(px - half, py - half, px + half + 1, py + half + 1, colour);
            }
        }
    }

    private static void drawBloom(DrawContext context, int tier, float t, int w, int h,
                                  float cx, float cy, float u) {
        if (tier < 2) {
            return;
        }
        float strength = env(t, 225.0F, 300.0F, 520.0F, 1000.0F);
        if (strength <= 0.01F) {
            return;
        }

        float grow = clamp((t - 225.0F) / 900.0F);
        float size = u * (0.3F + 0.75F * grow);

        // Three stacked squares stand in for a soft radial glow. Cheap, and it blends fine.
        fillBox(context, cx, cy, size, withAlpha(0.10F * strength, 0xB080FF));
        fillBox(context, cx, cy, size * 0.5F, withAlpha(0.22F * strength, 0xE4CCFF));
        fillBox(context, cx, cy, size * 0.22F, withAlpha(0.55F * strength, 0xFFFFFF));
    }

    private static void drawWindUp(DrawContext context, float t, int w, int h, float cx, float cy) {
        if (t >= 320.0F) {
            return;
        }

        if (t > 50.0F) {
            context.fill(0, 0, w, h, withAlpha(0.42F * clamp((t - 50.0F) / 170.0F), 0x04030A));
        }

        // A bar of light opening from the middle of the screen.
        float open = easeOut(clamp(t / 230.0F));
        int barW = Math.max(2, (int) (w * 0.94F * open));
        int barH = 3 + (int) (open * 3.0F);
        context.fill((int) cx - barW / 2, (int) cy - barH / 2,
                (int) cx + barW / 2, (int) cy + barH / 2, withAlpha(0.9F * open, 0xFFFFFF));
    }

    private static void drawImpactFrames(DrawContext context, float t, int w, int h) {
        // Four hard cuts: white, black, white, black. This is the whole "impact frame" trick.
        if (t >= 230.0F && t < 300.0F) {
            context.fill(0, 0, w, h, 0xFFFFFFFF);
        } else if (t >= 300.0F && t < 370.0F) {
            context.fill(0, 0, w, h, 0xF2000000);
        } else if (t >= 370.0F && t < 440.0F) {
            context.fill(0, 0, w, h, 0xFFFFFFFF);
        } else if (t >= 440.0F && t < 520.0F) {
            context.fill(0, 0, w, h, 0x9E000000);
        } else if (t >= 520.0F && t < 820.0F) {
            float alpha = 0.95F * (1.0F - (t - 520.0F) / 300.0F);
            context.fill(0, 0, w, h, withAlpha(alpha, 0xFFFFFF));
        }
    }

    private static void drawLetterbox(DrawContext context, float t, int w, int h) {
        float height = h * 0.108F * env(t, 80.0F, 440.0F, BASE_MS - 340.0F, BASE_MS - 20.0F);
        if (height < 1.0F) {
            return;
        }
        int bar = (int) height;
        context.fill(0, 0, w, bar, 0xF2030208);
        context.fill(0, h - bar, w, h, 0xF2030208);
    }

    private static void drawTitle(DrawContext context, MinecraftClient client, int tier, float t,
                                  int w, int h, float cx, float cy) {
        float alpha = env(t, 560.0F, 830.0F, BASE_MS - 400.0F, BASE_MS - 100.0F);
        if (alpha <= 0.01F) {
            return;
        }

        String title = tier == 2 ? "CELESTIAL CATACLYSM" : "AETHER LANCE";
        String subtitle = tier == 2 ? "AETHERSTAFF  \u00B7  FULL CHARGE" : "AETHERSTAFF  \u00B7  CHARGED";

        int titleY = (int) cy - 24;
        float grow = 1.05F - 0.05F * easeOut(clamp((t - 560.0F) / 300.0F));

        context.getMatrices().push();
        context.getMatrices().translate(cx, titleY, 0.0F);
        context.getMatrices().scale(grow, grow, 1.0F);
        context.drawCenteredTextWithShadow(client.textRenderer, Text.literal(title), 0, 0,
                withAlpha(alpha, 0xF6F2FF));
        context.getMatrices().pop();

        float rule = easeOut(clamp((t - 620.0F) / 420.0F));
        int half = (int) (Math.min(w * 0.31F, 300.0F) * rule);
        if (half > 1) {
            context.fill((int) cx - half, titleY + 25, (int) cx + half, titleY + 26,
                    withAlpha(0.42F * alpha, 0xF4F1EA));
        }

        float subAlpha = env(t, 780.0F, 1000.0F, BASE_MS - 400.0F, BASE_MS - 100.0F);
        if (subAlpha > 0.01F) {
            context.drawCenteredTextWithShadow(client.textRenderer, Text.literal(subtitle),
                    (int) cx, titleY + 33, withAlpha(0.78F * subAlpha, 0xF4F1EA));
        }
    }

    // ------------------------------------------------------------------ helpers

    private static void fillBox(DrawContext context, float cx, float cy, float size, int colour) {
        int half = (int) (size / 2.0F);
        context.fill((int) cx - half, (int) cy - half, (int) cx + half, (int) cy + half, colour);
    }

    private static int withAlpha(float alpha, int rgb) {
        int a = MathHelper.clamp((int) (alpha * 255.0F), 0, 255);
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    private static float clamp(float value) {
        return value < 0.0F ? 0.0F : value > 1.0F ? 1.0F : value;
    }

    private static float easeOut(float value) {
        float rest = 1.0F - clamp(value);
        return 1.0F - rest * rest * rest;
    }

    /** Ramps up between a and b, holds until c, ramps down until d. All in timeline ms. */
    private static float env(float time, float a, float b, float c, float d) {
        if (time <= a) return 0.0F;
        if (time < b) return (time - a) / (b - a);
        if (time <= c) return 1.0F;
        if (time < d) return 1.0F - (time - c) / (d - c);
        return 0.0F;
    }

    /** Stable pseudo random from an index, so the speed lines do not jitter frame to frame. */
    private static float hash(int index, int salt) {
        int x = index * 374761393 + salt * 668265263;
        x = (x ^ (x >>> 13)) * 1274126177;
        x ^= x >>> 16;
        return (x & 0x7FFFFFFF) / (float) 0x7FFFFFFF;
    }
}

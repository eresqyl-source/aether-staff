package dev.aetherstaff.client;

import dev.aetherstaff.network.CutsceneS2CPayload;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Owns the state of a running cutscene: when it started, where the camera is pointing, how far
 * the FOV is punched in, and whether we are the ones hiding the HUD. The drawing itself lives in
 * {@link CutsceneOverlay}; this class only decides the numbers.
 */
public final class CutsceneManager {

    private static final long NANOS_PER_TICK = 50_000_000L;
    private static final int MAX_DURATION_TICKS = 100;
    private static final int AIM_TICKS = 14;

    private static boolean active;
    private static int tier;
    private static long startNanos;
    private static long durationNanos;
    private static long totalMs;
    private static int totalTicks;
    private static int ticksLeft;

    private static boolean aiming;
    private static float startYaw;
    private static float startPitch;
    private static float targetYaw;
    private static float targetPitch;

    private static int savedFov = -1;
    private static int appliedFov = -1;
    private static boolean hidHud;

    private CutsceneManager() {
    }

    public static void begin(CutsceneS2CPayload payload) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null || client.options == null) {
            return;
        }
        if (active) {
            finish(client);
        }

        tier = MathHelper.clamp(payload.tier(), 0, 2);
        int ticks = MathHelper.clamp(payload.durationTicks(), 1, MAX_DURATION_TICKS);

        startNanos = System.nanoTime();
        durationNanos = ticks * NANOS_PER_TICK;
        totalMs = durationNanos / 1_000_000L;
        totalTicks = ticks;
        ticksLeft = ticks;
        active = true;
        aiming = true;

        // Work out the yaw and pitch that look at the blast, then ease toward it over the first
        // few ticks instead of snapping.
        Vec3d eye = client.player.getEyePos();
        Vec3d target = Vec3d.ofCenter(payload.pos());
        double dx = target.x - eye.x;
        double dy = target.y - eye.y;
        double dz = target.z - eye.z;
        double horizontal = Math.sqrt(dx * dx + dz * dz);

        startYaw = client.player.getYaw();
        startPitch = client.player.getPitch();
        targetYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        targetPitch = (float) (-Math.toDegrees(Math.atan2(dy, horizontal)));

        // Frame the blast a little below the middle so the title card has room above it.
        if (tier == 2) {
            targetPitch -= 7.0F;
        }
        targetPitch = MathHelper.clamp(targetPitch, -89.0F, 89.0F);

        try {
            savedFov = client.options.getFov().getValue();
            appliedFov = savedFov;
        } catch (RuntimeException e) {
            savedFov = -1;
            appliedFov = -1;
        }

        if (!client.options.hudHidden) {
            hidHud = true;
            client.options.hudHidden = true;
        }
    }

    public static void tick(MinecraftClient client) {
        if (!active) {
            return;
        }
        if (client == null || client.player == null || client.options == null) {
            finish(client);
            return;
        }

        long elapsedNanos = System.nanoTime() - startNanos;
        int elapsedTicks = Math.max(0, totalTicks - ticksLeft);

        if (aiming) {
            float progress = MathHelper.clamp(elapsedTicks / (float) AIM_TICKS, 0.0F, 1.0F);
            float eased = 1.0F - (1.0F - progress) * (1.0F - progress) * (1.0F - progress);
            float turn = MathHelper.wrapDegrees(targetYaw - startYaw);

            client.player.setYaw(startYaw + turn * eased);
            client.player.setPitch(MathHelper.lerp(eased, startPitch, targetPitch));

            if (progress >= 1.0F) {
                aiming = false;
            }
        }

        if (savedFov > 0) {
            float ms = elapsedNanos / 1_000_000.0F;
            applyFov(client, ms);
        }

        if (--ticksLeft <= 0 || elapsedNanos >= durationNanos) {
            finish(client);
        }
    }

    /** Borrows the client's FOV option for a quick punch-in, then gives it back. */
    private static void applyFov(MinecraftClient client, float ms) {
        float total = Math.max(1.0F, totalMs);
        float punch = tier == 2 ? 18.0F : 8.0F;
        float holdEnd = total * 0.55F;
        float release = Math.max(1.0F, total * 0.35F);

        float amount;
        if (ms <= 250.0F) {
            amount = ms / 250.0F;
        } else if (ms <= holdEnd) {
            amount = 1.0F;
        } else {
            amount = Math.max(0.0F, 1.0F - (ms - holdEnd) / release);
        }

        int wanted = MathHelper.clamp(Math.round(savedFov - punch * amount), 30, 110);
        if (wanted == appliedFov) {
            return;
        }

        try {
            client.options.getFov().setValue(wanted);
            appliedFov = wanted;
        } catch (RuntimeException e) {
            // If the option ever changes shape on us, drop the punch rather than spam the log.
            savedFov = -1;
            appliedFov = -1;
        }
    }

    public static void render(DrawContext context, RenderTickCounter tickCounter) {
        if (!active) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) {
            return;
        }
        float elapsedMs = (System.nanoTime() - startNanos) / 1_000_000.0F;
        if (elapsedMs > totalMs + 400.0F) {
            return;
        }
        CutsceneOverlay.draw(context, client, tier, elapsedMs, totalMs);
    }

    public static boolean isActive() {
        return active;
    }

    public static void abort() {
        finish(MinecraftClient.getInstance());
    }

    private static void finish(MinecraftClient client) {
        active = false;
        aiming = false;
        ticksLeft = 0;

        if (client != null && client.options != null) {
            if (savedFov > 0) {
                try {
                    client.options.getFov().setValue(savedFov);
                } catch (RuntimeException e) {
                    // Nothing sensible to do here; the option was already out of reach.
                }
            }
            if (hidHud) {
                client.options.hudHidden = false;
            }
        }

        savedFov = -1;
        appliedFov = -1;
        hidHud = false;
    }
}

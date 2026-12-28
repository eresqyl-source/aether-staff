package dev.aetherstaff.client;

import dev.aetherstaff.network.CutsceneS2CPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;

public final class AetherstaffClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(CutsceneS2CPayload.ID, (payload, context) ->
                context.client().execute(() -> CutsceneManager.begin(payload)));

        ClientTickEvents.END_CLIENT_TICK.register(CutsceneManager::tick);
        HudRenderCallback.EVENT.register(CutsceneManager::render);

        // Leaving a world mid cutscene must hand the FOV and HUD back.
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> CutsceneManager.abort());
    }
}

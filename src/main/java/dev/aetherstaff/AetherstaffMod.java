package dev.aetherstaff;

import dev.aetherstaff.item.AetherstaffItem;
import dev.aetherstaff.network.CutsceneS2CPayload;
import dev.aetherstaff.server.ServerScheduler;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;
import net.minecraft.util.Rarity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AetherstaffMod implements ModInitializer {

    public static final String MOD_ID = "aetherstaff";
    public static final Logger LOGGER = LoggerFactory.getLogger("Aetherstaff");

    public static final AetherstaffItem AETHERSTAFF = Registry.register(
            Registries.ITEM,
            Identifier.of(MOD_ID, "aetherstaff"),
            new AetherstaffItem(new Item.Settings()
                    .maxCount(1)
                    .maxDamage(2048)
                    .rarity(Rarity.EPIC)
                    .fireproof()));

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.playS2C().register(CutsceneS2CPayload.ID, CutsceneS2CPayload.CODEC);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.COMBAT).register(entries -> entries.add(AETHERSTAFF));

        ServerTickEvents.END_SERVER_TICK.register(server -> ServerScheduler.tick());
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> ServerScheduler.clear());
        LOGGER.info("Aetherstaff ready");
    }
}

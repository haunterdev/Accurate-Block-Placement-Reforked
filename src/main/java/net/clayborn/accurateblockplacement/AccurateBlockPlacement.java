package net.clayborn.accurateblockplacement;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = AccurateBlockPlacement.MODID, dist = Dist.CLIENT)
public class AccurateBlockPlacement {
    public static final String MODID = "accurateblockplacement";

    public static boolean disableNormalItemUse = false;
    public static boolean isEnabled = true;

    private static KeyMapping toggleKey;

    public AccurateBlockPlacement(IEventBus modBus) {
        modBus.addListener(AccurateBlockPlacement::registerKeys);
        NeoForge.EVENT_BUS.addListener(AccurateBlockPlacement::onClientTick);
    }

    private static void registerKeys(RegisterKeyMappingsEvent event) {
        KeyMapping.Category category = new KeyMapping.Category(ResourceLocation.fromNamespaceAndPath(MODID, "main"));
        event.registerCategory(category);
        toggleKey = new KeyMapping(
                "key.accurateblockplacement.toggle",
                InputConstants.Type.KEYSYM,
                InputConstants.UNKNOWN.getValue(),
                category
        );
        event.register(toggleKey);
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        while (toggleKey != null && toggleKey.consumeClick()) {
            isEnabled = !isEnabled;
            mc.player.displayClientMessage(
                    Component.translatable(isEnabled
                            ? "message.accurateblockplacement.enabled"
                            : "message.accurateblockplacement.disabled"),
                    true
            );
        }
    }
}

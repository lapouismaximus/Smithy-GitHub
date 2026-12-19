package com.immersivesmithing.client.armor;

import com.immersivesmithing.client.hud.SmithUi;
import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.network.ModNetwork;
import com.immersivesmithing.smithing.ArmorAbilities;
import com.immersivesmithing.smithing.ArmorSets;
import com.immersivesmithing.smithing.Tempering.Medium;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** Клавиша способности брони (V) и значок с перезарядкой справа от хотбара. */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID, value = Dist.CLIENT)
public final class AbilityClient {
    private AbilityClient() {}

    public static final KeyMapping KEY = new KeyMapping("key.immersivesmithing.ability", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_V, "key.categories.immersivesmithing");
    private static final ResourceLocation LAYER = ImmersiveSmithing.id("armor_ability");

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(KEY);
    }

    @SubscribeEvent
    public static void registerLayer(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR, LAYER, AbilityClient::render);
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (!mc.isPaused()) ArmorAbilities.Client.tick();
        while (KEY.consumeClick()) {
            if (mc.screen == null) PacketDistributor.sendToServer(ModNetwork.UseAbility.INSTANCE);
        }
    }

    private static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.player.isSpectator()) return;
        Medium m = ArmorSets.of(mc.player).ability();
        if (m == null) return;
        boolean tear = m == Medium.GHAST_TEAR;
        int left = tear ? ArmorAbilities.Client.tear : ArmorAbilities.Client.ability;
        int total = tear ? ArmorAbilities.Client.tearTotal : ArmorAbilities.Client.abilityTotal;
        int x = g.guiWidth() / 2 + 98, y = g.guiHeight() - 22;
        int color = 0xFF000000 | m.color;
        // способность действует — отсчёт её времени до десятых секунды; дошёл до нуля — дальше показывается перезарядка
        int active = tear ? 0 : ArmorAbilities.Client.active;
        if (active > 0) {
            renderActive(g, mc, m, x, y, color, active - delta.getGameTimeDeltaPartialTick(false));
            return;
        }
        // Слеза потрачена — ждёт сна: тёмный значок и «Zz»
        if (tear && left < 0) {
            SmithUi.slot(g, x, y, x + 20, y + 20, false);
            g.fill(x + 2, y + 2, x + 18, y + 18, darker(color));
            int zw = mc.font.width("Zz");
            g.drawString(mc.font, "Zz", x + 10 - zw / 2, y + 6, 0xFFFFFFFF, true);
            g.drawString(mc.font, Component.translatable("ability.immersivesmithing." + m.getSerializedName()),
                    x + 23, y + 6, 0xFF909090, true);
            return;
        }
        // рамка и заливка цветом жидкости
        SmithUi.slot(g, x, y, x + 20, y + 20, left <= 0);
        g.fill(x + 2, y + 2, x + 18, y + 18, left > 0 ? darker(color) : color);
        if (left > 0) {
            // перезарядка: светлая часть растёт снизу вверх
            int h = Math.round(16 * (1 - Math.min(1, left / (float) Math.max(1, total))));
            g.fill(x + 2, y + 18 - h, x + 18, y + 18, color);
        }
        String label;
        if (left > 0) {
            int sec = (left + 19) / 20;
            label = sec >= 60 ? (sec + 59) / 60 + "m" : sec + "s";
        } else {
            label = tear ? "✔" : KEY.getTranslatedKeyMessage().getString();
        }
        int w = mc.font.width(label);
        g.drawString(mc.font, label, x + 10 - w / 2, y + 6, 0xFFFFFFFF, true);
        g.drawString(mc.font, Component.translatable("ability.immersivesmithing." + m.getSerializedName()),
                x + 23, y + 6, left > 0 ? 0xFF909090 : 0xFFE8E0B0, true);
    }

    /** Значок, пока способность действует: яркий, с золотой рамкой, и оставшееся время «12.3». */
    private static void renderActive(GuiGraphics g, Minecraft mc, Medium m, int x, int y, int color, float ticks) {
        SmithUi.slot(g, x, y, x + 20, y + 20, true);
        g.fill(x + 2, y + 2, x + 18, y + 18, color);
        String label = String.format(java.util.Locale.ROOT, "%.1f", Math.max(0, ticks) / 20.0F);
        int w = mc.font.width(label);
        // длинное число («12.5») не влезает в 16 пикселей — уменьшить
        float k = w > 16 ? 16.0F / w : 1.0F;
        g.pose().pushPose();
        g.pose().translate(x + 10, y + 10, 0);
        g.pose().scale(k, k, 1);
        g.drawString(mc.font, label, -w / 2, -4, 0xFFFFFFFF, true);
        g.pose().popPose();
        g.drawString(mc.font, Component.translatable("ability.immersivesmithing." + m.getSerializedName()),
                x + 23, y + 6, 0xFFFFD040, true);
    }

    private static int darker(int argb) {
        int r = (argb >> 16 & 0xFF) / 3, gg = (argb >> 8 & 0xFF) / 3, b = (argb & 0xFF) / 3;
        return 0xFF000000 | r << 16 | gg << 8 | b;
    }
}

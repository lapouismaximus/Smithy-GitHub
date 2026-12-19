package com.immersivesmithing.client.armor;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.item.SmithedArmorItem;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

/**
 * Второй слой скина (шляпа, куртка, рукава, штанины) лежит в 0,25–0,5 пикселя от тела — там же, где грани кованой
 * брони, и пробивался сквозь неё мерцанием. Под надетой кованой бронёй этот слой не рисуется: шлем прячет шляпу,
 * нагрудник — куртку и рукава, поножи — штанины. Видимость частей ванильный рендер сам восстанавливает каждый кадр
 * (по настройкам скина), так что снимать её обратно не нужно.
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID, value = Dist.CLIENT)
public final class SkinLayerHider {
    private SkinLayerHider() {}

    private static boolean smithed(Player player, EquipmentSlot slot) {
        return player.getItemBySlot(slot).getItem() instanceof SmithedArmorItem;
    }

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        Player player = event.getEntity();
        PlayerModel<?> model = event.getRenderer().getModel();
        if (smithed(player, EquipmentSlot.HEAD)) model.hat.visible = false;
        if (smithed(player, EquipmentSlot.CHEST)) {
            model.jacket.visible = false;
            model.leftSleeve.visible = false;
            model.rightSleeve.visible = false;
        }
        if (smithed(player, EquipmentSlot.LEGS)) {
            model.leftPants.visible = false;
            model.rightPants.visible = false;
        }
    }
}

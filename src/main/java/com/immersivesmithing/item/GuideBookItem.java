package com.immersivesmithing.item;

import com.immersivesmithing.ImmersiveSmithing;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Кузнечная книга: ПКМ — открыть свою книгу Patchouli. Книг три, по металлам: железо (основы), мифрил, адамантий;
 * в конце каждой — как сделать следующую.
 */
public class GuideBookItem extends Item {
    /** Книга железа — та, что выдают при первом входе. */
    public static final ResourceLocation BOOK = ImmersiveSmithing.id("smithing_guide");
    public static final ResourceLocation MITHRIL_BOOK = ImmersiveSmithing.id("mithril_guide");
    public static final ResourceLocation ADAMANTIUM_BOOK = ImmersiveSmithing.id("adamantium_guide");

    public final ResourceLocation book;

    public GuideBookItem(ResourceLocation book, Properties properties) {
        super(properties);
        this.book = book;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer sp) vazkii.patchouli.api.PatchouliAPI.get().openBookGUI(sp, book);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}

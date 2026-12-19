package com.immersivesmithing.smithing;

import com.immersivesmithing.registry.ModItems;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Лом — то, что остаётся от металла, прогоревшего в горне или треснувшего при закалке. Лом своего металла:
 * железный, мифриловый или адамантиевый. Прогоревший лом остаётся на углях раскалённым и остывает, как любой
 * металл; в горн его не кладут, и больше с ним пока ничего не сделать.
 */
public final class Scrap {
    private Scrap() {}

    /** Лом того же металла, что и погибшая деталь (заготовка, поковка); всё не мифриловое и не адамантиевое — железо. */
    public static ItemStack from(ItemStack metal) {
        // металл — по самому предмету или по данным поковки (материал заготовки), а не только по слитку
        return new ItemStack(of(Alloy.of(metal)));
    }

    /**
     * Что остаётся на углях от металла, прогоревшего в горне: мелочь — маленькая заготовка, поковка из неё,
     * навершие меча и клин — сгорает без следа (EMPTY), остальное — лом своего металла.
     */
    public static ItemStack burnt(ItemStack metal) {
        if (Blanks.isSmall(metal.getItem())) return ItemStack.EMPTY;
        WorkpieceData data = metal.get(com.immersivesmithing.registry.ModDataComponents.WORKPIECE.get());
        if (data != null && Blanks.isSmall(data.material())) return ItemStack.EMPTY;
        ItemStack polished = ToolParts.polishedView(metal); // нешлифованная деталь — роль по шлифованной
        ToolParts.Role role = ToolParts.role(polished.isEmpty() ? metal : polished);
        if (role == ToolParts.Role.POMMEL || role == ToolParts.Role.WEDGE) return ItemStack.EMPTY;
        return from(metal);
    }

    /**
     * Что остаётся от детали, треснувшей при закалке: навершие меча и клин — мелочь, от них пыль (у железа —
     * самородок, как при подметании), от остального — лом.
     */
    public static ItemStack cracked(ItemStack part) {
        ToolParts.Role role = ToolParts.role(part);
        if (role == ToolParts.Role.POMMEL || role == ToolParts.Role.WEDGE) {
            Item dust = dust(Alloy.of(part));
            return new ItemStack(dust != null ? dust : net.minecraft.world.item.Items.IRON_NUGGET);
        }
        return from(part);
    }

    public static Item of(Alloy alloy) {
        return switch (alloy) {
            case MITHRIL -> ModItems.MITHRIL_SCRAP.get();
            case ADAMANTIUM -> ModItems.ADAMANTIUM_SCRAP.get();
            case IRON -> ModItems.IRON_SCRAP.get();
        };
    }

    public static boolean is(ItemStack stack) {
        return stack.is(ModItems.IRON_SCRAP.get()) || stack.is(ModItems.MITHRIL_SCRAP.get())
                || stack.is(ModItems.ADAMANTIUM_SCRAP.get());
    }

    /** Металлическая пыль со шлифовки (у железа её нет — вместо неё самородок); null — нет. */
    @org.jetbrains.annotations.Nullable
    public static Item dust(Alloy alloy) {
        return switch (alloy) {
            case MITHRIL -> ModItems.MITHRIL_DUST.get();
            case ADAMANTIUM -> ModItems.ADAMANTIUM_DUST.get();
            case IRON -> null;
        };
    }

    public static boolean isDust(ItemStack stack) {
        return stack.is(ModItems.MITHRIL_DUST.get()) || stack.is(ModItems.ADAMANTIUM_DUST.get());
    }

    /** Сколько четвертей слитка даёт при переплавке: лом — половину слитка, пыль — четверть. */
    public static int quarters(ItemStack stack) {
        return (is(stack) ? 2 : isDust(stack) ? 1 : 0) * stack.getCount();
    }
}

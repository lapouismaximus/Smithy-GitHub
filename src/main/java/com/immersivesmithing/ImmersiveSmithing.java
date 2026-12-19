package com.immersivesmithing;

import com.immersivesmithing.registry.ModBlockEntities;
import com.immersivesmithing.registry.ModBlocks;
import com.immersivesmithing.registry.ModCreativeTabs;
import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.registry.ModRecipes;
import com.immersivesmithing.registry.ModParticles;
import com.immersivesmithing.registry.ModSounds;
import com.immersivesmithing.station.AnvilStation;
import com.mojang.logging.LogUtils;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

@Mod(ImmersiveSmithing.MODID)
public class ImmersiveSmithing {
    public static final String MODID = "immersivesmithing";
    public static final Logger LOGGER = LogUtils.getLogger();

    public ImmersiveSmithing(IEventBus modEventBus, ModContainer modContainer) {
        ModDataComponents.DATA_COMPONENTS.register(modEventBus);
        com.immersivesmithing.registry.ModArmorMaterials.ARMOR_MATERIALS.register(modEventBus);
        ModBlocks.BLOCKS.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        ModRecipes.RECIPE_TYPES.register(modEventBus);
        ModRecipes.RECIPE_SERIALIZERS.register(modEventBus);
        ModBlockEntities.BLOCK_ENTITY_TYPES.register(modEventBus);
        ModSounds.SOUND_EVENTS.register(modEventBus);
        ModCreativeTabs.CREATIVE_TABS.register(modEventBus);
        ModParticles.PARTICLE_TYPES.register(modEventBus);
        com.immersivesmithing.advancement.SmithingAdvancements.TRIGGERS.register(modEventBus);
        modEventBus.addListener(this::commonSetup);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            AnvilStation.register();
            com.immersivesmithing.station.AssemblyStation.register();
            com.immersivesmithing.station.MortarStation.register();
            com.immersivesmithing.station.CrucibleStation.register();
        });
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}

package com.awa.simurailderail.registry;

import com.awa.simurailderail.SimurailDerailToggle;
import com.awa.simurailderail.block.AutopilotConsoleBlock;
import com.awa.simurailderail.block.AutopilotConsoleBlockEntity;
import com.simibubi.create.AllCreativeModeTabs;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

public final class ModRegistry {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(SimurailDerailToggle.MOD_ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(SimurailDerailToggle.MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
        DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, SimurailDerailToggle.MOD_ID);

    public static final DeferredBlock<AutopilotConsoleBlock> AUTOPILOT_CONSOLE_BLOCK = BLOCKS.register(
        "autopilot_console",
        () -> new AutopilotConsoleBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.METAL)
            .strength(3.0F, 6.0F)
            .sound(SoundType.NETHERITE_BLOCK)
            .requiresCorrectToolForDrops()
            .lightLevel(state -> state.getValue(AutopilotConsoleBlock.ACTIVE) ? 6 : 0))
    );

    public static final DeferredItem<BlockItem> AUTOPILOT_CONSOLE_ITEM = ITEMS.registerSimpleBlockItem(
        "autopilot_console",
        AUTOPILOT_CONSOLE_BLOCK
    );

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AutopilotConsoleBlockEntity>> AUTOPILOT_CONSOLE_BE =
        BLOCK_ENTITIES.register(
            "autopilot_console",
            () -> BlockEntityType.Builder.of(AutopilotConsoleBlockEntity::new, AUTOPILOT_CONSOLE_BLOCK.get()).build(null)
        );

    private static volatile boolean registeredIntoSimulatedSection = false;

    private ModRegistry() {}

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        modBus.addListener(ModRegistry::onCommonSetup);
        modBus.addListener(ModRegistry::onBuildCreativeTab);
    }

    @SuppressWarnings("unchecked")
    private static void onCommonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            try {
                Class<?> simReg = Class.forName("dev.simulated_team.simulated.registrate.SimulatedRegistrate");
                Field itemToSectionField = simReg.getField("ITEM_TO_SECTION");
                Field tabItemsField = simReg.getField("TAB_ITEMS");
                Map<ResourceLocation, ResourceLocation> itemToSection =
                    (Map<ResourceLocation, ResourceLocation>) itemToSectionField.get(null);
                List<Supplier<Item>> tabItems = (List<Supplier<Item>>) tabItemsField.get(null);

                ResourceLocation consoleId = ResourceLocation.fromNamespaceAndPath(
                    SimurailDerailToggle.MOD_ID, "autopilot_console"
                );
                ResourceLocation remoteId = ResourceLocation.fromNamespaceAndPath("simurail", "remote_controller");
                ResourceLocation simurailSection = itemToSection.get(remoteId);
                if (simurailSection == null) {
                    simurailSection = ResourceLocation.fromNamespaceAndPath("simurail", "simurail");
                }
                itemToSection.put(consoleId, simurailSection);
                tabItems.add(AUTOPILOT_CONSOLE_ITEM::get);
                registeredIntoSimulatedSection = true;
                SimurailDerailToggle.LOGGER.info("Registered autopilot_console into Simurail creative tab section {}", simurailSection);
            } catch (Throwable t) {
                SimurailDerailToggle.LOGGER.debug("SimulatedRegistrate section hook not active, using fallback creative tab event: {}", t.toString());
            }
        });
    }

    private static void onBuildCreativeTab(BuildCreativeModeTabContentsEvent event) {
        ResourceLocation tabLoc = event.getTabKey().location();
        if (!registeredIntoSimulatedSection && "simulated".equals(tabLoc.getNamespace())) {
            event.accept(AUTOPILOT_CONSOLE_ITEM.get());
            return;
        }
        // Fallback: also visible in Create Base tab only if Simulated mod wasn't present to display Simurail section
        if (!registeredIntoSimulatedSection && event.getTabKey().equals(AllCreativeModeTabs.BASE_CREATIVE_TAB.getKey())) {
            event.accept(AUTOPILOT_CONSOLE_ITEM.get());
        }
    }
}

package com.example.gtaddon;

import net.minecraft.client.renderer.block.statemap.StateMapperBase;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.ColorHandlerEvent;
import net.minecraftforge.client.event.ModelBakeEvent;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;

import gregtech.client.renderer.look.FacadeItemModel;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/** The client's half of the drawing fixtures: the blocks' item models and item colours. */
@Mod.EventBusSubscriber(modid = FixtureAddon.MODID, value = Side.CLIENT)
public final class FixtureClient {

    private FixtureClient() {}

    /** An addon's own state mapper, set as its block is registered. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void mapRegisteredPipe(RegistryEvent.Register<Block> event) {
        ownModel(FixtureDrawing.mappedPipe);
    }

    private static void ownModel(Block pipe) {
        // not the block's own name: a pipe has no block state properties, so that is where the game maps it by itself
        ModelResourceLocation location = new ModelResourceLocation(
                new ResourceLocation(FixtureAddon.MODID, "tinted"), "normal");
        ModelLoader.setCustomStateMapper(pipe, new StateMapperBase() {

            @Override
            protected ModelResourceLocation getModelResourceLocation(IBlockState state) {
                return location;
            }
        });
    }

    @SubscribeEvent
    public static void colourPaintedPipe(ColorHandlerEvent.Block event) {
        event.getBlockColors().registerBlockColorHandler(
                (state, world, pos, tintIndex) -> FixturePipeProbe.PAINT, FixtureDrawing.paintedPipe);
    }

    @SubscribeEvent
    public static void registerModels(ModelRegistryEvent event) {
        FixtureDrawing.timePipe.onModelRegister();
        FixtureDrawing.tagPipe.onModelRegister();
        FixtureDrawing.undescribedPipe.onModelRegister();
        FixtureDrawing.beamPipe.onModelRegister();
        FixtureDrawing.brokenPipe.onModelRegister();
        ownModel(FixtureDrawing.bakedPipe);
        for (Block block : new Block[] {FixtureDrawing.tinted, FixtureDrawing.liveTinted, FixtureDrawing.broken}) {
            ModelLoader.setCustomModelResourceLocation(Item.getItemFromBlock(block), 0,
                    new ModelResourceLocation(block.getRegistryName(), "normal"));
        }
        Item variant = Item.getItemFromBlock(FixtureDrawing.variant);
        variant.addPropertyOverride(new ResourceLocation(FixtureAddon.MODID, "variant"),
                (stack, world, holder) -> stack.hasTagCompound() ? stack.getTagCompound().getInteger("variant") : 0);
        ModelLoader.setCustomModelResourceLocation(variant, 0,
                new ModelResourceLocation(FixtureDrawing.variant.getRegistryName(), "inventory"));
    }

    @SubscribeEvent
    public static void breakModels(ModelBakeEvent event) {
        ModelResourceLocation location = new ModelResourceLocation(FixtureDrawing.broken.getRegistryName(), "normal");
        event.getModelRegistry().putObject(location, new BrokenModel(event.getModelRegistry().getObject(location)));
    }

    @SubscribeEvent
    public static void registerItemColours(ColorHandlerEvent.Item event) {
        event.getItemColors().registerItemColorHandler(
                (stack, tintIndex) -> stack.hasTagCompound() ? stack.getTagCompound().getInteger("colour") : 0xFFFFFF,
                FixtureDrawing.tinted);
        event.getItemColors().registerItemColorHandler(
                (stack, tintIndex) -> FixtureClock.colour, FixtureDrawing.liveTinted);
    }

    /** The plate of a block as a facade on that side shows it, for an addon that draws covers of its own. */
    public static List<BakedQuad> facadePlate(ItemStack block, EnumFacing side) {
        return FacadeItemModel.INSTANCE.plate(block, side, 2.0 / 16, null, null);
    }

    /** A model whose quads as an item cannot be had. */
    private static final class BrokenModel extends BakedModelWrapper<IBakedModel> {

        BrokenModel(IBakedModel model) {
            super(model);
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable IBlockState state, @Nullable EnumFacing side, long rand) {
            if (state == null) throw new IllegalStateException("fixture model fails");
            return super.getQuads(state, side, rand);
        }
    }
}

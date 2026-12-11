package gregtech.integration.jei.multiblock;

import gregtech.api.GTValues;
import gregtech.api.metatileentity.multiblock.MultiblockControllerBase;
import gregtech.api.mui.GTGuiTextures;
import gregtech.api.util.GTLog;
import java.util.LinkedList;
import java.util.List;
import java.util.stream.Collectors;
import mezz.jei.api.IGuiHelper;
import mezz.jei.api.IJeiHelpers;
import mezz.jei.api.IModRegistry;
import mezz.jei.api.gui.IDrawable;
import mezz.jei.api.gui.IRecipeLayout;
import mezz.jei.api.ingredients.IIngredients;
import mezz.jei.api.recipe.IRecipeCategory;
import mezz.jei.gui.recipes.RecipeLayout;
import net.minecraft.client.resources.I18n;
import org.jetbrains.annotations.NotNull;

public class MultiblockInfoCategory implements IRecipeCategory<MultiblockInfoRecipeWrapper> {

    public static final String UID = String.format("%s.multiblock_info", GTValues.MODID);

    private final IDrawable background;
    private final IDrawable icon;
    private final IGuiHelper guiHelper;

    public MultiblockInfoCategory(IJeiHelpers helpers) {
        this.guiHelper = helpers.getGuiHelper();
        this.background = this.guiHelper.createBlankDrawable(176, 186);
        PreviewLifecycle.register();
        this.icon = guiHelper
                .drawableBuilder(GTGuiTextures.MULTIBLOCK_CATEGORY.location, 0, 0, 16, 16)
                .setTextureSize(16, 16)
                .build();
    }

    public static final List<MultiblockControllerBase> REGISTER = new LinkedList<>();

    public static void registerMultiblock(MultiblockControllerBase controllerBase) {
        REGISTER.add(controllerBase);
    }

    public static void registerRecipes(IModRegistry registry) {
        registry.addRecipes(
                REGISTER.stream()
                        .filter(controller ->
                                !gregtech.api.definition.MultiblockPreviews.isHidden(controller.metaTileEntityId))
                        .map(MultiblockInfoCategory::createWrapper)
                        .collect(Collectors.toList()),
                UID);
    }

    private static MultiblockInfoRecipeWrapper createWrapper(MultiblockControllerBase controller) {
        if (controller.supportsPreviewEditing()) {
            try {
                return new EditableMultiblockInfoRecipeWrapper(controller);
            } catch (RuntimeException exception) {
                GTLog.logger.warn(
                        "Using the read-only multiblock preview for {}", controller.metaTileEntityId, exception);
            }
        }
        return new MultiblockInfoRecipeWrapper(controller);
    }

    @NotNull
    @Override
    public String getUid() {
        return UID;
    }

    @NotNull
    @Override
    public String getTitle() {
        return I18n.format("gregtech.multiblock.title");
    }

    @NotNull
    @Override
    public String getModName() {
        return GTValues.MODID;
    }

    @NotNull
    @Override
    public IDrawable getBackground() {
        return background;
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public void setRecipe(
            @NotNull IRecipeLayout recipeLayout,
            MultiblockInfoRecipeWrapper recipeWrapper,
            @NotNull IIngredients ingredients) {
        recipeWrapper.setRecipeLayout((RecipeLayout) recipeLayout, this.guiHelper);
    }
}

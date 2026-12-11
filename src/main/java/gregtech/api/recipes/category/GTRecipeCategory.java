package gregtech.api.recipes.category;

import gregtech.api.recipes.RecipeMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnmodifiableView;

public final class GTRecipeCategory {

    private static final Map<String, GTRecipeCategory> categories = new Object2ObjectOpenHashMap<>();

    private final String modid;
    private final String name;
    private final String uniqueID;
    private final String translationKey;
    private final RecipeMap<?> recipeMap;
    private Object icon;
    private boolean sortToBack;

    /**
     * Create a GTRecipeCategory
     *
     * @param modid          the mod id of the category
     * @param categoryName   the name of the category
     * @param translationKey the translation key of the category.
     * @param recipeMap      the recipemap that accepts this category
     * @return the new category
     */
    @NotNull
    public static GTRecipeCategory create(
            @NotNull String modid,
            @NotNull String categoryName,
            @NotNull String translationKey,
            @NotNull RecipeMap<?> recipeMap) {
        // keyed by modid.name: the same name from another mod is another category
        return categories.computeIfAbsent(
                modid + '.' + categoryName,
                (k) -> new GTRecipeCategory(modid, categoryName, translationKey, recipeMap));
    }

    /**
     * @param categoryName the unique id ({@code modid.name}) of the category, or its bare name
     * @return the category with that unique id, else a category with that name
     */
    @Nullable
    public static GTRecipeCategory getByName(@NotNull String categoryName) {
        GTRecipeCategory category = categories.get(categoryName);
        if (category != null) return category;
        for (GTRecipeCategory candidate : categories.values()) {
            if (candidate.getName().equals(categoryName)) return candidate;
        }
        return null;
    }

    /**
     * @return all of the GTRecipeCategory instances
     */
    public static @NotNull @UnmodifiableView Collection<GTRecipeCategory> getCategories() {
        return Collections.unmodifiableCollection(categories.values());
    }

    private GTRecipeCategory(
            @NotNull String modid,
            @NotNull String name,
            @NotNull String translationKey,
            @NotNull RecipeMap<?> recipeMap) {
        this.modid = modid;
        this.name = name;
        this.uniqueID = modid + '.' + this.name;
        this.translationKey = translationKey;
        this.recipeMap = recipeMap;
    }

    @NotNull
    public String getName() {
        return this.name;
    }

    @NotNull
    public String getModid() {
        return this.modid;
    }

    @NotNull
    public String getUniqueID() {
        return this.uniqueID;
    }

    @NotNull
    public String getTranslationKey() {
        return this.translationKey;
    }

    @NotNull
    public RecipeMap<?> getRecipeMap() {
        return this.recipeMap;
    }

    /**
     * The icon can be an {@link net.minecraft.item.ItemStack}, a ModularUI 2
     * {@link com.cleanroommc.modularui.drawable.UITexture} such as a {@link gregtech.api.mui.GTGuiTextures} icon, drawn
     * 18 by 18 from its whole image, or any other format supported by JEI.
     *
     * @param icon the icon to use as a JEI category
     * @return this
     */
    public @NotNull GTRecipeCategory jeiIcon(@Nullable Object icon) {
        this.icon = icon;
        return this;
    }

    @Nullable
    public Object getJEIIcon() {
        return this.icon;
    }

    /**
     * @param sortToBack if the category should be at the end of the JEI category list
     * @return this
     */
    public @NotNull GTRecipeCategory jeiSortToBack(boolean sortToBack) {
        this.sortToBack = sortToBack;
        return this;
    }

    public boolean shouldSortToBackJEI() {
        return sortToBack;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;

        GTRecipeCategory that = (GTRecipeCategory) o;

        return getUniqueID().equals(that.getUniqueID());
    }

    @Override
    public int hashCode() {
        return getUniqueID().hashCode();
    }

    @NotNull
    @Override
    public String toString() {
        return "GTRecipeCategory{" + uniqueID + '}';
    }
}

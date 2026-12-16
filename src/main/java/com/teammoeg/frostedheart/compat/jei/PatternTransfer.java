package com.teammoeg.frostedheart.compat.jei;

import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.bootstrap.common.FHMenuTypes;
import com.teammoeg.frostedheart.content.town.pattern.PatternFillPacket;
import com.teammoeg.frostedheart.content.town.pattern.PatternWorkbenchMenu;
import java.util.Optional;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.transfer.*;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.crafting.Recipe;

/** Ghost transfers do not require the player to own each ingredient. */
record PatternTransfer<R extends Recipe<?>>(RecipeType<R> type, IRecipeTransferHandlerHelper helper)
        implements IRecipeTransferHandler<PatternWorkbenchMenu, R> {
    static <R extends Recipe<?>> void register(IRecipeTransferRegistration reg, RecipeType<R> type) {
        reg.addRecipeTransferHandler(new PatternTransfer<>(type, reg.getTransferHelper()), type);
    }
    public Class<PatternWorkbenchMenu> getContainerClass() { return PatternWorkbenchMenu.class; }
    public Optional<MenuType<PatternWorkbenchMenu>> getMenuType() { return Optional.of(FHMenuTypes.PATTERN_WORKBENCH.get()); }
    public RecipeType<R> getRecipeType() { return type; }
    public IRecipeTransferError transferRecipe(PatternWorkbenchMenu menu, R recipe, IRecipeSlotsView slots,
            Player player, boolean max, boolean transfer) {
        if (!recipe.canCraftInDimensions(3, 3) || recipe.getIngredients().isEmpty()
                || player.level().getRecipeManager().byKey(recipe.getId()).isEmpty()) return helper.createInternalError();
        if (transfer) FHNetwork.INSTANCE.sendToServer(new PatternFillPacket(menu.containerId, recipe.getId()));
        return null;
    }
}

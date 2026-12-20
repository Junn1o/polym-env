package com.junnio.search.client;

//? if >=1.21.11 {
import com.junnio.mixin.client.AbstractContainerScreenAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

// Small spyglass button in the top right corner of the inventory, beside the
// "Crafting" label, that opens the search screen.
public final class SearchButton extends AbstractButton {
    private static final int SIZE = 18;
    private static final ItemStack ICON = new ItemStack(Items.SPYGLASS);
    private final InventoryScreen inventory;

    public SearchButton(InventoryScreen inventory) {
        super(0, 0, SIZE, SIZE, Component.translatable("polym-env.search.button"));
        this.inventory = inventory;
        setTooltip(Tooltip.create(Component.translatable("polym-env.search.button.tooltip")));
        follow();
    }

    public void follow() {
        AbstractContainerScreenAccessor screen = (AbstractContainerScreenAccessor) inventory;
        setPosition(screen.polym$getLeftPos() + screen.polym$getImageWidth() - SIZE - 4, screen.polym$getTopPos() + 4);
    }

    @Override
    public void onPress(InputWithModifiers input) {
        Minecraft.getInstance().setScreen(new ChestSearchScreen(inventory));
    }

    @Override
    protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        renderDefaultSprite(graphics);
        graphics.renderItem(ICON, getX() + 1, getY() + 1);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
//?}

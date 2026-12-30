package pl.offhandbind;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import org.lwjgl.glfw.GLFW;
import pl.offhandbind.mixin.ContainerScreenAccessor;
import pl.offhandbind.mixin.RecipeBookAccessor;
import pl.offhandbind.mixin.RecipeBookScreenAccessor;

public class OffhandBind implements ClientModInitializer {
    // Numer "przycisku" oznaczajacy druga reke przy kliknieciu typu SWAP
    private static final int OFFHAND = 40;
    private static KeyMapping swapKey;

    @Override
    public void onInitializeClient() {
        swapKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.offhandbind.swap", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_PAGE_DOWN, "category.offhandbind"));

        // Bez otwartego GUI
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (swapKey.consumeClick()) {
                if (client.player != null && !client.player.isSpectator()) {
                    sendSwapPacket(client);
                }
            }
        });

        // Z otwartym GUI (tu zwykle bindy nie dzialaja, wiec lapiemy zdarzenia ekranu)
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            ScreenKeyboardEvents.allowKeyPress(screen).register((current, key, scancode, modifiers) -> {
                if (!swapKey.matches(key, scancode) || isTyping(current)) return true;
                return !swapInScreen(client, current);
            });
            ScreenMouseEvents.allowMouseClick(screen).register((current, mouseX, mouseY, button) -> {
                if (!swapKey.matchesMouse(button)) return true;
                return !swapInScreen(client, current);
            });
        });
    }

    /** Zwraca true, jesli zamiana zostala wykonana. */
    private static boolean swapInScreen(Minecraft client, Screen screen) {
        if (client.player == null || client.gameMode == null || client.player.isSpectator()) return false;

        if (screen instanceof AbstractContainerScreen<?> container
                && !(screen instanceof CreativeModeInventoryScreen)) {
            // Najpierw slot pod kursorem, a jesli go nie ma, to przedmiot trzymany w rece
            Slot target = ((ContainerScreenAccessor) container).offhandbind$getHoveredSlot();
            if (target == null) {
                for (Slot slot : container.getMenu().slots) {
                    if (slot.container == client.player.getInventory()
                            && slot.getContainerSlot() == client.player.getInventory().selected) {
                        target = slot;
                        break;
                    }
                }
            }
            if (target != null) {
                client.gameMode.handleInventoryMouseClick(
                        container.getMenu().containerId, target.index, OFFHAND, ClickType.SWAP, client.player);
                return true;
            }
        }

        sendSwapPacket(client);
        return true;
    }

    private static void sendSwapPacket(Minecraft client) {
        client.player.connection.send(new ServerboundPlayerActionPacket(
                ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ZERO, Direction.DOWN));
    }

    /** Nie przechwytujemy klawisza, gdy gracz pisze w polu tekstowym. */
    private static boolean isTyping(Screen screen) {
        if (screen.getFocused() instanceof EditBox box && box.canConsumeInput()) return true;
        for (GuiEventListener child : screen.children()) {
            if (child instanceof EditBox box && box.canConsumeInput()) return true;
        }
        if (screen instanceof RecipeBookScreenAccessor recipeScreen) {
            EditBox search = ((RecipeBookAccessor) recipeScreen.offhandbind$getRecipeBook()).offhandbind$getSearchBox();
            return search != null && search.canConsumeInput();
        }
        return false;
    }
}

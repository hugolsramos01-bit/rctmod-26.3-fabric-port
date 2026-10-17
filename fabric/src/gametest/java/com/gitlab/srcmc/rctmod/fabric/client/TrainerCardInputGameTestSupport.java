package com.gitlab.srcmc.rctmod.fabric.client;

import java.lang.reflect.Field;

import com.gitlab.srcmc.rctmod.client.screens.TrainerCardScreen;
import com.gitlab.srcmc.rctmod.client.screens.widgets.TrainerDataWidget;
import com.gitlab.srcmc.rctmod.client.screens.widgets.PlayerInfoWidget;
import com.gitlab.srcmc.rctmod.client.screens.widgets.TrainerListWidget;
import com.gitlab.srcmc.rctmod.client.screens.widgets.controls.CycleButton;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;

/** Focused input regression checks for the live trainer card screen. */
public final class TrainerCardInputGameTestSupport {
    private TrainerCardInputGameTestSupport() {}

    public static void assertCardInteractions(ClientGameTestContext context, TrainerCardScreen screen) {
        context.computeOnClient(client -> {
            if (client.gui.screen() != screen) {
                throw new AssertionError("Trainer card must be open before its input regression checks");
            }

            var playerInfo = fieldValue(screen, TrainerCardScreen.class, "playerInfo");
            var trainerList = (TrainerListWidget) fieldValue(playerInfo, PlayerInfoWidget.class, "trainerList");
            var typeButton = (CycleButton<?>) fieldValue(playerInfo, PlayerInfoWidget.class, "trainerTypeButton");
            if (trainerList.size() == 0) {
                throw new AssertionError("Trainer card input test needs a populated trainer list");
            }
            assertCountsAvoidScrollbar(trainerList);
            assertLastEntryFullyVisible(trainerList);

            // A secondary click over a real control must not trigger the card's empty-area close shortcut.
            click(screen, typeButton.getX() + typeButton.getWidth() / 2.0,
                    typeButton.getY() + typeButton.getHeight() / 2.0, InputConstants.MOUSE_BUTTON_RIGHT);
            assertOpen(client.gui.screen(), screen, "right-clicking the trainer type button");

            trainerList.setScrollAmount(0);
            double scrollbarX = trainerList.getX() + trainerList.getWidth() - trainerList.scrollbarWidth() / 2.0;
            double thumbTopY = trainerList.scrollBarY() + 2;
            click(screen, scrollbarX, thumbTopY, InputConstants.MOUSE_BUTTON_LEFT);
            assertOpen(client.gui.screen(), screen, "left-clicking the trainer list scrollbar");
            if (!trainerList.visible) {
                throw new AssertionError("Clicking the trainer list scrollbar selected a trainer entry");
            }
            screen.mouseReleased(mouseEvent(scrollbarX, thumbTopY, InputConstants.MOUSE_BUTTON_LEFT));
            trainerList.setScrollAmount(0);

            double beforeWheel = trainerList.getScrollAmount();
            double listX = trainerList.getX() + trainerList.getWidth() / 2.0;
            double listY = trainerList.getY() + trainerList.getHeight() / 2.0;
            boolean wheelHandled = screen.mouseScrolled(listX, listY, 0, -1);
            double afterWheel = trainerList.getScrollAmount();
            if (!wheelHandled || afterWheel <= beforeWheel) {
                throw new AssertionError("Mouse wheel over the trainer list did not advance its scroll position");
            }
            assertOpen(client.gui.screen(), screen, "scrolling the trainer list");

            // Start at the top of the scrollbar thumb and move it down. In 26.3 the scroll area places
            // the hit target inside its widget bounds, ending at getX() + getWidth().
            trainerList.setScrollAmount(0);
            double beforeDrag = trainerList.getScrollAmount();
            click(screen, scrollbarX, thumbTopY, InputConstants.MOUSE_BUTTON_LEFT);
            assertOpen(client.gui.screen(), screen, "pressing the trainer list scrollbar");
            screen.mouseDragged(mouseEvent(scrollbarX, thumbTopY + 16, InputConstants.MOUSE_BUTTON_LEFT), 0, 16);
            screen.mouseReleased(mouseEvent(scrollbarX, thumbTopY + 16, InputConstants.MOUSE_BUTTON_LEFT));
            if (trainerList.getScrollAmount() <= beforeDrag) {
                throw new AssertionError("Dragging and releasing the trainer list scrollbar did not change its scroll position");
            }
            assertOpen(client.gui.screen(), screen, "dragging and releasing the trainer list scrollbar");
            if (!trainerList.visible) {
                throw new AssertionError("Dragging the trainer list scrollbar selected a trainer entry");
            }

            // Keep the card in the same state for the graph and battle checks that follow this helper.
            trainerList.setScrollAmount(0);
            var trainerTypeCount = ((java.util.List<?>) fieldValue(playerInfo, PlayerInfoWidget.class, "trainerTypes")).size();
            int previousTypeIndex = typeButton.getIndex();
            click(screen, typeButton.getX() + typeButton.getWidth() / 2.0,
                    typeButton.getY() + typeButton.getHeight() / 2.0, InputConstants.MOUSE_BUTTON_LEFT);
            assertOpen(client.gui.screen(), screen, "left-clicking the trainer type button");
            if (trainerTypeCount > 1 && typeButton.getIndex() == previousTypeIndex) {
                throw new AssertionError("Left-clicking the trainer type button did not change its selection");
            }

            var emptyX = 1.0;
            var emptyY = 1.0;
            boolean closedByEmptyRightClick = screen.mouseClicked(
                mouseEvent(emptyX, emptyY, InputConstants.MOUSE_BUTTON_RIGHT), false);
            if (!closedByEmptyRightClick || client.gui.screen() == screen) {
                throw new AssertionError("Right-clicking empty space no longer closes the trainer card");
            }
            client.setScreenAndShow(screen);
            assertOpen(client.gui.screen(), screen, "reopening the trainer card after its empty-area close check");

            var inventoryEvent = inventoryKeyEvent(client);
            if (!screen.keyPressed(inventoryEvent) || client.gui.screen() == screen) {
                throw new AssertionError("The configured inventory key did not close the trainer card");
            }
            client.setScreenAndShow(screen);
            if (!screen.keyPressed(new KeyEvent(InputConstants.KEY_ESCAPE, InputConstants.KEY_ESCAPE, 0))
                    || client.gui.screen() == screen) {
                throw new AssertionError("Escape did not close the trainer card");
            }
            client.setScreenAndShow(screen);
            assertOpen(client.gui.screen(), screen, "reopening after inventory and Escape close checks");
            return null;
        });
    }

    private static void click(TrainerCardScreen screen, double x, double y, int button) {
        screen.mouseClicked(mouseEvent(x, y, button), false);
    }

    private static MouseButtonEvent mouseEvent(double x, double y, int button) {
        return new MouseButtonEvent(x, y, new MouseButtonInfo(button, 0));
    }

    private static KeyEvent inventoryKeyEvent(Minecraft client) {
        for (int key = 0; key < 512; key++) {
            var event = new KeyEvent(key, key, 0);
            if (client.options.keyInventory.matches(event)) {
                return event;
            }
        }

        throw new AssertionError("Could not find the configured inventory key for the trainer card close check");
    }

    private static void assertOpen(Object actualScreen, TrainerCardScreen expectedScreen, String interaction) {
        if (actualScreen != expectedScreen) {
            throw new AssertionError("Trainer card closed or changed after " + interaction);
        }
    }

    private static void assertCountsAvoidScrollbar(TrainerListWidget trainerList) {
        var pages = (java.util.Map<?, ?>) fieldValue(trainerList, TrainerListWidget.class, "pages");
        var scrollbarLeft = trainerList.getX() + trainerList.getWidth() - trainerList.scrollbarWidth();
        for (var page : pages.values()) {
            for (var entry : (java.util.List<?>) page) {
                var count = (net.minecraft.client.gui.components.StringWidget) fieldValue(
                    entry, entry.getClass(), "count");
                var countRight = trainerList.getX() + trainerList.getInnerPadding()
                    + (count.getX() + count.getWidth()) * TrainerDataWidget.INNER_SCALE;
                if (countRight > scrollbarLeft) {
                    throw new AssertionError("Trainer defeat count overlaps the scrollbar: right="
                        + countRight + ", scrollbarLeft=" + scrollbarLeft);
                }
            }
        }
    }

    private static Field field(Class<?> owner, String name) {
        try {
            var field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Could not access trainer card input test field " + owner.getSimpleName() + "." + name, e);
        }
    }

    static Object fieldValue(Object instance, Class<?> owner, String name) {
        try {
            return field(owner, name).get(instance);
        } catch (IllegalAccessException e) {
            throw new AssertionError("Could not read trainer card input test field " + owner.getSimpleName() + "." + name, e);
        }
    }

    static void assertLastEntryFullyVisible(TrainerListWidget list) {
        var previousScroll = list.getScrollAmount();
        list.setScrollAmount(Double.MAX_VALUE);
        var pages = (java.util.Map<?, ?>) fieldValue(list, TrainerListWidget.class, "pages");
        var entries = (java.util.List<?>) pages.get(list.getPage());
        if (entries == null || entries.isEmpty()) {
            throw new AssertionError("Bottom-row layout check requires populated entries");
        }
        var last = entries.getLast();
        var count = (net.minecraft.client.gui.components.StringWidget) fieldValue(last, last.getClass(), "count");
        var bottom = list.getY() + list.getInnerPadding() - list.getScrollAmount()
            + (count.getY() + count.getHeight()) * TrainerDataWidget.INNER_SCALE;
        var visibleBottom = list.getY() + list.getHeight() - list.getInnerPadding();
        if (bottom > visibleBottom + 0.01) {
            throw new AssertionError("Final trainer row is clipped at maximum scroll: bottom="
                + bottom + ", visibleBottom=" + visibleBottom);
        }
        list.setScrollAmount(previousScroll);
    }
}

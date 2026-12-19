package com.immersivesmithing.client.scene;

import com.immersivesmithing.block.entity.SmithingAnvilBlockEntity;
import com.immersivesmithing.recipe.AnvilForgingRecipe;
import com.pockyl.diegesis.api.client.ScreenOverlay;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/**
 * Интерфейс поверх сцены наковальни. Один класс на оба этапа:
 * <ul>
 *   <li><b>выбор формы</b> ({@code selection = true}) — показывается как модальный оверлей Diegesis:
 *       карточки шаблонов, режимы молота, кнопка «Ковать». Пока он открыт, сцена мышь не получает;</li>
 *   <li><b>ковка</b> ({@code selection = false}) — рисуется поверх сцены из {@link ForgingHud}:
 *       текущий шаблон и металл, кнопка «◀ Форма» (назад к выбору), режимы молота.</li>
 * </ul>
 */
public class AnvilOverlay implements ScreenOverlay {
    private static final int ICON = 24, GAP = 10;
    private static final int CARD = 38, CARD_GAP = 6;
    private static final int ACCENT = 0xFFFFC23A;

    private final AnvilStationBehavior behavior;
    private final boolean selection;

    // Хитбоксы последнего кадра
    private int iconsX, iconsY;
    private int cardsX, cardsY, cardCount;
    private int btnX0, btnY0, btnX1, btnY1;

    public AnvilOverlay(AnvilStationBehavior behavior, boolean selection) {
        this.behavior = behavior;
        this.selection = selection;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Font font = Minecraft.getInstance().font;
        int w = g.guiWidth(), h = g.guiHeight();
        SmithingAnvilBlockEntity anvil = behavior.anvil();
        if (anvil != null && anvil.getMetal() != null) {
            if (selection) renderSelection(g, font, anvil, w, mouseX, mouseY);
            else renderForgingInfo(g, font, anvil, w, mouseX, mouseY);
        }
        iconsY = h - ICON - 22;
        if (!selection) {
            // инструменты — по центру внизу
            int n = Math.max(1, behavior.availableTools().size());
            int total = n * ICON + (n - 1) * 6;
            renderTools(g, font, (w + total) / 2, mouseX, mouseY);
        }
    }

    @Override
    public void onClosed() {
        if (selection) behavior.selectionClosed();
    }

    // ---------- Этап 1: выбор формы ----------

    private void renderSelection(GuiGraphics g, Font font, SmithingAnvilBlockEntity anvil, int w,
                                 int mouseX, int mouseY) {
        List<RecipeHolder<AnvilForgingRecipe>> all = anvil.availableRecipes();
        Optional<RecipeHolder<AnvilForgingRecipe>> target = anvil.getTargetRecipe();

        g.drawCenteredString(font, Component.translatable("screen.immersivesmithing.anvil.choose"), w / 2, 8, ACCENT);
        if (all.isEmpty()) {
            g.drawCenteredString(font, Component.translatable("message.immersivesmithing.no_recipes"), w / 2, 24, 0xFFFFFFFF);
            cardCount = 0;
            return;
        }

        cardCount = all.size();
        int total = cardCount * CARD + (cardCount - 1) * CARD_GAP;
        cardsX = (w - total) / 2;
        cardsY = 22;
        RecipeHolder<AnvilForgingRecipe> hovered = null;
        for (int i = 0; i < cardCount; i++) {
            RecipeHolder<AnvilForgingRecipe> recipe = all.get(i);
            int x = cardsX + i * (CARD + CARD_GAP);
            boolean selected = target.isPresent() && target.get().id().equals(recipe.id());
            boolean hover = inside(mouseX, mouseY, x, cardsY, x + CARD, cardsY + CARD);
            if (hover) hovered = recipe;
            com.immersivesmithing.client.hud.SmithUi.slot(g, x - 1, cardsY - 1, x + CARD + 1, cardsY + CARD + 1, selected || hover);
            g.pose().pushPose();
            g.pose().translate(x + 3, cardsY + 3, 0);
            g.pose().scale(2, 2, 1);
            g.renderItem(recipe.value().result(), 0, 0);
            g.pose().popPose();
        }

        // подпись под карточками: наведённый или выбранный шаблон
        RecipeHolder<AnvilForgingRecipe> shown = hovered != null ? hovered : target.orElse(null);
        int y = cardsY + CARD + 6;
        if (shown != null) {
            AnvilForgingRecipe recipe = shown.value();
            g.drawCenteredString(font, recipe.result().getHoverName(), w / 2, y, 0xFFFFFFFF);
        }

        // кнопка «Ковать»
        Component forge = Component.translatable("screen.immersivesmithing.anvil.forge");
        int bw = font.width(forge) + 24;
        btnX0 = (w - bw) / 2;
        btnY0 = y + 26;
        btnX1 = btnX0 + bw;
        btnY1 = btnY0 + 18;
        button(g, font, forge, mouseX, mouseY, target.isPresent());
    }

    // ---------- Этап 2: ковка ----------

    private void renderForgingInfo(GuiGraphics g, Font font, SmithingAnvilBlockEntity anvil, int w,
                                   int mouseX, int mouseY) {
        Optional<RecipeHolder<AnvilForgingRecipe>> target = anvil.getTargetRecipe();
        Component title = target.isPresent()
                ? target.get().value().result().getHoverName()
                : Component.translatable(anvil.availableRecipes().isEmpty() ? "message.immersivesmithing.no_recipes"
                        : "screen.immersivesmithing.anvil.no_target");
        // температура: можно ли ковать
        float temperature = anvil.getTemperature();
        // температура — шкалой (без цифр); под ней — почему нельзя ковать, если нельзя
        com.immersivesmithing.client.hud.HeatBar.Spec bar = com.immersivesmithing.client.hud.HeatBar.metal(anvil.getAlloy(), temperature,
                com.immersivesmithing.client.hud.HeatBar.forgeMarks(anvil.getAlloy()));
        Component heatLine = null;
        // окалина важнее температуры: пока она есть, удары ничего не делают
        if (anvil.getScale() > 0) {
            heatLine = Component.translatable("hud.immersivesmithing.scale").withColor(0xFFC8925A);
        } else if (!anvil.canForge()) {
            heatLine = Component.translatable("screen.immersivesmithing.anvil.heat_cold").withColor(0xFFFF8070);
        }

        int barW = com.immersivesmithing.client.hud.HeatBar.width(bar, font), barH = com.immersivesmithing.client.hud.HeatBar.height();
        int panelW = Math.max(font.width(title), Math.max(barW, heatLine == null ? 0 : font.width(heatLine))) + 72;
        int x0 = (w - panelW) / 2, y0 = 6, y1 = Math.max(y0 + 26, y0 + 18 + barH + 4 + (heatLine == null ? 0 : 10));
        com.immersivesmithing.client.hud.SmithUi.panel(g, x0, y0, x0 + panelW, y1);
        target.ifPresent(t -> g.renderItem(t.value().result(), x0 + 4, y0 + 3));
        g.drawCenteredString(font, title, w / 2 + 8, y0 + 7, 0xFFFFFFFF);
        com.immersivesmithing.client.hud.HeatBar.draw(g, font, w / 2 + 8 - barW / 2, y0 + 17, bar);
        if (heatLine != null) g.drawCenteredString(font, heatLine, w / 2 + 8, y0 + 18 + barH + 2, 0xFFFFFFFF);

        // кнопка «◀ Форма» — левее панели
        Component back = Component.translatable("screen.immersivesmithing.anvil.back");
        int bw = font.width(back) + 14;
        btnX1 = x0 - 4;
        btnX0 = btnX1 - bw;
        btnY0 = y0;
        btnY1 = y1;
        button(g, font, back, mouseX, mouseY, true);

        if (target.isPresent()) renderRhythm(g, font, anvil, w, y1 + 10);
    }

    // ---------- Шкала ритма ----------

    private static final int BAR_W = 200, BAR_H = 12;
    private static final int RED = 0xC0B03030, YELLOW = 0xC0D0A030, GREEN = 0xD040C040, GREEN_HI = 0xF070FF70;

    /** Под панелью шаблона: итог последнего удара, отклонения и неровности. */
    private void renderRhythm(GuiGraphics g, Font font, SmithingAnvilBlockEntity anvil, int w, int y) {
        // шкалы больше нет — ритм показывает сужающееся кольцо на заготовке (AnvilStationBehavior.renderRing);
        // здесь только итог последнего удара, отклонения и неровности
        int ty = y;
        com.immersivesmithing.smithing.RhythmForging.Zone last = behavior.lastZone();
        if (last != null && behavior.sinceFeedback() < 1.2F) {
            int alpha = (int) (255 * Math.min(1, (1.2F - behavior.sinceFeedback()) / 0.4F));
            int color = switch (last) {
                case GREEN -> 0x70FF70;
                case YELLOW -> 0xFFD040;
                case RED -> 0xFF6050;
            };
            g.drawCenteredString(font, Component.translatable("screen.immersivesmithing.anvil.hit."
                    + last.name().toLowerCase(java.util.Locale.ROOT)), w / 2, ty, (Math.max(alpha, 8) << 24) | color);
        }
    }

    private void button(GuiGraphics g, Font font, Component text, int mouseX, int mouseY, boolean enabled) {
        boolean hover = enabled && inside(mouseX, mouseY, btnX0, btnY0, btnX1, btnY1);
        com.immersivesmithing.client.hud.SmithUi.button(g, font, btnX0, btnY0, btnX1, btnY1, text,
                com.immersivesmithing.client.hud.SmithUi.state(enabled, hover, false), 1.0F);
    }

    // ---------- Инструменты из инвентаря ----------

    private final List<AnvilStationBehavior.Tool> tools = new java.util.ArrayList<>();
    private int toolsX0 = -1;

    /**
     * Панель слева от режимов: инструменты, что есть у игрока (молот в руке, щётка, веник в инвентаре).
     * Клик — взять другой инструмент прямо в сцене: щёткой счищают окалину с заготовки, веником — наковальню.
     */
    private void renderTools(GuiGraphics g, Font font, int rightX, int mouseX, int mouseY) {
        tools.clear();
        tools.addAll(behavior.availableTools());
        net.minecraft.client.player.LocalPlayer player = Minecraft.getInstance().player;
        if (tools.size() < 2 || player == null) {
            toolsX0 = -1;
            return;
        }
        int total = tools.size() * ICON + (tools.size() - 1) * 6;
        toolsX0 = rightX - total;
        com.immersivesmithing.client.hud.SmithUi.panel(g, toolsX0 - 8, iconsY - 6, rightX + 8, iconsY + ICON + 6);
        AnvilStationBehavior.Tool hovered = null;
        for (int i = 0; i < tools.size(); i++) {
            AnvilStationBehavior.Tool tool = tools.get(i);
            int x = toolsX0 + i * (ICON + 6);
            boolean selected = tool == behavior.tool();
            boolean hover = inside(mouseX, mouseY, x, iconsY, x + ICON, iconsY + ICON);
            if (hover) hovered = tool;
            com.immersivesmithing.client.hud.SmithUi.slot(g, x - 3, iconsY - 3, x + ICON + 3, iconsY + ICON + 3, selected || hover);
            g.renderItem(tool.find(player), x + (ICON - 16) / 2, iconsY + (ICON - 16) / 2);
        }
        AnvilStationBehavior.Tool label = hovered != null ? hovered : behavior.tool();
        g.drawCenteredString(font, label.find(player).getHoverName(), (toolsX0 + rightX) / 2, iconsY + ICON + 8,
                label == behavior.tool() ? ACCENT : 0xFFFFFFFF);
    }

    private boolean onTool(double mouseX, double mouseY) {
        if (toolsX0 < 0) return false;
        for (int i = 0; i < tools.size(); i++) {
            int x = toolsX0 + i * (ICON + 6);
            if (inside(mouseX, mouseY, x - 2, iconsY - 2, x + ICON + 2, iconsY + ICON + 2)) {
                behavior.selectTool(tools.get(i));
                return true;
            }
        }
        return false;
    }

    // ---------- Ввод ----------

    /**
     * Для модального оверлея Diegesis: {@code false} закрывает его (= переход к ковке),
     * поэтому мимо кнопок возвращаем {@code true} — случайный клик не начинает ковку.
     * Для HUD ковки: {@code true} — клик наш, в сцену его не пускать.
     */
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return selection;
        if (selection) {
            RecipeHolder<AnvilForgingRecipe> card = cardAt(mouseX, mouseY);
            if (card != null) {
                behavior.selectTarget(card.id());
                return true;
            }
            if (inside(mouseX, mouseY, btnX0, btnY0, btnX1, btnY1)) {
                SmithingAnvilBlockEntity anvil = behavior.anvil();
                // false — Diegesis закроет оверлей, onClosed переключит на ковку
                return anvil == null || anvil.getTargetRecipe().isEmpty();
            }
            return true;
        }
        if (inside(mouseX, mouseY, btnX0, btnY0, btnX1, btnY1)) {
            behavior.openSelection();
            return true;
        }
        if (onTool(mouseX, mouseY)) return true;
        return false;
    }

    @Nullable
    private RecipeHolder<AnvilForgingRecipe> cardAt(double mouseX, double mouseY) {
        SmithingAnvilBlockEntity anvil = behavior.anvil();
        if (anvil == null || cardCount == 0) return null;
        List<RecipeHolder<AnvilForgingRecipe>> all = anvil.availableRecipes();
        for (int i = 0; i < Math.min(cardCount, all.size()); i++) {
            int x = cardsX + i * (CARD + CARD_GAP);
            if (inside(mouseX, mouseY, x, cardsY, x + CARD, cardsY + CARD)) return all.get(i);
        }
        return null;
    }

    @Override
    public void mouseScrolled(double mouseX, double mouseY, double delta) {
        // режимов молота больше нет — колесо ничего не делает
    }

    private static boolean inside(double mx, double my, int x0, int y0, int x1, int y1) {
        return mx >= x0 && mx < x1 && my >= y0 && my < y1;
    }
}

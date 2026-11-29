package com.badsmokes.client.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * The Bad Smokes guide.
 *
 * Built entirely from vanilla GUI pieces so it reads like part of the game:
 * the popup window, advancement frames (gold once done, rounded for side
 * paths), the real item renderer, the XP bar for progress and vanilla's
 * scroller. Text uses the vanilla palette. No particles, glows or pulses.
 */
public class GuideScreen extends Screen {

    // ── Vanilla sprites ───────────────────────────────────────────────────
    private static final Identifier WINDOW      = vanilla("popup/background");
    private static final Identifier TASK_DONE   = vanilla("advancements/task_frame_obtained");
    private static final Identifier TASK_OPEN   = vanilla("advancements/task_frame_unobtained");
    private static final Identifier GOAL_DONE   = vanilla("advancements/goal_frame_obtained");
    private static final Identifier GOAL_OPEN   = vanilla("advancements/goal_frame_unobtained");
    private static final Identifier CHECK       = vanilla("icon/checkmark");
    private static final Identifier XP_BG       = vanilla("hud/experience_bar_background");
    private static final Identifier XP_FILL     = vanilla("hud/experience_bar_progress");
    private static final Identifier SCROLLER    = vanilla("widget/scroller");
    private static final Identifier SCROLLER_BG = vanilla("widget/scroller_background");

    // ── Vanilla text palette ──────────────────────────────────────────────
    private static final int WHITE  = 0xFFFFFFFF;
    private static final int LIGHT  = 0xFFE0E0E0;
    private static final int GRAY   = 0xFFA0A0A0;
    private static final int DARK   = 0xFF707070;
    private static final int YELLOW = 0xFFFFFF55;
    private static final int GREEN  = 0xFF55FF55;
    private static final int GOLD   = 0xFFFFAA00;
    private static final int XP     = 0xFF80FF20;

    // Inset wells (like vanilla list / text-field backgrounds)
    private static final int WELL      = 0xFF1E1E1E;
    private static final int WELL_EDGE = 0xFF000000;
    private static final int ROW_HOVER = 0x18FFFFFF;
    private static final int ROW_SEL   = 0x30FFFFFF;

    private static final int ROW_H = 28;
    private static final int PAD = 8;

    private int wx, wy, ww, wh;          // window
    private int lx, ly, lw, lh;          // list well
    private int dx, dy, dw, dh;          // detail well

    private float scroll, scrollTarget;
    private int selected = -1;
    private int hover = -1;
    private boolean dragging;

    // recipe panel (bottom of the detail well)
    private int recipePage;
    private int rpx, rpy, rpw, rph;           // last drawn panel, for clicks
    private ItemStack hoverStack = ItemStack.EMPTY;
    private static final int PANEL_H = 76;

    public static GuideScreen create() { return new GuideScreen(); }

    protected GuideScreen() {
        super(Component.translatable("tutorial.badsmokes.title"));
    }

    private static Identifier vanilla(String path) {
        return Identifier.withDefaultNamespace(path);
    }

    @Override
    protected void init() {
        ww = Math.min(420, this.width - 24);
        wh = Math.min(290, this.height - 24);
        GuideRecipes.invalidate();
        wx = (this.width - ww) / 2;
        wy = (this.height - wh) / 2;

        int bodyTop = wy + 38;
        int bodyH = wh - (bodyTop - wy) - PAD;
        lw = Math.min(150, (ww - PAD * 3) / 2);
        lx = wx + PAD;
        ly = bodyTop;
        lh = bodyH;
        dx = lx + lw + PAD;
        dy = bodyTop;
        dw = wx + ww - PAD - dx;
        dh = bodyH;

        // settings: just under the window if there is room, else in the corner
        int gy = wy + wh + 4 + 18 <= this.height ? wy + wh + 4 : 4;
        int gx = wy + wh + 4 + 18 <= this.height ? wx + ww - 90 : this.width - 94;
        addRenderableWidget(net.minecraft.client.gui.components.Button.builder(
                Component.literal("⚙ ").append(Component.translatable("config.badsmokes.title_short")),
                b -> this.minecraft.setScreen(new SettingsScreen(this))).bounds(gx, gy, 90, 18).build());

        if (selected < 0) select(firstIncomplete(), false);
        clampScroll();
        scroll = scrollTarget;
    }

    private int firstIncomplete() {
        List<TutorialData.StepDef> steps = TutorialData.STEPS;
        for (int i = 0; i < steps.size(); i++) {
            if (!TutorialData.isUnlocked(steps.get(i).id())) return i;
        }
        return Math.max(0, steps.size() - 1);
    }

    // ═════════════════════════════════════════════════════════════════════

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        scroll += (scrollTarget - scroll) * 0.35f;
        if (Math.abs(scrollTarget - scroll) < 0.25f) scroll = scrollTarget;

        g.blitSprite(RenderPipelines.GUI_TEXTURED, WINDOW, wx, wy, ww, wh);

        drawHeader(g);
        drawHabit(g, mouseX, mouseY);
        well(g, lx, ly, lw, lh);
        well(g, dx, dy, dw, dh);

        g.enableScissor(lx + 1, ly + 1, lx + lw - 1, ly + lh - 1);
        drawList(g, mouseX, mouseY);
        g.disableScissor();
        drawScrollbar(g);

        hoverStack = ItemStack.EMPTY;
        drawDetail(g, mouseX, mouseY);
        if (!hoverStack.isEmpty()) g.setTooltipForNextFrame(this.font, hoverStack, mouseX, mouseY);

        super.extractRenderState(g, mouseX, mouseY, delta);
    }

    private void drawHeader(GuiGraphicsExtractor g) {
        g.text(this.font, this.title, wx + PAD + 1, wy + PAD, WHITE, true);

        int done = TutorialData.allUnlocked().size();
        int total = TutorialData.STEPS.size();
        String count = done + "/" + total;

        // Vanilla XP bar as the progress meter, right-aligned in the header
        int barW = Math.min(182, ww - PAD * 2 - this.font.width(this.title) - this.font.width(count) - 24);
        int barX = wx + ww - PAD - barW;
        int barY = wy + PAD + 2;
        g.blitSprite(RenderPipelines.GUI_TEXTURED, XP_BG, barX, barY, barW, 5);
        int fill = total == 0 ? 0 : Math.round(barW * (done / (float) total));
        if (fill > 0) {
            g.blitSprite(RenderPipelines.GUI_TEXTURED, XP_FILL, 182, 5, 0, 0, barX, barY, fill, 5);
        }
        int cx = barX - this.font.width(count) - 5;
        g.text(this.font, count, cx, wy + PAD, XP, true);

        String sub = Component.translatable(done >= total
                ? "tutorial.badsmokes.subtitle_done" : "tutorial.badsmokes.subtitle").getString();
        g.text(this.font, sub, wx + PAD + 1, wy + PAD + 12, GRAY, false);
    }

    /** Habit summary on the subtitle line; hover it for the details. */
    private void drawHabit(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (!HabitHud.addiction()) return;
        float tol = HabitHud.tolerance();
        Component label = Component.translatable("habit.badsmokes.guide_label",
                HabitHud.stageName(tol), Math.round(tol));
        int tw = this.font.width(label);
        int x = wx + ww - PAD - tw;
        int y = wy + PAD + 12;
        g.text(this.font, label, x, y, HabitHud.stageColor(tol), false);
        if (mouseX >= x && mouseX < x + tw && mouseY >= y - 1 && mouseY < y + 9) {
            List<Component> lines = new java.util.ArrayList<>();
            lines.add(Component.translatable("habit.badsmokes.tip.title").withStyle(net.minecraft.ChatFormatting.WHITE));
            lines.add(Component.translatable("habit.badsmokes.tip.stage." + HabitHud.stageKey(tol))
                    .withStyle(net.minecraft.ChatFormatting.GRAY));
            lines.add(Component.translatable("habit.badsmokes.tip.weaker", HabitHud.weakerPercent())
                    .withStyle(net.minecraft.ChatFormatting.GRAY));
            int crave = HabitHud.secondsToCraving();
            if (crave > 0) {
                lines.add(Component.translatable("habit.badsmokes.tip.crave_in",
                        String.format("%d:%02d", crave / 60, crave % 60)).withStyle(net.minecraft.ChatFormatting.GOLD));
            } else if (crave == 0) {
                lines.add(Component.translatable("habit.badsmokes.tip.craving").withStyle(net.minecraft.ChatFormatting.RED));
            }
            lines.add(Component.translatable("habit.badsmokes.tip.quit").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
            g.setTooltipForNextFrame(this.font, lines, java.util.Optional.empty(), mouseX, mouseY);
        }
    }

    private void well(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, WELL);
        g.outline(x, y, w, h, WELL_EDGE);
    }

    // ── Step list ────────────────────────────────────────────────────────

    private void drawList(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        hover = -1;
        List<TutorialData.StepDef> steps = TutorialData.STEPS;
        int rowW = lw - 2 - (maxScroll() > 0 ? 8 : 0);

        for (int i = 0; i < steps.size(); i++) {
            TutorialData.StepDef step = steps.get(i);
            int rx = lx + 1;
            int ry = ly + 1 + i * ROW_H - Math.round(scroll);
            if (ry + ROW_H < ly || ry > ly + lh) continue;

            boolean done = TutorialData.isUnlocked(step.id());
            boolean next = isFrontier(step);
            boolean locked = !done && !next;

            boolean over = mouseX >= rx && mouseX < rx + rowW && mouseY >= ry && mouseY < ry + ROW_H
                    && mouseY >= ly && mouseY < ly + lh;
            if (over) hover = i;
            if (i == selected) {
                g.fill(rx, ry, rx + rowW, ry + ROW_H, ROW_SEL);
                g.outline(rx, ry, rowW, ROW_H, 0x80FFFFFF);
            } else if (over) {
                g.fill(rx, ry, rx + rowW, ry + ROW_H, ROW_HOVER);
            }

            int fx = rx + 2 + (step.sideBranch() ? 6 : 0);
            frame(g, step, done, locked, fx, ry + 1);

            int tx = fx + 30;
            int maxW = rx + rowW - tx - (done ? 13 : 3);
            String name = locked ? Component.translatable("tutorial.badsmokes.hidden").getString()
                                 : stepTitle(step);
            g.text(this.font, ellipsize(name, maxW), tx, ry + 10,
                    locked ? DARK : next ? YELLOW : WHITE, true);
            if (done) {
                g.blitSprite(RenderPipelines.GUI_TEXTURED, CHECK, rx + rowW - 12, ry + 10, 9, 8);
            }
        }
    }

    /** Advancement frame with the step's item, like the advancement tree. */
    private void frame(GuiGraphicsExtractor g, TutorialData.StepDef step,
                       boolean done, boolean locked, int x, int y) {
        Identifier sprite = step.sideBranch()
                ? (done ? GOAL_DONE : GOAL_OPEN)
                : (done ? TASK_DONE : TASK_OPEN);
        g.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, 26, 26);
        if (locked) {
            g.fill(x + 3, y + 3, x + 23, y + 23, 0xC0000000);
            g.text(this.font, "?", x + 11, y + 9, GRAY, true);
        } else {
            g.fakeItem(new ItemStack(step.icon()), x + 5, y + 5);
        }
    }

    private void drawScrollbar(GuiGraphicsExtractor g) {
        int max = maxScroll();
        if (max <= 0) return;
        int x = lx + lw - 8, y = ly + 1, h = lh - 2;
        g.blitSprite(RenderPipelines.GUI_TEXTURED, SCROLLER_BG, x, y, 6, h);
        int content = contentHeight();
        int thumb = Math.max(16, Math.round(h * (h / (float) content)));
        int ty = y + Math.round((h - thumb) * (scroll / max));
        g.blitSprite(RenderPipelines.GUI_TEXTURED, SCROLLER, x, ty, 6, thumb);
    }

    // ── Detail ───────────────────────────────────────────────────────────

    private void drawDetail(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (selected < 0) return;
        TutorialData.StepDef step = TutorialData.STEPS.get(selected);
        boolean done = TutorialData.isUnlocked(step.id());
        boolean next = isFrontier(step);
        boolean locked = !done && !next;
        String key = "tutorial.badsmokes.step." + step.id();

        int x = dx + PAD, y = dy + PAD, w = dw - PAD * 2;

        frame(g, step, done, locked, x, y);

        String name = locked ? Component.translatable("tutorial.badsmokes.hidden").getString()
                             : stepTitle(step);
        g.text(this.font, ellipsize(name, w - 32), x + 32, y + 4, WHITE, true);

        String status = Component.translatable(done ? "tutorial.badsmokes.status.done"
                : next ? "tutorial.badsmokes.status.next" : "tutorial.badsmokes.status.locked").getString();
        String path = Component.translatable(step.sideBranch()
                ? "tutorial.badsmokes.branch.side" : "tutorial.badsmokes.branch.main").getString();
        int sx = x + 32;
        g.text(this.font, status, sx, y + 16, done ? GREEN : next ? YELLOW : DARK, false);
        g.text(this.font, " · " + path, sx + this.font.width(status), y + 16, GRAY, false);

        int ty = y + 34;
        g.fill(x, ty - 5, x + w, ty - 4, 0xFF3A3A3A);
        textBottom = dy + dh - 10;

        if (locked) {
            rpw = 0;
            wrap(g, Component.translatable("tutorial.badsmokes.locked_msg"), x, ty, w, GRAY);
            return;
        }

        // the recipe picture sits at the bottom; text stops above it
        List<GuideRecipes.Visual> visuals = GuideRecipes.forStep(step.id());
        textBottom = dy + dh - 10;
        rpw = 0;
        if (!visuals.isEmpty()) {
            int py = dy + dh - PAD - PANEL_H;
            textBottom = py - 12;
            drawRecipe(g, visuals, x, py, w, mouseX, mouseY);
        }

        Component body = Component.translatable(key + ".line1").append(" ")
                .append(Component.translatable(key + ".line2"));
        ty = wrap(g, body, x, ty, w, LIGHT) + 6;

        String tipKey = key + ".tip";
        String tip = Component.translatable(tipKey).getString();
        if (!tip.equals(tipKey) && ty < textBottom - 2) {
            String label = Component.translatable("tutorial.badsmokes.tip_label").getString() + " ";
            g.text(this.font, label, x, ty, GOLD, false);
            List<FormattedCharSequence> lines = this.font.split(FormattedText.of(tip),
                    w - this.font.width(label));
            for (FormattedCharSequence line : lines) {
                if (ty > textBottom) break;
                g.text(this.font, line, x + this.font.width(label), ty, GRAY, false);
                ty += 10;
            }
        }
    }

    private int textBottom;

    // ── Recipe pictures ──────────────────────────────────────────────────
    // Drawn like the real crafting table: light grey panel, sunken slots,
    // the grey arrow and the big output slot. Hover any slot for the item.

    private static final int PANEL    = 0xFFC6C6C6;
    private static final int BEV_HI   = 0xFFFFFFFF;
    private static final int BEV_LO   = 0xFF555555;
    private static final int SLOT_BG  = 0xFF8B8B8B;
    private static final int SLOT_HI  = 0xFF373737;
    private static final int LABEL    = 0xFF404040;
    private static final int ARROW    = 0xFF8B8B8B;

    private void drawRecipe(GuiGraphicsExtractor g, List<GuideRecipes.Visual> visuals, int x, int y, int w,
                            int mouseX, int mouseY) {
        if (recipePage >= visuals.size()) recipePage = 0;
        GuideRecipes.Visual v = visuals.get(recipePage);

        rpx = x; rpy = y; rpw = w; rph = PANEL_H;
        // raised panel
        g.fill(x, y, x + w, y + PANEL_H, PANEL);
        g.fill(x, y, x + w - 1, y + 1, BEV_HI);
        g.fill(x, y, x + 1, y + PANEL_H - 1, BEV_HI);
        g.fill(x + 1, y + PANEL_H - 1, x + w, y + PANEL_H, BEV_LO);
        g.fill(x + w - 1, y + 1, x + w, y + PANEL_H, BEV_LO);

        Component title = v.crafting ? Component.translatable("container.crafting")
                : v.station.getHoverName();
        g.text(this.font, title, x + 6, y + 5, LABEL, false);
        if (visuals.size() > 1) {
            String page = (recipePage + 1) + "/" + visuals.size() + " \u25B6";
            g.text(this.font, page, x + w - 6 - this.font.width(page), y + 5, LABEL, false);
        }

        if (v.crafting) {
            int gridW = 54, arrowW = 24, resW = 26;
            int total = gridW + 8 + arrowW + 8 + resW;
            int gx = x + Math.max(6, (w - total) / 2);
            int gy = y + 17;
            for (int i = 0; i < 9; i++) {
                int sx = gx + (i % 3) * 18, sy = gy + (i / 3) * 18;
                slot(g, sx, sy, 18);
                itemIn(g, GuideRecipes.pick(v.cells.get(i)), sx + 1, sy + 1, mouseX, mouseY);
            }
            int ax = gx + gridW + 8, ay = gy + 27 - 7;
            arrow(g, ax, ay, arrowW);
            int rx = ax + arrowW + 8, ry = gy + 27 - 13;
            slot(g, rx, ry, 26);
            itemIn(g, v.result, rx + 5, ry + 5, mouseX, mouseY);
        } else {
            int n = v.cells.size();
            int inW = n * 18 + (n - 1) * 10;
            int arrowW = 40, resW = 26;
            int total = inW + 8 + arrowW + 8 + resW;
            int sx = x + Math.max(6, (w - total) / 2);
            int rowY = y + 24;
            for (int i = 0; i < n; i++) {
                slot(g, sx, rowY, 18);
                itemIn(g, GuideRecipes.pick(v.cells.get(i)), sx + 1, rowY + 1, mouseX, mouseY);
                sx += 18;
                if (i < n - 1) {
                    g.text(this.font, "+", sx + 2, rowY + 5, LABEL, false);
                    sx += 10;
                }
            }
            int ax = sx + 8;
            arrow(g, ax, rowY + 2, arrowW);
            // the station / tool sits on the arrow, like a furnace's fuel
            int stx = ax + arrowW / 2 - 9, sty = rowY - 12;
            slot(g, stx, sty, 18);
            itemIn(g, v.station, stx + 1, sty + 1, mouseX, mouseY);
            int rx = ax + arrowW + 8, ry = rowY - 4;
            slot(g, rx, ry, 26);
            itemIn(g, v.result, rx + 5, ry + 5, mouseX, mouseY);
            if (v.note != null) {
                String note = Component.translatable(v.note).getString();
                g.centeredText(this.font, ellipsize(note, w - 10), x + w / 2, y + PANEL_H - 13, LABEL);
            }
        }
    }

    /** A sunken inventory slot (vanilla colours). */
    private void slot(GuiGraphicsExtractor g, int x, int y, int size) {
        g.fill(x, y, x + size, y + size, SLOT_BG);
        g.fill(x, y, x + size - 1, y + 1, SLOT_HI);
        g.fill(x, y, x + 1, y + size - 1, SLOT_HI);
        g.fill(x + 1, y + size - 1, x + size, y + size, BEV_HI);
        g.fill(x + size - 1, y + 1, x + size, y + size, BEV_HI);
    }

    /** The crafting table's grey arrow, stretched to the given width. */
    private void arrow(GuiGraphicsExtractor g, int x, int y, int w) {
        int head = 8;
        g.fill(x, y + 5, x + w - head, y + 10, ARROW);
        for (int i = 0; i < head; i++) {
            g.fill(x + w - head + i, y + i, x + w - head + i + 1, y + 15 - i, ARROW);
        }
    }

    private void itemIn(GuiGraphicsExtractor g, ItemStack stack, int x, int y, int mouseX, int mouseY) {
        if (stack.isEmpty()) return;
        g.fakeItem(stack, x, y);
        g.itemDecorations(this.font, stack, x, y);
        if (mouseX >= x - 1 && mouseX < x + 17 && mouseY >= y - 1 && mouseY < y + 17) {
            g.fill(x, y, x + 16, y + 16, 0x80FFFFFF);
            hoverStack = stack;
        }
    }

    /** Word-wrapped text, returns the y below the last line. */
    private int wrap(GuiGraphicsExtractor g, Component text, int x, int y, int w, int color) {
        for (FormattedCharSequence line : this.font.split(text, w)) {
            if (y > textBottom) break;
            g.text(this.font, line, x, y, color, false);
            y += 10;
        }
        return y;
    }

    private String stepTitle(TutorialData.StepDef step) {
        return Component.translatable("tutorial.badsmokes.step." + step.id() + ".title").getString();
    }

    private String ellipsize(String s, int maxW) {
        if (this.font.width(s) <= maxW) return s;
        String dots = "...";
        while (!s.isEmpty() && this.font.width(s + dots) > maxW) s = s.substring(0, s.length() - 1);
        return s + dots;
    }

    // ── Scrolling ────────────────────────────────────────────────────────

    private int contentHeight() { return TutorialData.STEPS.size() * ROW_H + 2; }
    private int maxScroll() { return Math.max(0, contentHeight() - lh); }

    private void clampScroll() {
        scrollTarget = Math.max(0, Math.min(maxScroll(), scrollTarget));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double h, double v) {
        scrollTarget -= (float) v * ROW_H;
        clampScroll();
        return true;
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        if (maxScroll() > 0 && event.x() >= lx + lw - 9 && event.x() <= lx + lw
                && event.y() >= ly && event.y() <= ly + lh) {
            dragging = true;
            dragTo(event.y());
            return true;
        }
        if (rpw > 0 && event.x() >= rpx && event.x() < rpx + rpw && event.y() >= rpy && event.y() < rpy + rph) {
            recipePage++;
            if (this.minecraft != null && this.minecraft.player != null) {
                this.minecraft.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.2f, 1.3f);
            }
            return true;
        }
        if (hover >= 0) { select(hover, true); return true; }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double ddx, double ddy) {
        if (dragging) { dragTo(event.y()); return true; }
        return super.mouseDragged(event, ddx, ddy);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        dragging = false;
        return super.mouseReleased(event);
    }

    private void dragTo(double mouseY) {
        float f = (float) ((mouseY - ly) / Math.max(1, lh));
        scrollTarget = Math.max(0f, Math.min(1f, f)) * maxScroll();
        scroll = scrollTarget;
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int key = event.key();
        if (key == GLFW.GLFW_KEY_DOWN) {
            select(Math.min(TutorialData.STEPS.size() - 1, selected + 1), true); return true;
        }
        if (key == GLFW.GLFW_KEY_UP) {
            select(Math.max(0, selected - 1), true); return true;
        }
        if (key == GLFW.GLFW_KEY_SPACE) { select(firstIncomplete(), true); return true; }
        return super.keyPressed(event);
    }

    private void select(int i, boolean sound) {
        if (i == selected) return;
        selected = i;
        recipePage = 0;
        int top = i * ROW_H;
        if (lh > 0) {
            if (top < scrollTarget) scrollTarget = top;
            else if (top + ROW_H > scrollTarget + lh - 2) scrollTarget = top + ROW_H - lh + 2;
            clampScroll();
        }
        if (sound && this.minecraft != null && this.minecraft.player != null) {
            this.minecraft.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.25f, 1.0f);
        }
    }

    @Override public boolean isPauseScreen() { return false; }

    private boolean isFrontier(TutorialData.StepDef step) {
        return (step.parent() == null || TutorialData.isUnlocked(step.parent()))
                && !TutorialData.isUnlocked(step.id());
    }
}

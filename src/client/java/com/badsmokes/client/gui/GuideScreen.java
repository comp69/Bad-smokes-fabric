package com.badsmokes.client.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Util;
import net.minecraft.world.item.Item;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * The "Bad Smokes" guide screen.
 *
 * Uses fill / outline / text / scissor plus blit() for real item artwork —
 * item textures are looked up straight from the registry id, so both mod
 * items and vanilla items (hoe, etc.) render without touching the item
 * renderer pipeline.
 */
public class GuideScreen extends Screen {

    private static final int C_BG = 0xEE120F0C;
    private static final int C_PANEL = 0xD01B1712;
    private static final int C_PANEL2 = 0xD0221D16;
    private static final int C_FRAME = 0xFF4A4038;
    private static final int C_EMBER = 0xFFE8862C;
    private static final int C_EMBER_HI = 0xFFFFAA5A;
    private static final int C_CREAM = 0xFFF0E6D2;
    private static final int C_DIM = 0xFF9A9184;
    private static final int C_LOCKED = 0xFF5A5348;
    private static final int C_GREEN = 0xFFA9C47C;
    private static final int C_SIDE = 0xFF7FA8C9;
    private static final int C_SIDE_HI = 0xFFAFD6F5;
    private static final int C_TRUNK = 0xFF3A2F22;

    private static final int[] EMBER_COLORS = { 0xFFE8862C, 0xFFFFAA5A, 0xFFB66818 };
    private static final int NUM_EMBERS = 22;

    private static final int MARGIN = 12;
    private static final int LIST_W = 206;
    private static final int NODE_H = 26;
    private static final int GAP = 6;
    private static final int TOP = 44;
    private static final int SIDE_INDENT = 11;
    private static final int ICON_R = 9;      // node circle radius
    private static final int BIG_R  = 26;     // detail circle radius

    private long openTime;
    private float scroll = 0, scrollTarget = 0;
    private int selected = -1;
    private int hover = -1;
    private float shownProgress = 0;
    private boolean draggingBar = false;
    private boolean hoverBar = false;

    public static GuideScreen create() { return new GuideScreen(); }
    protected GuideScreen() { super(Component.empty()); }

    @Override
    protected void init() {
        openTime = Util.getMillis();
        if (selected < 0) select(firstIncomplete(), false);
    }

    private int firstIncomplete() {
        List<TutorialData.StepDef> steps = TutorialData.STEPS;
        for (int i = 0; i < steps.size(); i++) {
            if (!TutorialData.isUnlocked(steps.get(i).id())) return i;
        }
        return Math.max(0, steps.size() - 1);
    }

    // ═════════════════════════════════════════════════════════════════════════

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        long now = Util.getMillis();
        scroll += (scrollTarget - scroll) * 0.25f;

        int done = TutorialData.allUnlocked().size();
        int total = TutorialData.STEPS.size();
        shownProgress += ((total == 0 ? 0 : (float) done / total) - shownProgress) * 0.06f;

        graphics.fill(0, 0, this.width, this.height, C_BG);
        drawEmbers(graphics, now);
        drawEdgeFade(graphics);

        float titleT = clamp01((now - openTime) / 350f);
        int ty = (int) (10 - 24 * (1 - easeOutCubic(titleT)));
        String title = Component.translatable("tutorial.badsmokes.title").getString();
        int titleX = centered(this.font.width(title));
        drawFlame(graphics, titleX - 12, ty - 2, now, false);
        drawFlame(graphics, titleX + this.font.width(title) + 12, ty - 2, now, true);
        graphics.text(this.font, title, titleX, ty, C_EMBER_HI, false);
        String sub = Component.translatable("tutorial.badsmokes.subtitle").getString();
        graphics.text(this.font, sub, centered(this.font.width(sub)), ty + 11, C_DIM, false);
        drawGradientDivider(graphics, ty + 20);

        int panelH = this.height - TOP - 34;
        int detailW = this.width - (MARGIN + LIST_W + 8 + MARGIN);

        drawPanel(graphics, MARGIN, TOP, LIST_W, panelH, C_PANEL);
        graphics.enableScissor(MARGIN + 1, TOP + 1, MARGIN + LIST_W - 1, TOP + panelH - 1);
        drawNodes(graphics, mouseX, mouseY, now);
        graphics.disableScissor();
        drawScrollbar(graphics, panelH, mouseX, mouseY, now);

        drawPanel(graphics, MARGIN + LIST_W + 8, TOP, detailW, panelH, C_PANEL2);
        if (selected >= 0 && isFrontier(TutorialData.STEPS.get(selected))) {
            drawPulseEdge(graphics, MARGIN + LIST_W + 8, TOP, detailW, now);
        }
        drawDetail(graphics, MARGIN + LIST_W + 8, TOP, detailW, now);

        int barY = this.height - 26;
        graphics.fill(MARGIN, barY, this.width - MARGIN, barY + 10, 0xFF1B1712);
        graphics.outline(MARGIN, barY, this.width - MARGIN * 2, 10, C_FRAME);
        int fw = (int) ((this.width - MARGIN * 2 - 4) * shownProgress);
        graphics.fill(MARGIN + 2, barY + 2, MARGIN + 2 + fw, barY + 8, C_EMBER);
        if (fw > 6) graphics.fill(MARGIN + 2, barY + 2, MARGIN + 2 + fw, barY + 3, C_EMBER_HI);
        drawBarShimmer(graphics, MARGIN + 2, barY + 2, fw, now);
        String prog = done + " / " + total;
        graphics.text(this.font, prog, this.width - MARGIN - this.font.width(prog) - 4,
                barY - 11, C_DIM, false);

        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    // ── Node list ────────────────────────────────────────────────────────────

    private void drawNodes(GuiGraphicsExtractor graphics, int mouseX, int mouseY, long now) {
        hover = -1;
        List<TutorialData.StepDef> steps = TutorialData.STEPS;

        int rx = MARGIN + 6;
        int trunkX = rx + 18;
        int trunkTop = TOP + 6 + NODE_H / 2 - (int) scroll;
        int trunkBottom = TOP + 6 + (steps.size() - 1) * (NODE_H + GAP) + NODE_H / 2 - (int) scroll;
        graphics.fill(trunkX - 1, trunkTop, trunkX + 1, trunkBottom, C_TRUNK);

        for (int i = 0; i < steps.size(); i++) {
            TutorialData.StepDef step = steps.get(i);
            int rowY = TOP + 6 + i * (NODE_H + GAP) - (int) scroll;
            if (rowY + NODE_H < TOP || rowY > TOP + this.height - TOP - 34) continue;

            boolean done = TutorialData.isUnlocked(step.id());
            boolean front = isFrontier(step);
            boolean locked = !done && !front;
            boolean isSide = step.sideBranch();

            int rw = LIST_W - 14;
            boolean hoveredNow = mouseX >= rx && mouseX <= rx + rw
                    && mouseY >= rowY && mouseY <= rowY + NODE_H;
            if (hoveredNow) hover = i;

            if (i == selected) {
                int glowColor = isSide ? C_SIDE : C_EMBER;
                int a = front ? (int) (60 + 45 * pulse(now)) : 0x38;
                graphics.fill(rx, rowY, rx + rw, rowY + NODE_H, (a << 24) | (glowColor & 0xFFFFFF));
                graphics.outline(rx, rowY, rw, NODE_H, (0x66 << 24) | (glowColor & 0xFFFFFF));
            } else if (hoveredNow) {
                graphics.fill(rx, rowY, rx + rw, rowY + NODE_H, 0x18FFFFFF);
            }

            int midY = rowY + NODE_H / 2;
            int iconX = trunkX + (isSide ? SIDE_INDENT : 0);
            if (isSide) graphics.fill(trunkX + 1, midY - 1, iconX - ICON_R, midY + 1, C_TRUNK);

            // Circular node with the real item art inside
            drawItemCircle(graphics, iconX, midY, ICON_R, step.icon(),
                    done, front, locked, isSide, now, false);

            String title = locked
                    ? Component.translatable("tutorial.badsmokes.hidden").getString()
                    : Component.translatable("tutorial.badsmokes.step." + step.id() + ".title").getString();
            String status;
            int sc;
            if (done)       { status = "\u2714 Done";   sc = C_GREEN; }
            else if (front) { status = "\u25B6 Next";   sc = C_EMBER; }
            else            { status = "\u2298 Locked"; sc = C_LOCKED; }

            int textX = iconX + ICON_R + 5;
            graphics.text(this.font, title, textX, rowY + 4,
                    done ? C_CREAM : front ? C_EMBER_HI : C_LOCKED, false);
            graphics.text(this.font, status, textX, rowY + 15, sc, false);
        }
    }

    /**
     * The signature circular badge: outer ring, inner well, the item's own
     * 16x16 texture blitted in the middle, plus state glows.
     */
    private void drawItemCircle(GuiGraphicsExtractor g, int cx, int cy, int r, Item item,
                                boolean done, boolean front, boolean locked,
                                boolean isSide, long now, boolean big) {
        int accent = isSide ? C_SIDE : C_EMBER;

        if (front) {
            float p = pulse(now);
            drawRing(g, cx, cy, r + 3 + (int) (p * 2), 1,
                    (((int) (70 + p * 140)) << 24) | (accent & 0xFFFFFF));
        }

        drawDisc(g, cx, cy, r, 0xFF14100C);                         // outer ring
        drawDisc(g, cx, cy, r - 2, done ? 0xFF241B10 : 0xFF1A1612);  // inner well
        drawRing(g, cx, cy, r, 1, done ? accent : front ? 0xFF7A5525 : C_FRAME);

        // Item artwork, straight from the texture atlas path.
        // NOTE: always sample the real 16x16 texture region — never inflate
        // the source uWidth/vHeight past the texture's actual size, or the
        // sampler wraps and tiles the art (that was the 2x2 duplication bug
        // on the big detail emblem). Destination scaling is done via the
        // pose stack instead.
        int size = big ? 32 : 16;
        Identifier tex = itemTexture(item);
        if (tex != null) {
            blitItemIcon(g, tex, cx, cy, size);
        }

        if (locked) drawDisc(g, cx, cy, r - 2, 0xC00A0806);   // darken unknown steps
        if (done) {   // small tick badge, bottom-right
            int bx = cx + r - 4, by = cy + r - 4;
            drawDisc(g, bx, by, 4, 0xFF14100C);
            drawDisc(g, bx, by, 3, C_GREEN);
        }
    }

    /**
     * Draws a 16x16 item texture centered at (cx, cy), scaled up to
     * `size` pixels via the pose stack. The source sample is always the
     * texture's true 16x16 bounds, so nothing gets wrapped/tiled — only
     * the destination quad grows.
     */
    private void blitItemIcon(GuiGraphicsExtractor g, Identifier tex, int cx, int cy, int size) {
        if (size == 16) {
            // Fast path: no scaling needed.
            g.blit(RenderPipelines.GUI_TEXTURED, tex,
                    cx - 8, cy - 8, 0, 0, 16, 16, 16, 16);
            return;
        }
        float scale = size / 16f;
        g.pose().pushMatrix();
        g.pose().translate(cx - size / 2f, cy - size / 2f);
        g.pose().scale(scale, scale);
        g.blit(RenderPipelines.GUI_TEXTURED, tex, 0, 0, 0, 0, 16, 16, 16, 16);
        g.pose().popMatrix();
    }

    /** assets/<ns>/textures/item/<path>.png — works for mod AND vanilla items. */
    private Identifier itemTexture(Item item) {
        Identifier id = BuiltInRegistries.ITEM.getKey(item);
        if (id == null) return null;
        return Identifier.fromNamespaceAndPath(id.getNamespace(),
                "textures/item/" + id.getPath() + ".png");
    }

    private int listContentHeight() {
        int n = TutorialData.STEPS.size();
        return 12 + n * (NODE_H + GAP) - GAP;
    }

    private void drawScrollbar(GuiGraphicsExtractor graphics, int panelH,
                               int mouseX, int mouseY, long now) {
        int visibleH = panelH - 2;
        int contentH = listContentHeight();
        int maxScroll = Math.max(0, contentH - visibleH);
        if (maxScroll <= 0) return;

        int trackX0 = MARGIN + LIST_W - 8;
        int trackX1 = MARGIN + LIST_W - 3;
        int trackY0 = TOP + 3;
        int trackY1 = TOP + panelH - 3;
        int trackH = trackY1 - trackY0;

        graphics.fill(trackX0, trackY0, trackX1, trackY1, 0x40000000);

        float visibleFrac = clamp01(visibleH / (float) contentH);
        int thumbH = Math.max(18, Math.round(trackH * visibleFrac));
        float scrollFrac = clamp01(scroll / (float) maxScroll);
        int thumbY = trackY0 + Math.round((trackH - thumbH) * scrollFrac);

        hoverBar = mouseX >= trackX0 - 2 && mouseX <= trackX1 + 2
                && mouseY >= trackY0 && mouseY <= trackY1;

        if (draggingBar) {
            // Bright ember thumb + halo bleed on both sides while dragging
            float p = pulse(now);
            int halo = (int) (70 + p * 90);
            graphics.fill(trackX0 - 3, thumbY - 2, trackX1 + 3, thumbY + thumbH + 2,
                    (halo << 24) | (C_EMBER & 0xFFFFFF));
            graphics.fill(trackX0, thumbY, trackX1, thumbY + thumbH, C_EMBER);
            graphics.fill(trackX0, thumbY, trackX1, thumbY + 2, 0xFFFFF3C4);
            graphics.fill(trackX0, thumbY + thumbH - 2, trackX1, thumbY + thumbH, C_EMBER_HI);
        } else if (hoverBar) {
            graphics.fill(trackX0, thumbY, trackX1, thumbY + thumbH, 0xDDB4813F);
            graphics.fill(trackX0, thumbY, trackX1, thumbY + 1, C_EMBER_HI);
        } else {
            graphics.fill(trackX0, thumbY, trackX1, thumbY + thumbH, 0xAA6B5A46);
            graphics.fill(trackX0, thumbY, trackX1, thumbY + 1, C_EMBER_HI);
        }
    }

    // ── Detail panel ─────────────────────────────────────────────────────────

    private void drawDetail(GuiGraphicsExtractor graphics, int x, int y, int w, long now) {
        TutorialData.StepDef step = TutorialData.STEPS.get(selected);
        boolean done = TutorialData.isUnlocked(step.id());
        boolean front = isFrontier(step);
        boolean locked = !done && !front;
        boolean side = step.sideBranch();
        int cx = x + w / 2;
        String key = "tutorial.badsmokes.step." + step.id();

        String badge = side ? "SIDE PATH" : "MAIN PATH";
        graphics.fill(x + 10, y + 8, x + 10 + this.font.width(badge) + 8, y + 18, 0xFF1B1712);
        graphics.fill(x + 10, y + 8, x + 11, y + 18, side ? C_SIDE : C_EMBER);
        graphics.text(this.font, badge, x + 14, y + 9, side ? C_SIDE : C_EMBER, false);

        // BIG circular emblem with the step's item texture, gently bobbing
        int bob = (int) (Math.sin(now * 0.003) * 2);
        drawItemCircle(graphics, cx, y + 34 + bob, BIG_R, step.icon(),
                done, front, locked, side, now, true);

        String title = locked
                ? Component.translatable("tutorial.badsmokes.hidden").getString()
                : Component.translatable(key + ".title").getString();
        graphics.text(this.font, title, cx - this.font.width(title) / 2, y + 68,
                done ? C_EMBER_HI : front ? C_CREAM : C_LOCKED, true);

        String status = done ? "Done" : front ? "Next" : "Locked";
        int sc = done ? C_GREEN : front ? C_EMBER : C_LOCKED;
        int sw = this.font.width(status) + 12;
        graphics.fill(cx - sw / 2, y + 82, cx + sw / 2, y + 92, 0xFF1B1712);
        graphics.outline(cx - sw / 2, y + 82, sw, 10, C_FRAME);
        graphics.text(this.font, status, cx - this.font.width(status) / 2, y + 83, sc, false);

        drawGradientDivider(graphics, y + 100);

        if (locked) {
            String m = Component.translatable("tutorial.badsmokes.locked_msg").getString();
            graphics.text(this.font, m, cx - this.font.width(m) / 2, y + 110, C_LOCKED, false);
            return;
        }

        int ty = y + 110;
        graphics.text(this.font, Component.translatable(key + ".line1"), x + 16, ty, C_CREAM, false);
        ty += 12;
        graphics.text(this.font, Component.translatable(key + ".line2"), x + 16, ty, C_CREAM, false);
        ty += 18;

        String tip = Component.translatable(key + ".tip").getString();
        if (!tip.equals(key + ".tip")) {
            graphics.fill(x + 12, ty, x + 12 + w - 24, ty + 22, 0xFF241D12);
            graphics.fill(x + 12, ty, x + 14, ty + 22, C_EMBER);
            graphics.text(this.font, "TIP", x + 20, ty + 3, C_EMBER_HI, false);
            graphics.text(this.font, tip, x + 20, ty + 12, C_DIM, false);
        }
    }

    // ── Primitives ───────────────────────────────────────────────────────────

    private void drawDisc(GuiGraphicsExtractor g, int cx, int cy, int r, int color) {
        for (int dy = -r; dy <= r; dy++) {
            int span = (int) Math.floor(Math.sqrt(Math.max(0, r * r - dy * dy)));
            g.fill(cx - span, cy + dy, cx + span + 1, cy + dy + 1, color);
        }
    }

    private void drawRing(GuiGraphicsExtractor g, int cx, int cy, int r, int thick, int color) {
        for (int dy = -r; dy <= r; dy++) {
            double outer = Math.sqrt(Math.max(0, r * r - dy * dy));
            int ir = r - thick;
            double inner = Math.abs(dy) < ir ? Math.sqrt(Math.max(0, ir * ir - dy * dy)) : 0;
            int xo = cx - (int) outer, xi = cx - (int) inner;
            int xj = cx + (int) inner, xk = cx + (int) outer;
            if (xi < xj) {
                g.fill(xo, cy + dy, xi + 1, cy + dy + 1, color);
                g.fill(xj, cy + dy, xk + 1, cy + dy + 1, color);
            } else {
                g.fill(xo, cy + dy, xk + 1, cy + dy + 1, color);
            }
        }
    }

    private void drawFlame(GuiGraphicsExtractor g, int cx, int topY, long now, boolean mirrored) {
        float flicker = (float) Math.sin(now * 0.01 + (mirrored ? 1.7 : 0));
        int[] widths = { 2, 4, 6, 8 };
        int[] colors = { 0xFFFFF3C4, 0xFFFFD27A, C_EMBER_HI, C_EMBER };
        int y = topY;
        for (int i = 0; i < widths.length; i++) {
            int w = Math.max(1, Math.round(widths[i] + (i == widths.length - 1 ? flicker : 0)));
            g.fill(cx - w / 2, y, cx + w / 2, y + 3, colors[i]);
            y += 3;
        }
    }

    private void drawGradientDivider(GuiGraphicsExtractor g, int y) {
        int half = 70, cx = this.width / 2, segs = 14, step = (2 * half) / segs;
        for (int s = 0; s < segs; s++) {
            int x0 = cx - half + s * step, x1 = x0 + step + 1;
            float d = Math.abs(((x0 + x1) / 2f) - cx) / half;
            int a = (int) (220 * (1 - d));
            if (a > 0) g.fill(x0, y, x1, y + 1, (a << 24) | 0xE8862C);
        }
    }

    private void drawBarShimmer(GuiGraphicsExtractor g, int x0, int y, int fw, long now) {
        if (fw <= 6) return;
        int band = 6, travel = fw + band * 2;
        int sx = x0 - band + (int) ((now / 6) % travel);
        int left = Math.max(x0, sx), right = Math.min(x0 + fw, sx + band);
        if (right > left) g.fill(left, y, right, y + 6, 0x40FFFFFF);
    }

    private void drawPulseEdge(GuiGraphicsExtractor g, int x, int y, int w, long now) {
        int a = (int) (100 + pulse(now) * 130);
        g.fill(x, y, x + w, y + 2, (a << 24) | 0xE8862C);
    }

    private void drawEmbers(GuiGraphicsExtractor g, long now) {
        for (int i = 0; i < NUM_EMBERS; i++) {
            long cycle = 5200 + (i % 5) * 900L;
            float p = ((now + i * 733L) % cycle) / (float) cycle;
            float xBase = (i * 197) % Math.max(1, this.width);
            int x = (int) (xBase + Math.sin((now / 500.0) + i) * 6);
            int y = (int) (this.height - p * (this.height + 30));
            float fadeIn = p < 0.08f ? p / 0.08f : 1f;
            float fadeOut = p > 0.85f ? (1f - p) / 0.15f : 1f;
            int alpha = (int) (170 * fadeIn * fadeOut);
            if (alpha <= 0) continue;
            int size = 1 + (i % 3);
            g.fill(x, y, x + size, y + size,
                    (alpha << 24) | (EMBER_COLORS[i % EMBER_COLORS.length] & 0xFFFFFF));
        }
    }

    private void drawEdgeFade(GuiGraphicsExtractor g) {
        int bands = 6, span = 22;
        for (int b = 0; b < bands; b++) {
            int a = (int) (90 * (1 - b / (float) bands));
            int t = b * (span / bands), t2 = t + (span / bands) + 1;
            g.fill(0, t, this.width, t2, (a << 24));
            g.fill(0, this.height - t2, this.width, this.height - t, (a << 24));
            g.fill(t, 0, t2, this.height, (a << 24));
            g.fill(this.width - t2, 0, this.width - t, this.height, (a << 24));
        }
    }

    private void drawPanel(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        g.fill(x + 2, y + 2, x + w + 2, y + h + 2, 0x55000000);
        g.fill(x, y, x + w, y + h, color);
        g.outline(x, y, w, h, C_FRAME);
        drawCornerAccents(g, x, y, w, h);
    }

    private void drawCornerAccents(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        int len = 7, c = C_EMBER;
        g.fill(x - 1, y - 1, x - 1 + len, y + 1, c);
        g.fill(x - 1, y - 1, x + 1, y - 1 + len, c);
        g.fill(x + w - len + 1, y - 1, x + w + 1, y + 1, c);
        g.fill(x + w - 1, y - 1, x + w + 1, y - 1 + len, c);
        g.fill(x - 1, y + h - 1, x - 1 + len, y + h + 1, c);
        g.fill(x - 1, y + h - len + 1, x + 1, y + h + 1, c);
        g.fill(x + w - len + 1, y + h - 1, x + w + 1, y + h + 1, c);
        g.fill(x + w - 1, y + h - len + 1, x + w + 1, y + h + 1, c);
    }

    private float pulse(long now) { return 0.5f + 0.5f * (float) Math.sin(now * 0.005); }

    // ── Input ────────────────────────────────────────────────────────────────

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY,
                                 double horizontalAmount, double verticalAmount) {
        int visibleH = this.height - TOP - 34;
        int maxScroll = Math.max(0, listContentHeight() - visibleH);
        if (maxScroll <= 0) return true;
        scrollTarget = Math.max(0, Math.min(maxScroll,
                scrollTarget - (float) verticalAmount * 24));
        return true;
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        int barX0 = MARGIN + LIST_W - 10, barX1 = MARGIN + LIST_W - 1;
        int barY0 = TOP + 3, barY1 = TOP + (this.height - TOP - 34) - 3;
        if (event.x() >= barX0 && event.x() <= barX1
                && event.y() >= barY0 && event.y() <= barY1) {
            draggingBar = true;
            dragScrollTo(event.y());
            if (this.minecraft.player != null) {
                this.minecraft.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.25f, 1.4f);
            }
            return true;
        }
        if (hover >= 0) { select(hover, true); return true; }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event,
                                double dragX, double dragY) {
        if (draggingBar) { dragScrollTo(event.y()); return true; }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        draggingBar = false;
        return super.mouseReleased(event);
    }

    private void dragScrollTo(double mouseY) {
        int panelH = this.height - TOP - 34;
        int trackY = TOP + 3, trackH = panelH - 6;
        if (trackH <= 0) return;
        float frac = clamp01((float) ((mouseY - trackY) / trackH));
        scrollTarget = frac * Math.max(0, listContentHeight() - panelH);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int key = event.key();
        if (key == GLFW.GLFW_KEY_DOWN || key == GLFW.GLFW_KEY_TAB) {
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
        ensureVisible(i);
        if (sound && this.minecraft.player != null) {
            this.minecraft.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.35f, 1.15f);
        }
    }

    private void ensureVisible(int i) {
        int panelH = this.height - TOP - 34;
        int rowTop = 6 + i * (NODE_H + GAP);
        if (rowTop - scrollTarget < 0) scrollTarget = rowTop - 4;
        else if (rowTop + NODE_H - scrollTarget > panelH) scrollTarget = rowTop + NODE_H - panelH + 6;
        scrollTarget = Math.max(0, Math.min(Math.max(0, listContentHeight() - panelH), scrollTarget));
    }

    @Override public boolean isPauseScreen() { return false; }

    private boolean isFrontier(TutorialData.StepDef step) {
        return (step.parent() == null || TutorialData.isUnlocked(step.parent()))
                && !TutorialData.isUnlocked(step.id());
    }

    private int centered(int w) { return (this.width - w) / 2; }
    private static float clamp01(float v) { return v < 0 ? 0 : Math.min(1, v); }
    private static float easeOutCubic(float t) { return 1 - (float) Math.pow(1 - t, 3); }
}
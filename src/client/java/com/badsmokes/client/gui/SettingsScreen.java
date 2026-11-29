package com.badsmokes.client.gui;

import com.badsmokes.client.GuideKey;
import com.badsmokes.config.BadSmokesConfig;
import com.badsmokes.item.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Bad Smokes settings. Opened from Mod Menu, from OneConfig's mod list, or
 * with the gear button in the guide.
 *
 *   left ........ categories, each with its own item icon
 *   top right ... search: filters every option across all categories
 *   rows ........ icon, name, a one-line explanation (hover for all of it),
 *                 and a real control: an animated switch or a slider that
 *                 shows what the number means ("150%", "x2.0", "Off")
 *   changed ..... a little reset arrow appears next to anything that is
 *                 not at its default; "Reset all" asks you to click twice
 *   SERVER tag .. gameplay options: they apply to worlds you play or host;
 *                 on someone else's server, their settings win
 *
 * Everything applies the moment you change it and is saved when you leave.
 */
public class SettingsScreen extends Screen {

    // ── look ──────────────────────────────────────────────────────────────
    private static final Identifier WINDOW = Identifier.withDefaultNamespace("popup/background");
    private static final int WHITE = 0xFFFFFFFF, LIGHT = 0xFFE0E0E0, GRAY = 0xFFA0A0A0, DARK = 0xFF6A6A6A;
    private static final int GOLD = 0xFFFFAA00, AQUA = 0xFF55DDFF;
    private static final int WELL = 0xFF1A1A1A, WELL_EDGE = 0xFF000000;
    private static final int ROW_HOVER = 0x14FFFFFF, SIDE_SEL = 0x30FFFFFF, SIDE_HOVER = 0x16FFFFFF;
    private static final int ON = 0xFF4FBF5A, ON_DARK = 0xFF2F7A36, OFF = 0xFF4A4A4A, OFF_DARK = 0xFF2A2A2A;
    private static final int TRACK = 0xFF2C2C2C, FILL = 0xFFE0A030, KNOB = 0xFFF2F2F2;

    private static final int PAD = 8, ROW_H = 34, SIDE_W = 112, HEADER = 34, FOOTER = 28;

    // ── options ───────────────────────────────────────────────────────────
    private enum Cat {
        VISUALS(ModItems.LIT_CIGARETTE), INTERFACE(Items.BOOK), HABIT(ModItems.NICOTINE_GUM),
        WORLD(ModItems.BUTT), CRAFTING(ModItems.DRYING_RACK), CONTROLS(ModItems.MACHINE_KEY);
        final ItemLike icon;
        Cat(ItemLike icon) { this.icon = icon; }
        Component title() { return Component.translatable("config.badsmokes.cat." + name().toLowerCase(Locale.ROOT)); }
    }

    private static final class Opt {
        final String key;
        final Cat cat;
        final ItemStack icon;
        final boolean server;
        // boolean option
        final Supplier<Boolean> getB; final Consumer<Boolean> setB; final boolean defB;
        // number option
        final Supplier<Float> getF; final Consumer<Float> setF; final float defF, min, max, step;
        final Function<Float, String> fmt;

        Opt(String key, Cat cat, ItemLike icon, boolean server, Supplier<Boolean> get, Consumer<Boolean> set, boolean def) {
            this.key = key; this.cat = cat; this.icon = new ItemStack(icon); this.server = server;
            this.getB = get; this.setB = set; this.defB = def;
            this.getF = null; this.setF = null; this.defF = 0; this.min = 0; this.max = 0; this.step = 0; this.fmt = null;
        }

        Opt(String key, Cat cat, ItemLike icon, boolean server, Supplier<Float> get, Consumer<Float> set, float def,
            float min, float max, float step, Function<Float, String> fmt) {
            this.key = key; this.cat = cat; this.icon = new ItemStack(icon); this.server = server;
            this.getB = null; this.setB = null; this.defB = false;
            this.getF = get; this.setF = set; this.defF = def; this.min = min; this.max = max; this.step = step;
            this.fmt = fmt;
        }

        boolean isBool() { return getB != null; }
        boolean changed() { return isBool() ? getB.get() != defB : Math.abs(getF.get() - defF) > step / 2f; }
        void reset() { if (isBool()) setB.accept(defB); else setF.accept(defF); }
        Component title() { return Component.translatable("config.badsmokes." + key); }
        Component desc() { return Component.translatable("config.badsmokes." + key + ".desc"); }
    }

    private static List<Opt> buildOptions() {
        BadSmokesConfig c = BadSmokesConfig.get();
        BadSmokesConfig d = BadSmokesConfig.defaults();
        List<Opt> o = new ArrayList<>();
        Function<Float, String> pct = v -> v <= 0.001f ? off() : Math.round(v * 100) + "%";
        Function<Float, String> times = v -> v <= 0.001f ? off() : "×" + String.format(Locale.ROOT, "%.2f", v)
                .replaceAll("0$", "").replaceAll("\\.0$", ".0");

        o.add(new Opt("particle_density", Cat.VISUALS, Items.CAMPFIRE, false,
                () -> c.particleDensity, v -> c.particleDensity = v, d.particleDensity, 0f, 2f, 0.1f, pct));
        o.add(new Opt("villagers_smoke", Cat.VISUALS, Items.EMERALD, false,
                () -> c.villagersSmoke, v -> c.villagersSmoke = v, d.villagersSmoke));
        o.add(new Opt("high_screen_effects", Cat.VISUALS, ModItems.LIT_JOINT, false,
                () -> c.highScreenEffects, v -> c.highScreenEffects = v, d.highScreenEffects));
        o.add(new Opt("high_thoughts", Cat.VISUALS, ModItems.CANNABIS_BROWNIE, false,
                () -> c.highThoughts, v -> c.highThoughts = v, d.highThoughts));

        o.add(new Opt("habit_meter", Cat.INTERFACE, ModItems.CIGARETTE, false,
                () -> c.showHabitMeter, v -> c.showHabitMeter = v, d.showHabitMeter));
        o.add(new Opt("tutorial_toasts", Cat.INTERFACE, Items.WRITABLE_BOOK, false,
                () -> c.tutorialToasts, v -> c.tutorialToasts = v, d.tutorialToasts));

        o.add(new Opt("addiction", Cat.HABIT, ModItems.CIGARETTE_PACK, true,
                () -> c.addiction, v -> c.addiction = v, d.addiction));
        o.add(new Opt("effect_strength", Cat.HABIT, Items.POTION, true,
                () -> c.effectStrength, v -> c.effectStrength = v, d.effectStrength, 0f, 3f, 0.1f, times));

        o.add(new Opt("rain_puts_out", Cat.WORLD, Items.WATER_BUCKET, true,
                () -> c.rainPutsOutSmokes, v -> c.rainPutsOutSmokes = v, d.rainPutsOutSmokes));
        o.add(new Opt("butt_litter", Cat.WORLD, ModItems.BUTT, true,
                () -> c.buttLitter, v -> c.buttLitter = v, d.buttLitter));
        o.add(new Opt("butts_start_fires", Cat.WORLD, Items.FLINT_AND_STEEL, true,
                () -> c.buttsStartFires, v -> c.buttsStartFires = v, d.buttsStartFires));
        o.add(new Opt("butt_fire_chance", Cat.WORLD, Items.FIRE_CHARGE, true,
                () -> c.buttFireChance, v -> c.buttFireChance = v, d.buttFireChance, 0f, 0.1f, 0.0025f,
                v -> v <= 0.0001f ? off() : String.format(Locale.ROOT, "%.2f%%/s", v * 100)));

        o.add(new Opt("drying_speed", Cat.CRAFTING, ModItems.DRYING_RACK, true,
                () -> c.dryingSpeed, v -> c.dryingSpeed = v, d.dryingSpeed, 0.25f, 5f, 0.25f, times));
        o.add(new Opt("aging_speed", Cat.CRAFTING, ModItems.HUMIDOR, true,
                () -> c.agingSpeed, v -> c.agingSpeed = v, d.agingSpeed, 0.25f, 5f, 0.25f, times));
        return o;
    }

    private static String off() { return Component.translatable("config.badsmokes.off").getString(); }

    // ── state ─────────────────────────────────────────────────────────────
    private final Screen parent;
    private final List<Opt> options = buildOptions();
    private final Map<Opt, Float> knob = new HashMap<>();
    private Cat cat = Cat.VISUALS;
    private EditBox search;
    private Button resetAll;
    private long resetArmedUntil;

    private int wx, wy, ww, wh;          // window
    private int cx, cy, cw, ch;          // content well
    private float scroll, scrollTarget;
    private Opt dragging;
    private boolean dirty;

    // per frame
    private final List<Object[]> hits = new ArrayList<>();     // {kind, opt, x, y, w, h}
    private List<Component> tooltip;

    public SettingsScreen(Screen parent) {
        super(Component.translatable("config.badsmokes.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        ww = Math.min(470, this.width - 20);
        wh = Math.min(300, this.height - 20);
        wx = (this.width - ww) / 2;
        wy = (this.height - wh) / 2;
        cx = wx + PAD + SIDE_W + PAD;
        cy = wy + HEADER;
        cw = wx + ww - PAD - cx;
        ch = wh - HEADER - FOOTER;

        int sw = Math.min(140, cw - 10);
        search = new EditBox(this.font, wx + ww - PAD - sw, wy + 9, sw, 16, Component.translatable("config.badsmokes.search"));
        search.setHint(Component.translatable("config.badsmokes.search").withStyle(ChatFormatting.DARK_GRAY));
        search.setResponder(s -> { scrollTarget = 0; scroll = 0; });
        addRenderableWidget(search);

        int by = wy + wh - FOOTER + 5;
        resetAll = addRenderableWidget(Button.builder(Component.translatable("config.badsmokes.reset_all"),
                b -> resetAllClicked()).bounds(wx + PAD, by, SIDE_W, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(wx + ww - PAD - 90, by, 90, 18).build());
    }

    // ═════════════════════════════════════════════════════════════════════

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        hits.clear();
        tooltip = null;
        scroll += (scrollTarget - scroll) * 0.35f;
        if (Math.abs(scrollTarget - scroll) < 0.25f) scroll = scrollTarget;
        if (resetArmedUntil != 0 && System.currentTimeMillis() > resetArmedUntil) {
            resetArmedUntil = 0;
            resetAll.setMessage(Component.translatable("config.badsmokes.reset_all"));
        }

        g.blitSprite(RenderPipelines.GUI_TEXTURED, WINDOW, wx, wy, ww, wh);
        g.fakeItem(new ItemStack(ModItems.CIGARETTE_PACK), wx + PAD, wy + 9);
        g.text(this.font, this.title, wx + PAD + 20, wy + 9, WHITE, true);
        g.text(this.font, Component.translatable("config.badsmokes.subtitle"), wx + PAD + 20, wy + 20, GRAY, false);

        drawSidebar(g, mouseX, mouseY);
        well(g, cx, cy, cw, ch);
        g.enableScissor(cx + 1, cy + 1, cx + cw - 1, cy + ch - 1);
        if (cat == Cat.CONTROLS && searchText().isEmpty()) drawControls(g, mouseX, mouseY);
        else drawOptions(g, mouseX, mouseY);
        g.disableScissor();
        drawScrollbar(g);

        super.extractRenderState(g, mouseX, mouseY, delta);
        if (tooltip != null) g.setComponentTooltipForNextFrame(this.font, tooltip, mouseX, mouseY);
    }

    private void well(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, WELL);
        g.outline(x, y, w, h, WELL_EDGE);
    }

    private String searchText() {
        return search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
    }

    // ── sidebar ───────────────────────────────────────────────────────────

    private void drawSidebar(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int x = wx + PAD, y = cy, w = SIDE_W;
        well(g, x, y, w, ch);
        boolean searching = !searchText().isEmpty();
        int ry = y + 3;
        for (Cat c : Cat.values()) {
            boolean over = mouseX >= x + 2 && mouseX < x + w - 2 && mouseY >= ry && mouseY < ry + 22;
            boolean sel = c == cat && !searching;
            if (sel) {
                g.fill(x + 2, ry, x + w - 2, ry + 22, SIDE_SEL);
                g.fill(x + 2, ry, x + 4, ry + 22, GOLD);
            } else if (over) {
                g.fill(x + 2, ry, x + w - 2, ry + 22, SIDE_HOVER);
            }
            g.fakeItem(new ItemStack(c.icon), x + 7, ry + 3);
            g.text(this.font, c.title(), x + 27, ry + 7, sel ? WHITE : over ? LIGHT : GRAY, sel);
            int changed = 0;
            for (Opt o : options) if (o.cat == c && o.changed()) changed++;
            if (changed > 0) {
                String n = String.valueOf(changed);
                g.text(this.font, n, x + w - 8 - this.font.width(n), ry + 7, GOLD, false);
            }
            hits.add(new Object[]{"cat", c, x + 2, ry, w - 4, 22});
            ry += 24;
        }
    }

    // ── option rows ───────────────────────────────────────────────────────

    private List<Opt> visible() {
        String q = searchText();
        List<Opt> out = new ArrayList<>();
        for (Opt o : options) {
            if (q.isEmpty() ? o.cat == cat
                    : (o.title().getString() + " " + o.desc().getString()).toLowerCase(Locale.ROOT).contains(q)) {
                out.add(o);
            }
        }
        return out;
    }

    private void drawOptions(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        List<Opt> list = visible();
        boolean searching = !searchText().isEmpty();
        int y = cy + 2 - Math.round(scroll);
        int rowW = cw - 2 - (maxScroll() > 0 ? 7 : 0);
        Cat lastCat = null;

        if (list.isEmpty()) {
            g.centeredText(this.font, Component.translatable("config.badsmokes.no_results"), cx + cw / 2, cy + ch / 2 - 4, DARK);
            return;
        }
        for (Opt o : list) {
            if (searching && o.cat != lastCat) {
                lastCat = o.cat;
                g.text(this.font, o.cat.title(), cx + 6, y + 4, GOLD, false);
                y += 15;
            }
            drawRow(g, o, cx + 1, y, rowW, mouseX, mouseY);
            y += ROW_H;
        }
    }

    private void drawRow(GuiGraphicsExtractor g, Opt o, int x, int y, int w, int mouseX, int mouseY) {
        if (y + ROW_H < cy || y > cy + ch) return;
        boolean over = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + ROW_H
                && mouseY >= cy && mouseY < cy + ch;
        if (over) g.fill(x, y, x + w, y + ROW_H, ROW_HOVER);
        g.fill(x + 6, y + ROW_H - 1, x + w - 6, y + ROW_H, 0xFF262626);

        g.fakeItem(o.icon, x + 6, y + 9);

        // control area on the right
        int ctrlW = o.isBool() ? 58 : 96;
        int ctrlX = x + w - 8 - ctrlW;
        int textX = x + 28;
        int textW = ctrlX - textX - 22;

        Component title = o.title();
        g.text(this.font, ellipsize(title.getString(), textW - (o.server ? 34 : 0)), textX, y + 6, WHITE, true);
        if (o.server) {
            int tx = textX + Math.min(this.font.width(title), textW - 34) + 5;
            g.fill(tx - 2, y + 5, tx + this.font.width("SERVER") + 2, y + 15, 0x40306090);
            g.text(this.font, "SERVER", tx, y + 6, AQUA, false);
            if (mouseX >= tx - 2 && mouseX < tx + this.font.width("SERVER") + 2 && mouseY >= y + 5 && mouseY < y + 15) {
                tooltip = List.of(Component.translatable("config.badsmokes.server_tip"));
            }
        }
        List<FormattedCharSequence> desc = this.font.split(o.desc(), textW);
        if (!desc.isEmpty()) {
            g.text(this.font, desc.get(0), textX, y + 18, GRAY, false);
        }
        if (over && mouseX < ctrlX - 18 && desc.size() > 1) {
            List<Component> tip = new ArrayList<>();
            tip.add(title.copy().withStyle(ChatFormatting.WHITE));
            for (FormattedCharSequence l : this.font.split(o.desc(), 220)) {
                StringBuilder sb = new StringBuilder();
                l.accept((i, style, cp) -> { sb.appendCodePoint(cp); return true; });
                tip.add(Component.literal(sb.toString()).withStyle(ChatFormatting.GRAY));
            }
            tooltip = tip;
        }

        // reset arrow
        if (o.changed()) {
            int rx = ctrlX - 16, ry = y + 11;
            boolean rOver = mouseX >= rx - 2 && mouseX < rx + 10 && mouseY >= ry - 2 && mouseY < ry + 11;
            g.text(this.font, "↺", rx, ry, rOver ? GOLD : DARK, false);
            if (rOver) tooltip = List.of(Component.translatable("config.badsmokes.reset_one"));
            hits.add(new Object[]{"reset", o, rx - 2, ry - 2, 12, 13});
        }

        if (o.isBool()) drawSwitch(g, o, ctrlX + 28, y + 11, mouseX, mouseY);
        else drawSlider(g, o, ctrlX, y + 6, ctrlW, mouseX, mouseY);
    }

    private void drawSwitch(GuiGraphicsExtractor g, Opt o, int x, int y, int mouseX, int mouseY) {
        boolean on = o.getB.get();
        float k = knob.getOrDefault(o, on ? 1f : 0f);
        k += ((on ? 1f : 0f) - k) * 0.3f;
        if (Math.abs(k - (on ? 1f : 0f)) < 0.01f) k = on ? 1f : 0f;
        knob.put(o, k);
        int w = 30, h = 13;
        boolean over = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        int body = lerpColor(OFF, ON, k), edge = lerpColor(OFF_DARK, ON_DARK, k);
        g.fill(x, y, x + w, y + h, edge);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, body);
        int kx = x + 1 + Math.round((w - 13) * k);
        g.fill(kx, y + 1, kx + 11, y + h - 1, over ? 0xFFFFFFFF : KNOB);
        g.fill(kx, y + h - 2, kx + 11, y + h - 1, 0xFFB0B0B0);
        String label = Component.translatable(on ? "config.badsmokes.on" : "config.badsmokes.off").getString();
        g.text(this.font, label, x - this.font.width(label) - 5, y + 3, on ? 0xFF8FE39A : DARK, false);
        hits.add(new Object[]{"switch", o, x, y, w, h});
    }

    private void drawSlider(GuiGraphicsExtractor g, Opt o, int x, int y, int w, int mouseX, int mouseY) {
        float v = o.getF.get();
        float t = (v - o.min) / (o.max - o.min);
        String val = o.fmt.apply(v);
        g.text(this.font, val, x + w - this.font.width(val), y, o.changed() ? GOLD : LIGHT, false);
        int ty = y + 14, th = 4;
        boolean over = mouseX >= x - 2 && mouseX < x + w + 2 && mouseY >= ty - 5 && mouseY < ty + th + 5;
        g.fill(x, ty, x + w, ty + th, TRACK);
        g.fill(x, ty, x + Math.round(w * t), ty + th, FILL);
        // default mark
        int dmx = x + Math.round(w * (o.defF - o.min) / (o.max - o.min));
        g.fill(dmx, ty - 2, dmx + 1, ty + th + 2, 0xFF707070);
        int kx = x + Math.round(w * t) - 3;
        g.fill(kx, ty - 3, kx + 6, ty + th + 3, over || dragging == o ? 0xFFFFFFFF : KNOB);
        g.fill(kx, ty + th + 2, kx + 6, ty + th + 3, 0xFFA0A0A0);
        hits.add(new Object[]{"slider", o, x - 3, ty - 6, w + 6, th + 12});
    }

    // ── controls page ─────────────────────────────────────────────────────

    private void drawControls(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int x = cx + 1, y = cy + 2 - Math.round(scroll), w = cw - 2;
        KeyMapping[] keys = {GuideKey.KEY, GuideKey.PASS, GuideKey.RING, GuideKey.ALT};
        ItemLike[] icons = {Items.BOOK, ModItems.LIT_CIGARETTE, ModItems.LIT_CIGAR, ModItems.ASHTRAY};
        for (int i = 0; i < keys.length; i++) {
            KeyMapping k = keys[i];
            if (k == null) continue;
            g.fakeItem(new ItemStack(icons[i]), x + 6, y + 9);
            g.text(this.font, Component.translatable(k.getName()), x + 28, y + 6, WHITE, true);
            g.text(this.font, Component.translatable("config.badsmokes.key_desc." + i), x + 28, y + 18, GRAY, false);
            Component bound = k.isUnbound()
                    ? Component.translatable("config.badsmokes.key_sneak")
                    : k.getTranslatedKeyMessage();
            int bw = Math.max(50, this.font.width(bound) + 10);
            int bx = x + w - 8 - bw;
            g.fill(bx, y + 9, bx + bw, y + 25, 0xFF000000);
            g.outline(bx, y + 9, bw, 16, 0xFF808080);
            g.centeredText(this.font, bound, bx + bw / 2, y + 13, k.isUnbound() ? DARK : 0xFFFFFF80);
            g.fill(x + 6, y + ROW_H - 1, x + w - 6, y + ROW_H, 0xFF262626);
            y += ROW_H;
        }
        y += 6;
        Component open = Component.translatable("config.badsmokes.open_keybinds");
        int bw = this.font.width(open) + 20, bx = cx + (cw - bw) / 2;
        boolean over = mouseX >= bx && mouseX < bx + bw && mouseY >= y && mouseY < y + 18;
        g.fill(bx, y, bx + bw, y + 18, over ? 0xFF3A3A3A : 0xFF2A2A2A);
        g.outline(bx, y, bw, 18, over ? 0xFFFFFFFF : 0xFF808080);
        g.centeredText(this.font, open, bx + bw / 2, y + 5, WHITE);
        hits.add(new Object[]{"keybinds", null, bx, y, bw, 18});
        g.text(this.font, Component.translatable("config.badsmokes.keybinds_hint"), x + 8, y + 26, DARK, false);
    }

    // ── scrolling ─────────────────────────────────────────────────────────

    private int contentHeight() {
        if (cat == Cat.CONTROLS && searchText().isEmpty()) return 4 * ROW_H + 50;
        List<Opt> list = visible();
        int h = list.size() * ROW_H + 4;
        if (!searchText().isEmpty()) {
            Cat last = null;
            for (Opt o : list) if (o.cat != last) { last = o.cat; h += 15; }
        }
        return h;
    }

    private int maxScroll() { return Math.max(0, contentHeight() - ch); }

    private void drawScrollbar(GuiGraphicsExtractor g) {
        int max = maxScroll();
        if (max <= 0) return;
        int x = cx + cw - 6, y = cy + 2, h = ch - 4;
        g.fill(x, y, x + 4, y + h, 0xFF101010);
        int thumb = Math.max(16, Math.round(h * (ch / (float) contentHeight())));
        int ty = y + Math.round((h - thumb) * (scroll / max));
        g.fill(x, ty, x + 4, ty + thumb, 0xFF8A8A8A);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double h, double v) {
        // scrolling over a slider nudges it
        Object[] hit = hitAt(mouseX, mouseY);
        if (hit != null && hit[0].equals("slider")) {
            Opt o = (Opt) hit[1];
            o.setF.accept(Mth.clamp(snap(o, o.getF.get() + (float) Math.signum(v) * o.step), o.min, o.max));
            dirty = true;
            return true;
        }
        scrollTarget = Mth.clamp(scrollTarget - (float) v * ROW_H, 0, maxScroll());
        return true;
    }

    // ── input ─────────────────────────────────────────────────────────────

    private Object[] hitAt(double mx, double my) {
        for (int i = hits.size() - 1; i >= 0; i--) {
            Object[] h = hits.get(i);
            int x = (int) h[2], y = (int) h[3], w = (int) h[4], hh = (int) h[5];
            boolean inContent = h[0].equals("cat") || (my >= cy && my < cy + ch);
            if (inContent && mx >= x && mx < x + w && my >= y && my < y + hh) return h;
        }
        return null;
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        Object[] hit = hitAt(event.x(), event.y());
        if (hit == null) return false;
        switch ((String) hit[0]) {
            case "cat" -> {
                cat = (Cat) hit[1];
                search.setValue("");
                scroll = scrollTarget = 0;
                click(1.0f);
            }
            case "switch" -> {
                Opt o = (Opt) hit[1];
                o.setB.accept(!o.getB.get());
                dirty = true;
                click(o.getB.get() ? 1.2f : 0.9f);
            }
            case "reset" -> {
                ((Opt) hit[1]).reset();
                dirty = true;
                click(0.8f);
            }
            case "slider" -> {
                dragging = (Opt) hit[1];
                dragSlider(event.x(), hit);
            }
            case "keybinds" -> {
                click(1.0f);
                this.minecraft.setScreen(new KeyBindsScreen(this, this.minecraft.options));
            }
            default -> { }
        }
        return true;
    }

    private Object[] dragHit;

    private void dragSlider(double mouseX, Object[] hit) {
        dragHit = hit;
        Opt o = (Opt) hit[1];
        int x = (int) hit[2] + 3, w = (int) hit[4] - 6;
        float t = Mth.clamp((float) ((mouseX - x) / w), 0f, 1f);
        o.setF.accept(Mth.clamp(snap(o, o.min + t * (o.max - o.min)), o.min, o.max));
        dirty = true;
    }

    private static float snap(Opt o, float v) {
        return o.min + Math.round((v - o.min) / o.step) * o.step;
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
        if (dragging != null && dragHit != null) {
            dragSlider(event.x(), dragHit);
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        if (dragging != null) click(1.1f);
        dragging = null;
        dragHit = null;
        return super.mouseReleased(event);
    }

    private void resetAllClicked() {
        if (resetArmedUntil == 0) {
            resetArmedUntil = System.currentTimeMillis() + 3000;
            resetAll.setMessage(Component.translatable("config.badsmokes.reset_confirm").withStyle(ChatFormatting.RED));
            return;
        }
        for (Opt o : options) o.reset();
        resetArmedUntil = 0;
        resetAll.setMessage(Component.translatable("config.badsmokes.reset_all"));
        dirty = true;
        click(0.7f);
    }

    private void click(float pitch) {
        if (this.minecraft != null && this.minecraft.player != null) {
            this.minecraft.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.25f, pitch);
        } else if (this.minecraft != null) {
            this.minecraft.getSoundManager().play(
                    net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.25f));
        }
    }

    @Override
    public void onClose() {
        if (dirty) BadSmokesConfig.save();
        this.minecraft.setScreen(parent);
    }

    @Override
    public void removed() {
        if (dirty) {
            BadSmokesConfig.save();
            dirty = false;
        }
        super.removed();
    }

    @Override
    public boolean isPauseScreen() { return false; }

    // ── helpers ───────────────────────────────────────────────────────────

    private String ellipsize(String s, int maxW) {
        if (maxW <= 0) return "";
        if (this.font.width(s) <= maxW) return s;
        while (!s.isEmpty() && this.font.width(s + "...") > maxW) s = s.substring(0, s.length() - 1);
        return s + "...";
    }

    private static int lerpColor(int a, int b, float t) {
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return 0xFF000000 | (Math.round(ar + (br - ar) * t) << 16) | (Math.round(ag + (bg - ag) * t) << 8)
                | Math.round(ab + (bb - ab) * t);
    }
}

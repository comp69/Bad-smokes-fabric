package com.badsmokes.client.gui;

import com.badsmokes.BadSmokes;
import com.badsmokes.config.BadSmokesConfig;
import com.badsmokes.effect.ModEffects;
import com.badsmokes.habit.Habit;
import com.badsmokes.item.ModItems;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;

/**
 * The habit meter: a small bar beside the hotbar showing tolerance, the
 * stage you are at and, once you are hooked, a countdown to the next
 * craving.
 *
 * It shows while you hold anything from the mod, right after tolerance
 * changes, whenever you are hooked or in withdrawal; otherwise it fades out.
 * The same numbers appear in the guide's header (G).
 */
public final class HabitHud {

    private HabitHud() {}

    // ── synced state (ModPackets.HabitPayload, once a second) ──────────────
    private static float tolerance;
    private static float shown;            // eased value for the bar
    private static int sinceSeconds = -1;
    private static boolean addiction = true;
    private static long lastChangeMs;
    private static float alpha;

    public static void update(float tol, int since, boolean addictionOn) {
        if (Math.abs(tol - tolerance) >= 0.05f) lastChangeMs = System.currentTimeMillis();
        tolerance = tol;
        sinceSeconds = since;
        addiction = addictionOn;
    }

    public static void reset() {
        tolerance = shown = 0f;
        sinceSeconds = -1;
        alpha = 0f;
    }

    public static float tolerance() { return tolerance; }
    public static boolean addiction() { return addiction; }

    // ── stages ──────────────────────────────────────────────────────────────
    public static String stageKey(float tol) {
        if (tol >= Habit.HEAVY) return "heavy";
        if (tol >= Habit.DEPENDENT) return "dependent";
        if (tol >= Habit.HOOKED) return "hooked";
        if (tol >= Habit.CLOSE) return "close";
        if (tol >= Habit.LIKING) return "liking";
        if (tol >= 1f) return "casual";
        return "clean";
    }

    public static int stageColor(float tol) {
        if (tol >= Habit.HEAVY) return 0xFFAA0000;
        if (tol >= Habit.DEPENDENT) return 0xFFFF5555;
        if (tol >= Habit.HOOKED) return 0xFFFF8040;
        if (tol >= Habit.CLOSE) return 0xFFFFAA00;
        if (tol >= Habit.LIKING) return 0xFFFFFF55;
        return 0xFF55FF55;
    }

    public static Component stageName(float tol) {
        return Component.translatable("habit.badsmokes.stage." + stageKey(tol));
    }

    /** Seconds until the next craving, or -1 when none is coming. */
    public static int secondsToCraving() {
        if (tolerance < Habit.HOOKED || sinceSeconds < 0) return -1;
        return Math.max(0, 180 - sinceSeconds);
    }

    /** How much shorter the effects are at this tolerance, in percent. */
    public static int weakerPercent() {
        return Math.round(100f * (1f - Math.max(0.45f, 1f - tolerance / 180f)));
    }

    public static void register() {
        HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR,
                Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "habit_meter"), HabitHud::draw);
    }

    private static boolean wanted(Minecraft mc) {
        if (!BadSmokesConfig.get().showHabitMeter || !addiction || tolerance < 1f) return false;
        if (mc.player.hasEffect(ModEffects.NICOTINE_WITHDRAWAL)) return true;
        if (tolerance >= Habit.HOOKED) return true;
        if (System.currentTimeMillis() - lastChangeMs < 6000) return true;
        return fromMod(mc.player.getMainHandItem()) || fromMod(mc.player.getOffhandItem());
    }

    private static boolean fromMod(ItemStack s) {
        return !s.isEmpty() && BuiltInRegistries.ITEM.getKey(s.getItem()).getNamespace().equals(BadSmokes.MOD_ID);
    }

    private static void draw(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.hud.isHidden() || mc.player.isSpectator()) return;

        float target = wanted(mc) ? 1f : 0f;
        alpha += (target - alpha) * 0.08f;
        if (Math.abs(target - alpha) < 0.01f) alpha = target;
        shown += (tolerance - shown) * 0.1f;
        if (alpha <= 0.02f) return;

        int w = g.guiWidth(), h = g.guiHeight();
        // right of the hotbar; skip past the off-hand slot when it sits there
        boolean offRight = mc.player.getMainArm() == HumanoidArm.LEFT && !mc.player.getOffhandItem().isEmpty();
        int x = w / 2 + 91 + 6 + (offRight ? 29 : 0);
        int y = h - 21;
        int barW = 54;

        int a = Math.round(alpha * 255) << 24;
        int stage = stageColor(tolerance);

        // icon: the cigarette, or the withdrawal look when craving
        if (alpha > 0.5f) {
            g.item(new ItemStack(ModItems.CIGARETTE), x, y + 2);
        }

        // label: stage + craving countdown
        Component label = stageName(tolerance);
        int lx = x + 19;
        g.text(mc.font, label, lx, y + 1, (stage & 0xFFFFFF) | a, true);
        boolean craving = mc.player.hasEffect(ModEffects.NICOTINE_WITHDRAWAL);
        int toCrave = secondsToCraving();
        String extra = null;
        int extraColor = 0xA0A0A0;
        if (craving) {
            if ((System.currentTimeMillis() / 500) % 2 == 0) {
                extra = Component.translatable("habit.badsmokes.craving").getString();
                extraColor = 0xFF5555;
            }
        } else if (toCrave >= 0) {
            extra = String.format("%d:%02d", toCrave / 60, toCrave % 60);
            extraColor = toCrave <= 30 ? 0xFFAA00 : 0xA0A0A0;
        }
        if (extra != null) {
            g.text(mc.font, extra, lx + mc.font.width(label) + 4, y + 1, extraColor | a, true);
        }

        // bar
        int by = y + 12;
        g.fill(lx - 1, by - 1, lx + barW + 1, by + 4, (Math.round(alpha * 0xC0) << 24));
        g.fill(lx, by, lx + barW, by + 3, (Math.round(alpha * 0x60) << 24) | 0x303030);
        int fill = Mth.clamp(Math.round(barW * shown / Habit.MAX), 0, barW);
        if (fill > 0) {
            g.fillGradient(lx, by, lx + fill, by + 3, (stage & 0xFFFFFF) | a,
                    (darker(stage) & 0xFFFFFF) | a);
        }
        // stage marks: hooked / dependent / heavy
        for (float mark : new float[] { Habit.HOOKED, Habit.DEPENDENT, Habit.HEAVY }) {
            int mx = lx + Math.round(barW * mark / Habit.MAX);
            g.fill(mx, by - 1, mx + 1, by + 4, (Math.round(alpha * 0xB0) << 24) | 0x101010);
        }
    }

    private static int darker(int argb) {
        int r = (argb >> 16) & 255, gr = (argb >> 8) & 255, b = argb & 255;
        return 0xFF000000 | ((r * 3 / 5) << 16) | ((gr * 3 / 5) << 8) | (b * 3 / 5);
    }
}

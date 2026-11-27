package com.badsmokes.client.anim;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * First-person rig: pure math, no Minecraft classes (so it can be unit
 * rendered offline). Mirrors vanilla 26.1.2 exactly:
 *
 *   view = base(side, equip) * EXTRA * display(item, leftHand) * modelPoint
 *
 *   base     = ItemInHandRenderer.applyItemArmTransform
 *              translate(side * 0.56, -0.52 - 0.6 * equip, -0.72)
 *   EXTRA    = what this mod adds (the injection point sits right here)
 *   display  = ItemTransform.apply for FIRST_PERSON_*_HAND, read from our
 *              model JSONs (left hand negates tx, ry, rz like vanilla)
 *
 * Because the whole chain is known, two-handed gestures are SOLVED rather
 * than eyeballed: e.g. the lighter hand's translation is computed every
 * frame so the flame lands exactly on the cigarette's foot, wherever the
 * cigarette hand happens to be.
 */
public final class FpRig {

    private FpRig() {}

    /** What is in a hand, as far as geometry is concerned. */
    public enum Kind { CIGARETTE, CIGAR, LIGHTER, MATCHES, ASHTRAY, PACK, HOLDER, OTHER, EMPTY,
                       CUTTER, GRINDER }

    // ═══════════════════════════════════════════════════════════════════════
    //  Vanilla chain
    // ═══════════════════════════════════════════════════════════════════════

    public static Matrix4f base(int side, float equip) {
        return new Matrix4f().translation(side * 0.56f, -0.52f - 0.6f * equip, -0.72f);
    }

    /** Effective (post-negation) display rotation for the item, degrees. */
    private static float[] displayRot(Kind k, boolean left) {
        switch (k) {
            case CIGARETTE, HOLDER:
                return new float[]{0f, 90f, 0f};                  // both hands
            case CIGAR:
                // sprite is a "\" diagonal: the extra 45 lays it along the
                // same axis as the cigarette (lit foot away from the face)
                return new float[]{0f, 90f, 45f};
            case LIGHTER, MATCHES, OTHER, CUTTER, GRINDER:
                return new float[]{0f, -90f, 25f};                 // handheld (L == R)
            case ASHTRAY, PACK:
            default:
                return left ? new float[]{0f, 90f, -25f}           // generated (mirrored)
                            : new float[]{0f, -90f, 25f};
        }
    }

    /** display(...) WITHOUT the trailing -0.5 centering. */
    public static Matrix4f displayNoCenter(Kind k, boolean left) {
        float[] r = displayRot(k, left);
        float tx = 1.13f / 16f, ty = 3.2f / 16f, tz = 1.13f / 16f, s = 0.68f;
        return new Matrix4f()
                .translate(left ? -tx : tx, ty, tz)
                .rotateXYZ((float) Math.toRadians(r[0]), (float) Math.toRadians(r[1]),
                        (float) Math.toRadians(r[2]))
                .scale(s);
    }

    public static Matrix4f display(Kind k, boolean left) {
        return displayNoCenter(k, left).translate(-0.5f, -0.5f, -0.5f);
    }

    // ── Sprite landmarks (model space 0..1, from the 16x16 textures) ──────
    private static Vector3f px(float col, float row) {
        return new Vector3f(col / 16f, 1f - row / 16f, 0.5f);
    }

    /** Burning / lighting end ("foot"). */
    public static Vector3f foot(Kind k) {
        return switch (k) {
            case CIGAR -> px(15.0f, 13.6f);
            case HOLDER -> px(14.8f, 1.5f);
            default -> px(13.0f, 8.0f);                       // cigarettes
        };
    }

    /** Mouth end (filter / cigar head). */
    public static Vector3f head(Kind k) {
        return switch (k) {
            case CIGAR -> px(0.8f, 0.8f);
            case HOLDER -> px(1.0f, 13.5f);
            default -> px(1.0f, 8.0f);
        };
    }

    /** Lighter flame tip / match head. */
    public static Vector3f flame(Kind k) {
        return k == Kind.MATCHES ? px(15.4f, 4.4f) : px(8.0f, 0.6f);
    }

    public static Vector3f ashtrayCenter() { return px(8.5f, 7.6f); }
    /** The cutter's blade hole (texture: ring centred at 8,8). */
    public static Vector3f cutterHole()    { return px(8.0f, 8.0f); }
    public static Vector3f packMouth()     { return px(8.0f, 3.2f); }

    /** View-space position of a model point held in a hand. */
    public static Vector3f toView(int side, float equip, Matrix4f extra, Kind k, Vector3f p) {
        Matrix4f m = base(side, equip).mul(extra).mul(display(k, side < 0));
        return m.transformPosition(new Vector3f(p));
    }

    /**
     * Translation that, placed in front of {@code rot}, puts model point p of
     * an item held on {@code side} exactly at {@code target} (view space).
     */
    public static Matrix4f solve(int side, float equip, Matrix4f rot, Kind k,
                                 Vector3f p, Vector3f target) {
        Vector3f local = new Matrix4f(rot).mul(display(k, side < 0))
                .transformPosition(new Vector3f(p));
        Vector3f b = new Vector3f(side * 0.56f, -0.52f - 0.6f * equip, -0.72f);
        Vector3f t = new Vector3f(target).sub(b).sub(local);
        return new Matrix4f().translation(t).mul(rot);
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  Smoking-cycle hand pose (what the user tuned on their setup)
    // ═══════════════════════════════════════════════════════════════════════
    public static final float MOVE_X    = -0.30f;
    public static final float MOVE_Y    =  0.16f;
    public static final float MOVE_Z    =  0.24f;
    public static final float PITCH_DEG = -34f;
    public static final float ROLL_DEG  =  16f;
    /** Screen-plane spin per item (0 now that the cigar model is aligned). */
    public static float extraRollDeg(Kind k) {
        return 0f;
    }

    /** The "at the lips" transform, scaled by reach r in [0,1]. */
    public static Matrix4f smoke(int side, Kind k, float r) {
        float f = side;
        Matrix4f m = new Matrix4f().translation(MOVE_X * f * r, MOVE_Y * r, MOVE_Z * r);
        float extra = extraRollDeg(k);
        if (extra != 0f) m.rotateZ((float) Math.toRadians(extra * f * r));
        m.rotateX((float) Math.toRadians(PITCH_DEG * r));
        m.rotateZ((float) Math.toRadians(ROLL_DEG * f * r));
        return m;
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  Bare arm (vanilla renderPlayerArm chain, no swing, no equip)
    // ═══════════════════════════════════════════════════════════════════════

    /** Model-part space of the first-person arm -> view space. */
    public static Matrix4f armMatrix(int side) {
        float f = side;
        return new Matrix4f()
                .translate(f * 0.64f, -0.6f, -0.72f)
                .rotateY((float) Math.toRadians(f * 45))
                .translate(f * -1.0f, 3.6f, 3.5f)
                .rotateZ((float) Math.toRadians(f * 120))
                .rotateX((float) Math.toRadians(200))
                .rotateY((float) Math.toRadians(f * -135))
                .translate(f * 5.6f, 0, 0)
                .translate(-f * 5f / 16f, 2f / 16f, 0f);
    }

    /** Centre of the fist (end of the arm box). */
    public static Vector3f fistLocal(int side) {
        return new Vector3f(side > 0 ? -1f / 16f : 1f / 16f, 10.5f / 16f, 0f);
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  GESTURES
    // ═══════════════════════════════════════════════════════════════════════

    public enum Gesture { LIGHTER, MATCHES, PACK_DRAW, ASHTRAY, HOLDER_LOAD, HOLDER_SMOKE,
                          OFFER, LEAN_IN, ROLL, STUB_TRAY,
                          HAND_OUT, PASS_GIVE, TAKE, LIGHT_FOR, COUGH, CUT, VEND, FLICK, GRIND,
                          PULL, KEY_TURN }

    /** Output of one gesture evaluation (all matrices are EXTRA transforms). */
    public static final class Frame {
        public final Matrix4f act = new Matrix4f();
        public final Matrix4f sup = new Matrix4f();
        /** Support hand item not drawn (e.g. butt left in the ashtray). */
        public boolean supHidden;
        /** Draw a bare support arm with {@link #sup} as its extra transform. */
        public boolean supBareArm;
        /** Draw a bare acting arm with {@link #act} (empty main hand). */
        public boolean actBareArm;
        /** Acting hand's item not drawn (the butt has just been flicked away). */
        public boolean actHidden;
        /** Gesture flag from the packet (matches / taken / select-only, per gesture). */
        public boolean flag;
        /** Acting item should look lit (false = draw the unlit variant). */
        public boolean actLit = true;
        /** Support item should look lit (false = draw the unlit variant). */
        public boolean supLit = true;
        /** Extra item drawn in view space: model -> view (incl. -0.5 centre). */
        public boolean propOn;
        public Kind propKind = Kind.CIGARETTE;
        public final Matrix4f prop = new Matrix4f();
        /** Point of interest (flame on tip, tip in ashtray), view space. */
        public final Vector3f contact = new Vector3f();
        public float contactW;

        void reset() {
            act.identity(); sup.identity();
            supHidden = false; supBareArm = false; supLit = true;
            actBareArm = false; actLit = true; actHidden = false;
            propOn = false; propKind = Kind.CIGARETTE; prop.identity();
            contact.zero(); contactW = 0f;
        }
    }

    /** Gesture lengths in ticks (client-side only). */
    public static int ticks(Gesture g) {
        return switch (g) {
            case LIGHTER -> 40;
            case MATCHES -> 46;
            case PACK_DRAW -> 30;
            case ASHTRAY -> 32;     // == AshtrayItem.STUB_TICKS
            case HOLDER_LOAD -> 36;
            case HOLDER_SMOKE -> 46;
            case OFFER -> 26;
            case LEAN_IN -> 30;
            case ROLL -> 24;
            case STUB_TRAY -> 24;   // == AshtrayBlock.STUB_TICKS
            case HAND_OUT -> 120;   // held until taken / withdrawn (Sharing)
            case PASS_GIVE -> 14;
            case TAKE -> 20;        // grab at 7 ticks (Sharing.TAKE_GRAB)
            case LIGHT_FOR -> 34;
            case COUGH -> 26;
            case CUT -> 30;         // snip at 15 (CigarCutterItem.SNIP_TICK)
            case VEND -> 20;
            case FLICK -> 12;       // released at 8 (SmokingTickHandler)
            case GRIND -> 34;       // == GrinderItem.GRIND_TICKS
            case PULL -> 22;        // lever thrown at ~6 (SlotMachineBlockEntity.LEVER_BACK)
            case KEY_TURN -> 22;
        };
    }

    // Event moments (fraction of the gesture)
    public static final float LIGHT_AT    = 0.52f;
    public static final float MATCH_LIGHT = 0.56f;
    public static final float ASH_PRESS   = 0.34f;
    public static final float ASH_RELEASE = 0.80f;
    public static final float PACK_DROP   = 0.48f;
    public static final float PACK_LAND   = 0.64f;
    public static final float SNIP_AT     = 0.50f;
    public static final float FLICK_AT    = 0.66f;
    public static final float TAKE_AT     = 0.35f;

    /**
     * @param a   acting hand side (+1 right / -1 left on screen)
     * @param ak  what the acting hand holds
     * @param sk  what the support hand holds (EMPTY if nothing)
     */
    public static void evaluate(Gesture g, float t, int a, Kind ak, Kind sk,
                                float aEq, float sEq, Frame o) {
        evaluate(g, t, a, ak, sk, aEq, sEq, false, o);
    }

    public static void evaluate(Gesture g, float t, int a, Kind ak, Kind sk,
                                float aEq, float sEq, boolean flag, Frame o) {
        o.reset();
        o.flag = flag;
        switch (g) {
            case LIGHTER, MATCHES -> light(g == Gesture.MATCHES, t, a, ak, sk, aEq, sEq, o);
            case ASHTRAY -> ashtray(t, a, sk, aEq, sEq, o);
            case PACK_DRAW -> pack(t, a, sk, aEq, sEq, o);
            case HOLDER_LOAD -> holderLoad(t, a, o);
            case HOLDER_SMOKE -> holderSmoke(t, a, o);
            case OFFER -> offer(t, a, o);
            case LEAN_IN -> leanIn(t, a, ak, aEq, o);
            case ROLL -> roll(t, a, ak, sk, o);
            case STUB_TRAY -> stubTray(t, a, o);
            case HAND_OUT -> handOut(t, a, o);
            case PASS_GIVE -> passGive(t, a, ak, o);
            case TAKE -> take(t, a, ak, o);
            case LIGHT_FOR -> lightFor(t, a, ak, sk, aEq, o);
            case COUGH -> cough(t, a, ak, o);
            case CUT -> cut(t, a, sk, aEq, sEq, o);
            case VEND -> vend(t, a, ak, o);
            case FLICK -> flick(t, a, o);
            case GRIND -> grind(t, a, sk, o);
            case PULL -> pull(t, a, ak, o);
            case KEY_TURN -> keyTurn(t, a, ak, o);
        }
    }

    private static Kind smokeKind(Kind k) {
        return (k == Kind.CIGAR || k == Kind.HOLDER) ? k : Kind.CIGARETTE;
    }

    // ── Lighter / matches ─────────────────────────────────────────────────
    //  0.00-0.30  cigarette goes to the lips; igniter comes up
    //  (matches)  0.10-0.30 strike across the box first
    //  0.36-0.74  flame held ON the foot of the cigarette, two little draws
    //  LIGHT_AT   it catches (render switches to the lit item, puff of smoke)
    //  0.74-0.95  igniter drops away (match gets shaken out); cig lowers
    private static void light(boolean match, float t, int a, Kind ak, Kind sk,
                              float aEq, float sEq, Frame o) {
        int s = -a;
        Kind cig = smokeKind(sk);
        Kind ign = match ? Kind.MATCHES : Kind.LIGHTER;
        float lightAt = match ? MATCH_LIGHT : LIGHT_AT;

        // Support: to the lips and back, with two small draws while lighting
        float lips = Ease.ramp(t, 0.02f, 0.30f) * (1f - Ease.ramp(t, 0.80f, 1.0f));
        float draws = Ease.bell(t, 0.42f, 0.56f) + 0.7f * Ease.bell(t, 0.56f, 0.70f);
        o.sup.set(smoke(s, cig, lips)).translateLocal(0f, 0f, 0.012f * draws);
        // Eyes down onto the tip: swing the cig up about the mouth so the
        // lighting happens in view instead of at the bottom edge.
        o.sup.set(inView(s, sEq, new Matrix4f()
                .translate(0f, -0.16f, 0f)
                .rotateX((float) Math.toRadians(16f * lips))
                .rotateY((float) Math.toRadians(-s * 8f * lips))
                .translate(0f, 0.16f, 0f), o.sup));
        o.supLit = t >= lightAt;

        Vector3f foot = toView(s, sEq, o.sup, cig, foot(cig));

        // Igniter orientation: flame up, leaning a touch toward the cig,
        // face turned to the camera so you can see it.
        float tremble = Ease.bell(t, 0.34f, 0.78f);
        float wob = (float) Math.sin(t * 61f) * 1.2f * tremble;
        Matrix4f r = orient(ign, a,
                ign == Kind.MATCHES ? new Vector3f(1f, 0.85f, 0f) : new Vector3f(0f, 1f, 0f),
                new Vector3f(0f, 0f, 1f),
                new Vector3f(-a * 0.22f, 1f, 0.10f),
                new Vector3f(-a * 0.30f, 0.10f, 1f));
        r = rot(0f, 0f, wob).mul(r);

        Vector3f target = new Vector3f(foot).add(0f, -0.010f, 0.004f);
        Matrix4f atFoot = solve(a, aEq, r, ign, flame(ign), target);

        float come = Ease.ramp(t, match ? 0.06f : 0.10f, match ? 0.42f : 0.40f);
        float go = Ease.ramp(t, 0.74f, 0.88f);
        float back = Ease.ramp(t, 0.88f, 1.0f);

        Matrix4f m = lerp(new Matrix4f(), atFoot, come);
        if (match) {
            // Strike: quick swipe across the box before coming up
            float strike = Ease.bell(t, 0.08f, 0.28f);
            m = new Matrix4f().translation(-a * 0.10f * strike, 0.05f * strike, 0.02f * strike)
                    .rotateZ((float) Math.toRadians(-a * 22f * strike)).mul(m);
        } else {
            // Thumb flick on the wheel as it rises
            float flick = Ease.bell(t, 0.12f, 0.24f);
            m = new Matrix4f().rotateZ((float) Math.toRadians(a * 10f * flick)).mul(m);
        }
        if (go > 0f) {
            float shake = match ? (float) Math.sin(t * 90f) * 14f * Ease.bell(t, 0.72f, 0.92f) : 0f;
            Matrix4f away = new Matrix4f().translation(a * 0.10f, -0.42f, 0.06f)
                    .rotateZ((float) Math.toRadians(-a * 20f + shake));
            m = lerp(m, away, go);
            // ...and back up from below, like vanilla's re-equip
            if (back > 0f) m = lerp(away, new Matrix4f(), back);
        }
        o.act.set(m);

        o.contact.set(foot);
        o.contactW = come * (1f - go);
    }

    // ── Ashtray ───────────────────────────────────────────────────────────
    //  0.00-0.24  ashtray to the middle, dish toward you; cig hovers over it
    //  0.24-ASH_PRESS  pressed down, lit end into the dish (smoke + hiss)
    //  ...-0.78  ground out: twisting, tip circling the contact point
    //  ASH_RELEASE  butt let go (stays in the tray), hand withdraws
    //  0.80-1.00  ashtray returns to rest with the butt in it
    private static void ashtray(float t, int a, Kind sk, float aEq, float sEq, Frame o) {
        int s = -a;
        Kind cig = smokeKind(sk);

        float bring = Ease.ramp(t, 0.0f, 0.24f);
        float away = Ease.ramp(t, 0.86f, 0.94f);   // dips off-screen to "empty" it
        float back = Ease.ramp(t, 0.94f, 1.0f);    // ...and comes back up
        Matrix4f trayRot = orient(Kind.ASHTRAY, a,
                new Vector3f(0f, 1f, 0f), new Vector3f(0f, 0f, 1f),
                new Vector3f(0f, 1f, -0.30f), new Vector3f(a * 0.10f, 0.30f, 1f));
        Vector3f trayAt = new Vector3f(a * 0.10f, -0.25f, -0.62f);
        Matrix4f trayHeld = solve(a, aEq, trayRot, Kind.ASHTRAY, ashtrayCenter(), trayAt);
        // little "receive" dip when the cig presses in
        float dip = Ease.bell(t, ASH_PRESS - 0.06f, ASH_PRESS + 0.14f);
        trayHeld.translateLocal(0f, -0.012f * dip, 0f);
        Matrix4f tray = lerp(new Matrix4f(), trayHeld, bring);
        Matrix4f below = new Matrix4f().translation(a * 0.05f, -0.45f, 0.04f);
        if (away > 0f) tray = lerp(tray, below, away);
        if (back > 0f) tray = lerp(below, new Matrix4f(), back);
        o.act.set(tray);

        Vector3f dish = toView(a, aEq, o.act, Kind.ASHTRAY, ashtrayCenter());

        // Cigarette: lit end down into the dish, leaning away from you
        float press = Ease.ramp(t, 0.22f, ASH_PRESS);
        float grindT = Ease.clamp01((t - ASH_PRESS) / (0.78f - ASH_PRESS));
        float grindEnv = Ease.bell(t, ASH_PRESS - 0.02f, 0.80f);
        float twist = (float) Math.sin(grindT * Math.PI * 4.0) * 28f * (float) Math.sqrt(grindEnv);
        float circle = grindEnv * 0.010f;
        double ang = grindT * Math.PI * 4.0;

        Vector3f down = new Vector3f(a * 0.68f, -0.52f, -0.52f).normalize();
        Matrix4f cigRot = orient(cig, s, axis(cig), new Vector3f(0f, 0f, 1f),
                down, new Vector3f(s * 0.35f, 0.25f, 1f));
        cigRot = new Matrix4f().rotate((float) Math.toRadians(twist), down).mul(cigRot);

        Vector3f tipAt = new Vector3f(dish)
                .add((float) Math.cos(ang) * circle, 0.11f * (1f - press) - 0.006f * press,
                        (float) Math.sin(ang) * circle * 0.5f);
        Matrix4f held = solve(s, sEq, cigRot, cig, foot(cig), tipAt);

        float reach = Ease.ramp(t, 0.04f, 0.24f);
        o.sup.set(lerp(new Matrix4f(), held, reach));
        // ember crushed out shortly after the press
        o.supLit = t < ASH_PRESS + 0.08f;

        if (t >= ASH_RELEASE) {
            // Let go: the (still technically held) item is hidden and the
            // butt is drawn as a prop that topples onto the rim and rides
            // the tray away.
            o.supHidden = true;
            float fall = Ease.ramp(t, ASH_RELEASE, ASH_RELEASE + 0.07f);
            Vector3f rest = new Vector3f(a * 0.85f, -0.20f, 0.45f).normalize();
            Vector3f dir = new Vector3f(down).lerp(rest, fall).normalize();
            Matrix4f buttRot = orient(cig, s, axis(cig), new Vector3f(0f, 0f, 1f),
                    dir, new Vector3f(0f, 0.6f, 1f));
            Matrix4f frozen = solve(s, sEq, buttRot, cig, foot(cig),
                    new Vector3f(dish).add(0f, -0.004f, 0f));
            o.propOn = t < 0.93f;
            o.propKind = cig;
            o.prop.set(base(s, sEq).mul(frozen).mul(display(cig, s < 0)));
        }

        o.contact.set(dish);
        o.contactW = press * (1f - Ease.ramp(t, 0.78f, 0.86f));
    }

    // ── Cigarette pack ────────────────────────────────────────────────────
    //  0.00-0.20  pack up to the middle, other hand comes up palm-ready
    //  0.20-0.44  two taps: a cigarette works its way out of the top
    //  PACK_DROP  pack tips over, cigarette slides out and drops...
    //  PACK_LAND  ...into the other hand (small bounce)
    //  0.72-1.00  hand closes and pockets it; pack returns
    private static void pack(float t, int a, Kind sk, float aEq, float sEq, Frame o) {
        int s = -a;

        float bring = Ease.ramp(t, 0.0f, 0.20f) * (1f - Ease.ramp(t, 0.80f, 1.0f));
        float taps = Ease.bell(t, 0.22f, 0.32f) + Ease.bell(t, 0.32f, 0.42f);
        float tip = Ease.ramp(t, 0.40f, PACK_DROP + 0.04f) * (1f - Ease.ramp(t, 0.66f, 0.80f));

        // Pack: top toward the other hand, tipping over as it pours
        float lean = 18f + 52f * tip;
        Vector3f up = new Vector3f(s * (float) Math.sin(Math.toRadians(lean)),
                (float) Math.cos(Math.toRadians(lean)), -0.1f);
        Matrix4f packRot = orient(Kind.PACK, a, new Vector3f(0f, 1f, 0f), new Vector3f(0f, 0f, 1f),
                up, new Vector3f(a * 0.15f, 0.1f, 1f));
        packRot.scale(0.82f);
        Vector3f packAt = new Vector3f(a * 0.14f, -0.05f - 0.025f * taps, -0.80f);
        Matrix4f packHeld = solve(a, aEq, packRot, Kind.PACK, packMouth(), packAt);
        o.act.set(lerp(new Matrix4f(), packHeld, bring));

        // Receiving hand: palm under the pack's mouth, slightly to the side
        float rise = Ease.ramp(t, 0.06f, 0.26f) * (1f - Ease.ramp(t, 0.72f, 0.96f));
        float catchBob = Ease.bell(t, PACK_LAND - 0.02f, PACK_LAND + 0.10f);
        Vector3f palmAt = new Vector3f(packAt).add(s * 0.17f, -0.21f - 0.02f * catchBob, 0.06f);
        Vector3f restPalm;
        Matrix4f supHeld;
        if (sk == Kind.EMPTY) {
            o.supBareArm = true;
            Matrix4f arm = armMatrix(s);
            // Aim the forearm up and away from you (foreshortened, like a
            // hand held out to catch), knuckles toward the pack.
            Vector3f along = arm.transformDirection(new Vector3f(0f, 1f, 0f)).normalize();
            Vector3f across = arm.transformDirection(new Vector3f(0f, 0f, 1f)).normalize();
            Matrix4f armRot = alignAxes(along, across,
                    new Vector3f(-s * 0.20f, 0.55f, -0.80f), new Vector3f(0f, 1f, 0.3f));
            Vector3f local = new Matrix4f(armRot).mul(arm).transformPosition(fistLocal(s));
            supHeld = new Matrix4f().translation(new Vector3f(palmAt).sub(local)).mul(armRot);
            restPalm = arm.transformPosition(fistLocal(s));
        } else {
            Kind k = sk;
            Matrix4f r = rot(-25f, 0f, s * 10f);
            supHeld = solve(s, sEq, r, k, new Vector3f(0.5f, 0.5f, 0.5f), palmAt);
            restPalm = toView(s, sEq, new Matrix4f(), k, new Vector3f(0.5f, 0.5f, 0.5f));
        }
        // pocket it: after catching, the hand drops away down/out
        float pocket = Ease.ramp(t, 0.74f, 0.96f);
        // a bare off hand is not drawn by vanilla at rest, so it rises
        // in from below the screen instead of from the vanilla rest pose
        Matrix4f restPose = sk == Kind.EMPTY
                ? new Matrix4f(supHeld).translateLocal(s * 0.05f, -0.60f, 0.05f)
                : new Matrix4f();
        Matrix4f sup = lerp(restPose, supHeld, rise);
        sup.translateLocal(s * 0.10f * pocket, -0.30f * pocket, 0f);
        o.sup.set(sup);

        Vector3f palmNow = sk == Kind.EMPTY
                ? new Matrix4f(sup).mul(armMatrix(s)).transformPosition(fistLocal(s))
                : toView(s, sEq, sup, sk, new Vector3f(0.5f, 0.5f, 0.5f));

        // Land ON the hand, not in it (the first-person arm is 0.25 wide)
        float onTop = sk == Kind.EMPTY ? 0.128f : 0.05f;

        // The cigarette prop
        Matrix4f packView = base(a, aEq).mul(o.act).mul(displayNoCenter(Kind.PACK, a < 0));
        Vector3f mouth = toView(a, aEq, o.act, Kind.PACK, packMouth());
        Vector3f packUp = new Matrix4f(packView).transformDirection(new Vector3f(0f, 1f, 0f)).normalize();
        float out = 0.35f * Ease.ramp(t, 0.22f, 0.32f) + 0.35f * Ease.ramp(t, 0.32f, 0.42f)
                + 0.30f * Ease.ramp(t, 0.42f, PACK_DROP);
        float scale = 0.42f;
        if (t > 0.20f && t < 0.97f) {
            o.propOn = true;
            o.propKind = Kind.CIGARETTE;
            Matrix4f cigRot;
            Vector3f center;
            if (t < PACK_DROP) {
                // sliding out along the pack axis (half hidden inside)
                cigRot = alignAxes(new Vector3f(1f, 0f, 0f), new Vector3f(0f, 0f, 1f),
                        new Vector3f(packUp), new Vector3f(a * 0.2f, 0.1f, 1f));
                center = new Vector3f(mouth).fma((out - 0.45f) * scale, packUp);
            } else {
                // free fall, tumbling, onto the palm
                float u = Ease.clamp01((t - PACK_DROP) / (PACK_LAND - PACK_DROP));
                Vector3f from = new Vector3f(mouth).fma(0.12f * scale, packUp);
                Vector3f to = new Vector3f(palmNow).add(0f, onTop, 0f);
                center = new Vector3f(from).lerp(to, u * u * (3f - 2f * u * 0.6f));
                center.y += 0.06f * (float) Math.sin(Math.PI * u) * (1f - u);
                float spin = Ease.smooth(u);
                Vector3f lay = new Vector3f(s * 0.9f, -0.15f, -0.4f);
                Vector3f dir = new Vector3f(packUp).lerp(lay, spin).normalize();
                cigRot = alignAxes(new Vector3f(1f, 0f, 0f), new Vector3f(0f, 0f, 1f),
                        dir, new Vector3f(0f, 0.6f, 1f));
                if (u >= 1f) {
                    // resting across the palm, riding the hand
                    center.set(palmNow).add(0f, onTop, 0f);
                }
            }
            o.prop.identity().translation(center).mul(cigRot).scale(scale)
                    .translate(-0.5f, -0.5f, -0.5f);
        }

        o.contact.set(palmNow);
        o.contactW = t >= PACK_LAND ? 1f : 0f;
    }

    // ── Offer: hand held out (sharing, lighting someone, dipping into a flame)
    //  0.00-0.28  arm goes out, the item turned toward the other person
    //  0.28-0.72  held there with a small steadying bob
    //  0.72-1.00  back in
    private static void offer(float t, int a, Frame o) {
        float e = Ease.ramp(t, 0f, 0.28f) * (1f - Ease.ramp(t, 0.72f, 1f));
        float bob = (float) Math.sin(t * Math.PI * 4f) * Ease.bell(t, 0.25f, 0.75f);
        o.act.set(pose(-a * 0.12f * e, 0.07f * e + 0.006f * bob, -0.22f * e,
                10f * e, -a * 12f * e, -a * 6f * e));
    }

    // ── Lean in: smoke to the lips while someone else lights it
    //  0.00-0.30  up to the lips, eyes down onto the tip
    //  0.40-0.70  two little draws while it catches
    //  0.78-1.00  back down
    private static void leanIn(float t, int a, Kind ak, float aEq, Frame o) {
        Kind cig = smokeKind(ak);
        float lips = Ease.ramp(t, 0.02f, 0.30f) * (1f - Ease.ramp(t, 0.78f, 1.0f));
        float draws = Ease.bell(t, 0.40f, 0.55f) + 0.7f * Ease.bell(t, 0.55f, 0.70f);
        Matrix4f m = smoke(a, cig, lips).translateLocal(0f, 0f, 0.012f * draws);
        o.act.set(inView(a, aEq, new Matrix4f()
                .translate(0f, -0.16f, 0f)
                .rotateX((float) Math.toRadians(16f * lips))
                .rotateY((float) Math.toRadians(-a * 8f * lips))
                .translate(0f, 0.16f, 0f), m));
        o.actLit = t >= 0.45f;
    }

    // ── Roll: both hands on the table, rolling the paper/wrapper back and
    //  forth under the fingers (three strokes), then lifting off
    private static void roll(float t, int a, Kind ak, Kind sk, Frame o) {
        int s = -a;
        float e = Ease.ramp(t, 0f, 0.18f) * (1f - Ease.ramp(t, 0.82f, 1f));
        float stroke = (float) Math.sin((t - 0.12f) * Math.PI * 6f) * Ease.bell(t, 0.10f, 0.90f);
        o.actBareArm = ak == Kind.EMPTY;
        o.supBareArm = sk == Kind.EMPTY;
        // the two hands push in opposite directions, like rolling under the palms
        o.act.set(rollHand(a, ak, e, stroke, false));
        o.sup.set(rollHand(s, sk, e, -stroke, true));
    }

    /**
     * One hand of the rolling gesture. A bare arm is aimed forward and down
     * so the fist lands on the table in front of you, lower middle of the
     * screen (moving the vanilla rest pose down just pushed it off screen).
     * A hand holding something gets a milder lean-in instead.
     */
    private static Matrix4f rollHand(int side, Kind k, float e, float stroke, boolean offHand) {
        if (k != Kind.EMPTY) {
            return pose(-side * 0.10f * e, -0.04f * e, -0.04f * e + 0.04f * stroke * e,
                    -10f * e, side * 3f * stroke * e, -side * 6f * e);
        }
        Matrix4f arm = armMatrix(side);
        Vector3f along = arm.transformDirection(new Vector3f(0f, 1f, 0f)).normalize();
        Vector3f across = arm.transformDirection(new Vector3f(0f, 0f, 1f)).normalize();
        // forearm reaching away and down onto the table, palm turned down;
        // the stroke also rolls the wrist a little
        Matrix4f armRot = alignAxes(along, across,
                new Vector3f(-side * 0.30f, 0.10f - 0.06f * stroke, -1f),
                new Vector3f(0.12f * stroke * side, 1f, 0.25f));
        Vector3f fist = new Matrix4f(armRot).mul(arm).transformPosition(fistLocal(side));
        Vector3f target = new Vector3f(side * (0.15f + 0.015f * stroke), -0.27f, -0.72f + 0.06f * stroke);
        Matrix4f held = new Matrix4f().translation(target.sub(fist)).mul(armRot);
        // main arm blends from vanilla's rest pose; a bare off arm is not
        // drawn at rest, so it rises in from below the screen instead
        Matrix4f rest = offHand ? new Matrix4f().translation(0f, -0.65f, 0.05f).mul(held) : new Matrix4f();
        return lerp(rest, held, e);
    }

    // ── Stub out in a placed ashtray: down onto the dish, ground out with a
    //  few twists, hand comes back up empty
    private static void stubTray(float t, int a, Frame o) {
        float press = Ease.ramp(t, 0.04f, 0.30f) * (1f - Ease.ramp(t, 0.84f, 1f));
        float env = Ease.bell(t, 0.28f, 0.84f);
        float g = Ease.clamp01((t - 0.28f) / 0.56f);
        float twist = (float) Math.sin(g * Math.PI * 4f) * 16f * (float) Math.sqrt(env);
        float push = Ease.bell(t, 0.26f, 0.40f);
        o.act.set(pose(-a * 0.10f * press, -0.22f * press - 0.02f * push, -0.20f * press,
                -40f * press, 0f, a * twist));
        o.actLit = t < 0.34f;
    }

    // ── Holder (kept from before, as smooth poses) ────────────────────────
    private static void holderLoad(float t, int a, Frame o) {
        float f = a;
        float bring = Ease.ramp(t, 0f, 0.34f) * (1f - Ease.ramp(t, 0.70f, 1f));
        float pinch = Ease.bell(t, 0.34f, 0.58f);
        o.act.set(pose(f * -0.18f * bring, 0.14f * bring + 0.006f * pinch, 0.14f * bring,
                -18f * bring - 4f * pinch, 8f * bring, 6f * bring));
        float fs = -f;
        o.sup.set(pose(fs * -0.14f * bring, 0.12f * bring, 0.12f * bring,
                -14f * bring, -6f * bring, -5f * bring));
    }

    private static void holderSmoke(float t, int a, Frame o) {
        float f = a;
        float sip = Ease.ramp(t, 0f, 0.22f) * (1f - Ease.ramp(t, 0.64f, 1f));
        float puff = Ease.bell(t, 0.22f, 0.46f);
        o.act.set(pose(f * -0.38f * sip, 0.30f * sip, 0.26f * sip,
                -30f * sip, 16f * sip, -12f * puff + 14f * sip));
        float fs = -f;
        o.sup.set(pose(fs * -0.06f * sip, 0.10f * sip, 0.08f * sip,
                -8f * sip, -4f * sip, -4f * sip));
    }


    // ═══════════════════════════════════════════════════════════════════════
    //  Two-player + newer gestures
    // ═══════════════════════════════════════════════════════════════════════

    /** Item held out toward someone (also the start pose of PASS_GIVE). */
    private static Matrix4f heldOut(int a, float e, float push) {
        return pose(-a * 0.15f * e, 0.07f * e, -0.27f * e - 0.07f * push,
                8f * e, -a * 14f * e, -a * 6f * e);
    }

    /**
     * Bare arm aimed along {@code dir} with the fist on {@code fistTarget}
     * (view space), blended in by e. A bare OFF arm is not drawn by vanilla
     * at rest, so it rises in from below the screen instead (fromBelow).
     */
    private static Matrix4f reachArm(int side, float e, Vector3f fistTarget, Vector3f dir, boolean fromBelow) {
        Matrix4f arm = armMatrix(side);
        Vector3f along = arm.transformDirection(new Vector3f(0f, 1f, 0f)).normalize();
        Vector3f across = arm.transformDirection(new Vector3f(0f, 0f, 1f)).normalize();
        Matrix4f armRot = alignAxes(along, across, dir, new Vector3f(0f, 1f, 0.2f));
        Vector3f fist = new Matrix4f(armRot).mul(arm).transformPosition(fistLocal(side));
        Matrix4f held = new Matrix4f().translation(new Vector3f(fistTarget).sub(fist)).mul(armRot);
        Matrix4f rest = fromBelow ? new Matrix4f().translation(0f, -0.65f, 0.05f).mul(held) : new Matrix4f();
        return lerp(rest, held, e);
    }

    // ── Hand out: holding a smoke out for someone to take (until taken)
    private static void handOut(float t, int a, Frame o) {
        float e = Ease.ramp(t, 0f, 0.06f) * (1f - Ease.ramp(t, 0.95f, 1f));
        float bob = (float) Math.sin(t * Math.PI * 9f) * 0.004f * e;
        Matrix4f m = heldOut(a, e, 0f);
        m.translateLocal(0f, bob, 0f);
        o.act.set(m);
    }

    // ── Pass/give: a little push forward as it is taken, then back in.
    //  (flag = it was taken: the item leaves the hand half way through)
    private static void passGive(float t, int a, Kind ak, Frame o) {
        float e = 1f - Ease.ramp(t, 0.30f, 1f);
        float push = o.flag ? Ease.bell(t, 0f, 0.45f) : 0f;
        if (ak == Kind.EMPTY) {
            o.actBareArm = true;
            o.act.set(new Matrix4f().translation(-a * 0.12f * e, 0.06f * e, -0.22f * e - 0.05f * push));
            return;
        }
        o.act.set(heldOut(a, e, push));
    }

    // ── Take: reach out, close the fingers on it, bring it in
    private static void take(float t, int a, Kind ak, Frame o) {
        float e = Ease.ramp(t, 0f, TAKE_AT) * (1f - Ease.ramp(t, 0.55f, 1f));
        float grip = Ease.bell(t, TAKE_AT - 0.08f, TAKE_AT + 0.14f);
        if (ak == Kind.EMPTY) {
            o.actBareArm = true;
            Vector3f fist = new Vector3f(a * 0.10f, -0.20f - 0.01f * grip, -0.92f);
            o.act.set(reachArm(a, e, fist, new Vector3f(-a * 0.25f, 0.08f, -1f), false));
            return;
        }
        // it is in the hand now: carried back in from where it was taken
        o.act.set(pose(-a * 0.22f * e, 0.12f * e, -0.30f * e, 6f * e, -a * 10f * e, -a * 4f * e));
    }

    // ── Light for someone: lighter / match held out at their face, the
    //  other hand cupped round the flame, until it catches
    private static void lightFor(float t, int a, Kind ak, Kind sk, float aEq, Frame o) {
        boolean match = o.flag;
        Kind ign = match ? Kind.MATCHES : Kind.LIGHTER;
        int s = -a;
        float e = Ease.ramp(t, 0.04f, 0.30f) * (1f - Ease.ramp(t, 0.80f, 1f));
        float tremble = Ease.bell(t, 0.30f, 0.80f);
        float wob = (float) Math.sin(t * 57f) * 1.0f * tremble;

        Matrix4f r = orient(ign, a,
                ign == Kind.MATCHES ? new Vector3f(1f, 0.85f, 0f) : new Vector3f(0f, 1f, 0f),
                new Vector3f(0f, 0f, 1f),
                new Vector3f(a * 0.10f, 1f, -0.15f),
                new Vector3f(-a * 0.25f, 0.10f, 1f));
        r = rot(0f, 0f, wob).mul(r);
        Vector3f flameAt = new Vector3f(a * 0.04f, -0.10f, -0.95f);
        Matrix4f held = solve(a, aEq, r, ign, flame(ign), flameAt);
        Matrix4f m = lerp(new Matrix4f(), held, e);
        if (match) {
            float strike = Ease.bell(t, 0.04f, 0.22f);
            m = new Matrix4f().translation(-a * 0.08f * strike, 0.04f * strike, 0f)
                    .rotateZ((float) Math.toRadians(-a * 20f * strike)).mul(m);
        } else {
            float flick = Ease.bell(t, 0.12f, 0.26f);
            m = new Matrix4f().rotateZ((float) Math.toRadians(a * 9f * flick)).mul(m);
        }
        o.act.set(m);

        // cupping hand on the far side of the flame, out of the wind
        if (sk == Kind.EMPTY) {
            o.supBareArm = true;
            Vector3f cup = new Vector3f(flameAt).add(s * 0.10f, -0.03f, 0.05f);
            o.sup.set(reachArm(s, e, cup, new Vector3f(a * 0.35f, 0.15f, -1f), true));
        } else {
            o.sup.set(pose(-s * 0.08f * e, 0.05f * e, -0.08f * e, 0f, s * 6f * e, 0f));
        }
        o.contact.set(flameAt);
        o.contactW = Ease.ramp(t, 0.20f, 0.30f) * (1f - Ease.ramp(t, 0.78f, 0.84f));
    }

    // ── Cough: fist to the mouth, three splutters
    private static void cough(float t, int a, Kind ak, Frame o) {
        float e = Ease.ramp(t, 0f, 0.16f) * (1f - Ease.ramp(t, 0.80f, 1f));
        float jolt = Ease.bell(t, 0.10f, 0.26f) + Ease.bell(t, 0.36f, 0.52f) + 0.8f * Ease.bell(t, 0.62f, 0.78f);
        if (ak == Kind.EMPTY) {
            o.actBareArm = true;
            Vector3f fist = new Vector3f(a * 0.06f, -0.30f - 0.025f * jolt, -0.46f + 0.02f * jolt);
            o.act.set(reachArm(a, e, fist, new Vector3f(-a * 0.55f, 0.55f, -0.62f), false));
            return;
        }
        // something in the hand: it drops away while you splutter
        o.act.set(pose(a * 0.04f * e, -0.10f * e - 0.03f * jolt, 0.02f * jolt, -6f * jolt, 0f, a * 4f * jolt));
    }

    // ── Cigar cutter: cigar to the middle, cutter onto its head, SNAP,
    //  the cap drops off
    private static void cut(float t, int a, Kind sk, float aEq, float sEq, Frame o) {
        int s = -a;
        Kind cig = sk == Kind.CIGAR ? Kind.CIGAR : Kind.CIGARETTE;
        float bring = Ease.ramp(t, 0f, 0.26f) * (1f - Ease.ramp(t, 0.78f, 1f));
        float come = Ease.ramp(t, 0.12f, 0.40f) * (1f - Ease.ramp(t, 0.62f, 0.86f));
        float snap = Ease.bell(t, SNIP_AT - 0.06f, SNIP_AT + 0.08f);

        // cigar across the middle of the screen, head toward the cutter hand
        Matrix4f cigRot = orient(cig, s, axis(cig), new Vector3f(0f, 0f, 1f),
                new Vector3f(s * 1f, -0.08f, -0.18f), new Vector3f(0f, 0.35f, 1f));
        Vector3f headAt = new Vector3f(a * 0.04f, -0.19f - 0.006f * snap, -0.64f);
        Matrix4f cigHeld = solve(s, sEq, cigRot, cig, head(cig), headAt);
        o.sup.set(lerp(new Matrix4f(), cigHeld, bring));
        Vector3f head = toView(s, sEq, o.sup, cig, head(cig));

        // cutter: face to the camera, the hole slid over the head
        Matrix4f cutRot = orient(Kind.CUTTER, a, new Vector3f(1f, 0f, 0f), new Vector3f(0f, 0f, 1f),
                new Vector3f(0.10f, 1f, 0.05f), new Vector3f(-a * 0.15f, 0.15f, 1f));
        cutRot = rot(0f, 0f, -a * 4f * snap).mul(cutRot);
        Vector3f holeAt = new Vector3f(head).add(a * 0.012f, 0.002f, 0.004f);
        Matrix4f cutHeld = solve(a, aEq, cutRot, Kind.CUTTER, cutterHole(), holeAt);
        o.act.set(lerp(new Matrix4f(), cutHeld, come));

        // the cap: falls away after the snip
        if (t >= SNIP_AT && t < 0.84f) {
            float u = (t - SNIP_AT) / 0.34f;
            Vector3f c = new Vector3f(head).add(a * (0.02f + 0.05f * u), -0.55f * u * u, 0.06f * u);
            o.propOn = true;
            o.propKind = cig;
            o.prop.identity().translation(c).rotateZ((float) Math.toRadians(a * 400f * u))
                    .scale(0.10f).translate(-0.5f, -0.5f, -0.5f);
        }
        o.contact.set(head);
        o.contactW = snap;
    }

    // ── Vending machine: coin into the slot, press the button
    //  (flag = just pressing the selector button)
    private static void vend(float t, int a, Kind ak, Frame o) {
        float e = Ease.ramp(t, 0f, 0.20f) * (1f - Ease.ramp(t, 0.75f, 1f));
        float push = o.flag ? Ease.bell(t, 0.18f, 0.55f)
                : Ease.bell(t, 0.14f, 0.40f) + Ease.bell(t, 0.46f, 0.70f);
        // the coin slot is a little higher than the button
        float up = o.flag ? 0.02f : 0.10f * (1f - Ease.ramp(t, 0.40f, 0.50f));
        if (ak == Kind.EMPTY) {
            o.actBareArm = true;
            o.act.set(new Matrix4f().translation(-a * 0.16f * e, (0.10f + up) * e, -0.26f * e - 0.08f * push));
            return;
        }
        o.act.set(pose(-a * 0.20f * e, (0.08f + up) * e, -0.24f * e - 0.08f * push,
                -6f * e, -a * 12f * e, -a * 8f * e));
    }

    // ── Flick the finished butt away
    private static void flick(float t, int a, Frame o) {
        float wind = Ease.bell(t, 0f, FLICK_AT);
        float snap = Ease.ramp(t, 0.48f, FLICK_AT) * (1f - Ease.ramp(t, 0.72f, 1f));
        o.act.set(pose(-a * 0.05f * wind + a * 0.03f * snap, 0.04f * wind + 0.06f * snap,
                -0.03f * wind - 0.14f * snap, -14f * wind + 26f * snap, 0f, a * 10f * wind));
        o.actHidden = t >= FLICK_AT;
    }

    // ── Slot machine lever: reach up and to the side, grab, yank it down
    private static void pull(float t, int a, Kind ak, Frame o) {
        float reach = Ease.ramp(t, 0f, 0.24f);
        float yank = Ease.ramp(t, 0.24f, 0.40f);
        float back = Ease.ramp(t, 0.58f, 1f);
        float e = reach * (1f - back);
        float jolt = Ease.bell(t, 0.36f, 0.52f);
        if (ak == Kind.EMPTY) {
            o.actBareArm = true;
            o.act.set(new Matrix4f().translation(a * 0.10f * e, (0.26f - 0.34f * yank) * e - 0.02f * jolt,
                    -0.22f * e));
            return;
        }
        o.act.set(pose(a * 0.10f * e, (0.24f - 0.32f * yank) * e - 0.02f * jolt, -0.18f * e,
                (12f - 40f * yank) * e, 0f, -a * 10f * e));
    }

    // ── Key: into the lock, a quarter turn (flag = locking: the other way)
    private static void keyTurn(float t, int a, Kind ak, Frame o) {
        float e = Ease.ramp(t, 0f, 0.26f) * (1f - Ease.ramp(t, 0.72f, 1f));
        float push = Ease.bell(t, 0.18f, 0.36f);
        float turn = Ease.ramp(t, 0.34f, 0.52f) * (1f - Ease.ramp(t, 0.66f, 0.80f));
        float dir = o.flag ? -1f : 1f;
        o.act.set(pose(-a * 0.20f * e, 0.10f * e, -0.24f * e - 0.06f * push,
                -8f * e, -a * 10f * e, a * dir * 80f * turn));
    }

    // ── Grinder: both hands on it, a few twists
    private static void grind(float t, int a, Kind sk, Frame o) {
        int s = -a;
        float e = Ease.ramp(t, 0f, 0.18f) * (1f - Ease.ramp(t, 0.84f, 1f));
        float twist = (float) Math.sin((t - 0.16f) * Math.PI * 7f) * 28f * Ease.bell(t, 0.14f, 0.86f);
        o.act.set(pose(-a * 0.26f * e, 0.12f * e, -0.10f * e, -24f * e, -a * 8f * e, a * twist * e));
        if (sk == Kind.EMPTY) {
            o.supBareArm = true;
            Vector3f fist = new Vector3f(s * 0.12f, -0.26f, -0.70f);
            o.sup.set(reachArm(s, e, fist, new Vector3f(a * 0.30f, 0.20f, -1f), true));
        } else {
            o.sup.set(pose(-s * 0.20f * e, 0.08f * e, -0.08f * e, -18f * e, s * 6f * e, -s * twist * 0.6f * e));
        }
    }

    /**
     * Apply a VIEW-space transform V on top of a hand's extra:
     * base * result = V * base * extra.
     */
    public static Matrix4f inView(int side, float equip, Matrix4f v, Matrix4f extra) {
        Matrix4f b = base(side, equip);
        return new Matrix4f(b).invert().mul(v).mul(b).mul(extra);
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  Orientation helpers
    // ═══════════════════════════════════════════════════════════════════════

    /** Long axis (head -> foot) of a smokable sprite, model space. */
    public static Vector3f axis(Kind k) {
        return new Vector3f(foot(k)).sub(head(k)).normalize();
    }

    /** Rotation mapping the orthonormalised frame (a1,b1) onto (a2,b2). */
    public static Matrix4f alignAxes(Vector3f a1, Vector3f b1, Vector3f a2, Vector3f b2) {
        Matrix4f s = frame(a1, b1), d = frame(a2, b2);
        return d.mul(s.transpose());
    }

    private static Matrix4f frame(Vector3f a, Vector3f b) {
        Vector3f x = new Vector3f(a).normalize();
        Vector3f z = new Vector3f(x).cross(b).normalize();     // a x b
        Vector3f y = new Vector3f(z).cross(x).normalize();     // in the a/b plane
        return new Matrix4f(
                x.x, x.y, x.z, 0f,
                y.x, y.y, y.z, 0f,
                z.x, z.y, z.z, 0f,
                0f, 0f, 0f, 1f);
    }

    /**
     * EXTRA rotation so that, after the item's own display transform, the
     * model-space directions (ma, mb) end up pointing along (va, vb) in view
     * space. ma/mb are e.g. the sprite's long axis and its face normal.
     */
    public static Matrix4f orient(Kind k, int side, Vector3f ma, Vector3f mb,
                                  Vector3f va, Vector3f vb) {
        Matrix4f d = display(k, side < 0);
        Vector3f da = d.transformDirection(new Vector3f(ma)).normalize();
        Vector3f db = d.transformDirection(new Vector3f(mb)).normalize();
        return alignAxes(da, db, va, vb);
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  Helpers
    // ═══════════════════════════════════════════════════════════════════════
    public static Matrix4f rot(float pitch, float yaw, float roll) {
        return new Matrix4f()
                .rotateX((float) Math.toRadians(pitch))
                .rotateY((float) Math.toRadians(yaw))
                .rotateZ((float) Math.toRadians(roll));
    }

    public static Matrix4f pose(float x, float y, float z, float pitch, float yaw, float roll) {
        return new Matrix4f().translation(x, y, z)
                .rotateX((float) Math.toRadians(pitch))
                .rotateY((float) Math.toRadians(yaw))
                .rotateZ((float) Math.toRadians(roll));
    }

    public static Matrix4f lerp(Matrix4f a, Matrix4f b, float t) {
        // Component lerp is fine for the small, smooth blends used here;
        // re-orthonormalise the rotation so items never shear.
        Vector3f ta = a.getTranslation(new Vector3f()), tb = b.getTranslation(new Vector3f());
        Vector3f sa = a.getScale(new Vector3f()), sb = b.getScale(new Vector3f());
        org.joml.Quaternionf qa = a.getNormalizedRotation(new org.joml.Quaternionf());
        org.joml.Quaternionf qb = b.getNormalizedRotation(new org.joml.Quaternionf());
        return new Matrix4f().translation(ta.lerp(tb, t)).rotate(qa.slerp(qb, t))
                .scale(sa.lerp(sb, t));
    }
}

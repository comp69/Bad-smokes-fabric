package com.badsmokes.client.anim;

import com.badsmokes.particle.ModParticles;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A real smoke ring: one flat ring sprite that faces the way it was blown
 * (not the camera), drifts forward while slowing down, widens, wobbles a
 * little and fades out.
 *
 * The spawn velocity is both the speed and the facing. Seen from the side
 * it narrows to an ellipse like a real ring; the quad is flipped toward the
 * camera so it never disappears from behind.
 */
public class SmokeRingParticle extends SingleQuadParticle {

    private final Vector3f dir;
    private final float startSize;
    private final float endSize;
    private final float wobbleSeed;

    protected SmokeRingParticle(ClientLevel level, double x, double y, double z,
                                double dx, double dy, double dz, TextureAtlasSprite sprite) {
        // no-velocity constructor: the velocity one adds random jitter
        super(level, x, y, z, sprite);
        this.xd = dx;
        this.yd = dy;
        this.zd = dz;
        Vector3f d = new Vector3f((float) dx, (float) dy, (float) dz);
        this.dir = d.lengthSquared() < 1.0e-8f ? new Vector3f(0, 0, 1) : d.normalize();
        float speed = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        // a faster puff makes a tighter ring that travels further
        this.startSize = 0.07f + 0.4f * Math.max(0f, 0.06f - speed);
        this.endSize = startSize * 5.5f;
        this.lifetime = 46 + random.nextInt(14);
        this.hasPhysics = false;
        this.gravity = 0f;
        this.friction = 1f;
        this.wobbleSeed = random.nextFloat() * 6.28f;
        this.roll = this.oRoll = random.nextFloat() * 6.28f;
        float grey = 0.90f + random.nextFloat() * 0.08f;
        setColor(grey, grey, grey);
        this.alpha = 0f;
        this.quadSize = startSize;
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        oRoll = roll;
        if (age++ >= lifetime) {
            remove();
            return;
        }
        // drag: shoots out, then hangs in the air
        xd *= 0.93;
        yd = yd * 0.93 + 0.0007;      // warm smoke lifts a touch
        zd *= 0.93;
        float t = age / (float) lifetime;
        // lazy sideways wander so it does not move like a laser
        double wob = Math.sin(age * 0.21 + wobbleSeed) * 0.0012;
        move(xd + dir.z * wob, yd, zd - dir.x * wob);
        roll += 0.012f * (1f - t);
        alpha = fadeIn(age) * (float) Math.pow(1f - t, 1.6) * 0.82f;
    }

    private static float fadeIn(float age) {
        return Math.min(1f, age / 4f);
    }

    @Override
    public float getQuadSize(float partial) {
        float t = Math.min(1f, (age + partial) / lifetime);
        float grow = 1f - (float) Math.pow(1f - t, 2.2);   // fast at first, then slow
        return startSize + (endSize - startSize) * grow;
    }

    @Override
    public FacingCameraMode getFacingCameraMode() {
        return (Quaternionf q, Camera camera, float partial) -> {
            Vec3 cam = camera.position();
            Vector3f toCam = new Vector3f((float) (cam.x - x), (float) (cam.y - y), (float) (cam.z - z));
            Vector3f n = new Vector3f(dir);
            if (n.dot(toCam) < 0f) n.negate();
            q.rotationTo(0f, 0f, 1f, n.x, n.y, n.z);
        };
    }

    @Override
    protected Layer getLayer() {
        return Layer.TRANSLUCENT;
    }

    public static void registerProvider() {
        ParticleProviderRegistry.getInstance().register(ModParticles.SMOKE_RING,
                sprites -> (type, level, x, y, z, dx, dy, dz, random) ->
                        new SmokeRingParticle(level, x, y, z, dx, dy, dz, sprites.first()));
    }
}

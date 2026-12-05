package amm.cssurvival.game.world;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;

/**
 * First-person body: an upright cylinder that slides along walls, stands on floors and furniture,
 * steps over small bumps, falls and jumps. Works on rays against {@link WorldCollision}.
 *
 * Positions handed in and out are the EYE (camera) position; the feet are {@link #eyeHeight} below it.
 */
public final class PlayerMotor {

    public float radius = 0.3f;
    public float eyeHeight = 1.6f;
    /** Ledges lower than this are walked up onto instead of blocking you (baseboards are ~0.3, so keep it lower). */
    public float stepHeight = 0.2f;
    public float gravity = 14f;
    /** Falling below this height puts you back at the spawn point. */
    public float killHeight = -20f;

    private static final float SKIN = 0.02f;
    private static final float HEAD_CLEARANCE = 0.1f;
    private static final int SLIDE_ITERATIONS = 3;
    private static final int PUSH_DIRECTIONS = 8;

    private final WorldCollision world;
    private final Vector3f eye = new Vector3f();
    private final Vector3f spawn = new Vector3f();
    private float verticalVelocity;
    private boolean grounded;

    public PlayerMotor(WorldCollision world) {
        this.world = world;
    }

    public Vector3f getEyePosition() {
        return eye;
    }

    public boolean isGrounded() {
        return grounded;
    }

    /** Places the player and remembers the spot as the respawn point. */
    public void spawn(Vector3f eyePosition) {
        spawn.set(eyePosition);
        teleport(eyePosition);
    }

    public void teleport(Vector3f eyePosition) {
        eye.set(eyePosition);
        verticalVelocity = 0f;
        grounded = false;
    }

    public void jump(float speed) {
        if (grounded) {
            verticalVelocity = speed;
            grounded = false;
        }
    }

    /**
     * Advances one frame.
     *
     * @param horizontalMove desired movement for THIS frame (already multiplied by speed and tpf); y is ignored
     */
    public void update(Vector3f horizontalMove, float tpf) {
        moveHorizontally(horizontalMove);
        pushOutOfSolids();
        moveVertically(tpf);

        if (eye.y - eyeHeight < killHeight) {
            teleport(spawn);
        }
    }

    // ------------------------------------------------------------------ horizontal

    /** Heights above the feet where the body probes for walls: knees, waist, head. */
    private float[] probeHeights() {
        return new float[]{stepHeight + 0.05f, eyeHeight * 0.55f, eyeHeight - 0.05f};
    }

    private void moveHorizontally(Vector3f move) {
        Vector3f remaining = new Vector3f(move.x, 0f, move.z);

        for (int i = 0; i < SLIDE_ITERATIONS && remaining.lengthSquared() > 1e-10f; i++) {
            float distance = remaining.length();
            Vector3f direction = remaining.divide(distance);

            WorldCollision.Hit hit = castBody(direction, distance + radius);
            if (hit == null) {
                eye.addLocal(remaining);
                return;
            }

            // Walk up to the wall, keeping the body radius (plus a hair) away from it.
            float allowed = Math.max(0f, hit.distance - radius - SKIN);
            eye.addLocal(direction.mult(allowed));

            // Slide: keep only the part of the leftover movement that runs along the wall.
            Vector3f wallNormal = new Vector3f(hit.normal.x, 0f, hit.normal.z);
            if (wallNormal.lengthSquared() < 1e-6f) {
                wallNormal.set(direction).negateLocal();
            }
            wallNormal.normalizeLocal();

            Vector3f leftover = remaining.subtract(direction.mult(allowed));
            remaining = leftover.subtract(wallNormal.mult(leftover.dot(wallNormal)));
        }
    }

    /**
     * Casts the front of the body forward: three rays (left edge, centre, right edge) at each probe
     * height. Returns the nearest hit, measured along {@code direction}.
     */
    private WorldCollision.Hit castBody(Vector3f direction, float length) {
        float feet = eye.y - eyeHeight;
        Vector3f side = new Vector3f(-direction.z, 0f, direction.x).multLocal(radius * 0.8f);
        // The side rays start a bit back so they still reach as far forward as the centre ray.
        float sideSetback = radius * 0.4f;

        WorldCollision.Hit nearest = null;
        for (float height : probeHeights()) {
            Vector3f centre = new Vector3f(eye.x, feet + height, eye.z);
            for (int s = -1; s <= 1; s++) {
                Vector3f origin = centre.add(side.mult(s));
                float extra = 0f;
                if (s != 0) {
                    origin.subtractLocal(direction.mult(sideSetback));
                    extra = sideSetback;
                }
                WorldCollision.Hit hit = world.raycast(origin, direction, length + extra);
                if (hit == null) {
                    continue;
                }
                float along = hit.distance - extra;
                if (nearest == null || along < nearest.distance) {
                    nearest = new WorldCollision.Hit(along, hit.point, hit.normal);
                }
            }
        }
        return nearest;
    }

    /** If the body ended up overlapping something (corners, thin edges), nudge it back out. */
    private void pushOutOfSolids() {
        float feet = eye.y - eyeHeight;
        for (int pass = 0; pass < 2; pass++) {
            Vector3f push = new Vector3f();
            for (float height : probeHeights()) {
                Vector3f origin = new Vector3f(eye.x, feet + height, eye.z);
                for (int d = 0; d < PUSH_DIRECTIONS; d++) {
                    float angle = FastMath.TWO_PI * d / PUSH_DIRECTIONS;
                    Vector3f direction = new Vector3f(FastMath.cos(angle), 0f, FastMath.sin(angle));
                    WorldCollision.Hit hit = world.raycast(origin, direction, radius);
                    if (hit != null && hit.distance < radius) {
                        Vector3f out = direction.mult(-(radius - hit.distance));
                        // Keep the strongest push per axis instead of adding them up, so two rays
                        // hitting the same wall do not shove you twice as far.
                        push.x = Math.abs(out.x) > Math.abs(push.x) ? out.x : push.x;
                        push.z = Math.abs(out.z) > Math.abs(push.z) ? out.z : push.z;
                    }
                }
            }
            if (push.lengthSquared() < 1e-8f) {
                return;
            }
            eye.addLocal(push);
        }
    }

    // ------------------------------------------------------------------ vertical

    private void moveVertically(float tpf) {
        boolean wasGrounded = grounded;
        float feet = eye.y - eyeHeight;
        float ground = groundBelow(feet + stepHeight);

        verticalVelocity -= gravity * tpf;
        float newFeet = feet + verticalVelocity * tpf;

        if (verticalVelocity > 0f) {
            Vector3f head = new Vector3f(eye.x, eye.y, eye.z);
            float rise = verticalVelocity * tpf + HEAD_CLEARANCE;
            WorldCollision.Hit ceiling = world.raycast(head, Vector3f.UNIT_Y, rise);
            if (ceiling != null) {
                newFeet = Math.min(newFeet, ceiling.point.y - HEAD_CLEARANCE - eyeHeight);
                verticalVelocity = 0f;
            }
        }

        if (newFeet <= ground) {
            newFeet = ground;
            verticalVelocity = 0f;
            grounded = true;
        } else if (wasGrounded && verticalVelocity <= 0f && newFeet - ground <= stepHeight) {
            // Walking down a small step: stick to the floor instead of hopping off it.
            newFeet = ground;
            verticalVelocity = 0f;
            grounded = true;
        } else {
            grounded = false;
        }

        eye.y = newFeet + eyeHeight;
    }

    /**
     * Highest surface under the body, probing the centre and four points around it so you do not
     * drop off an edge the moment your centre passes it. Returns -infinity over a void.
     */
    private float groundBelow(float probeTop) {
        float best = Float.NEGATIVE_INFINITY;
        float r = radius * 0.6f;
        float[][] offsets = {{0f, 0f}, {r, 0f}, {-r, 0f}, {0f, r}, {0f, -r}};
        Vector3f down = Vector3f.UNIT_Y.negate();
        for (float[] o : offsets) {
            Vector3f origin = new Vector3f(eye.x + o[0], probeTop, eye.z + o[1]);
            WorldCollision.Hit hit = world.raycast(origin, down, 100f);
            if (hit != null && hit.point.y > best) {
                best = hit.point.y;
            }
        }
        return best;
    }
}

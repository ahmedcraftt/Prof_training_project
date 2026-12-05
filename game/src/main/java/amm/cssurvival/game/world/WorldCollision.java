package amm.cssurvival.game.world;

import com.jme3.collision.CollisionResult;
import com.jme3.collision.CollisionResults;
import com.jme3.material.Material;
import com.jme3.math.Ray;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;

import java.util.ArrayList;
import java.util.List;

/**
 * Everything the player can bump into.
 *
 * Solids are plain jME spatials. Low-poly meshes (the room walls) are used as they are; heavy models
 * (the bed is ~160k triangles) get a cheap invisible box from {@link #box} instead.
 * Proxy boxes are never attached to the scene graph, so they are never rendered.
 *
 * Only ray casts are used, so this needs no physics library and works the same on Android.
 */
public final class WorldCollision {

    private final List<Spatial> solids = new ArrayList<>();
    private final Ray ray = new Ray();
    private final CollisionResults results = new CollisionResults();

    public void add(Spatial solid) {
        // Only refresh detached proxies here. Spatials in the scene are refreshed by the render loop;
        // refreshing them early freezes their light list before the lights exist (renders black).
        if (solid.getParent() == null) {
            solid.updateGeometricState();
        }
        solids.add(solid);
    }

    public void remove(Spatial solid) {
        solids.remove(solid);
    }

    /**
     * An invisible axis-aligned collision box between two world-space corners.
     * Not attached to any node: pass it to {@link #add}.
     */
    public static Geometry box(String name, Vector3f min, Vector3f max) {
        Vector3f half = max.subtract(min).multLocal(0.5f);
        Geometry geometry = new Geometry(name, new Box(half.x, half.y, half.z));
        geometry.setLocalTranslation(min.add(half));
        geometry.setCullHint(Spatial.CullHint.Always);
        geometry.updateModelBound();
        geometry.updateGeometricState();
        return geometry;
    }

    /** Debug helper: makes a proxy box visible with the given material. */
    public static Geometry visible(Geometry proxy, Material material) {
        proxy.setMaterial(material);
        proxy.setCullHint(Spatial.CullHint.Inherit);
        return proxy;
    }

    /**
     * Closest solid hit along a ray, or null when nothing is within {@code maxDistance}.
     * {@code direction} must be normalized. The returned result is a fresh copy, safe to keep.
     */
    public Hit raycast(Vector3f origin, Vector3f direction, float maxDistance) {
        ray.setOrigin(origin);
        ray.setDirection(direction);
        ray.setLimit(maxDistance);

        Hit best = null;
        for (Spatial solid : solids) {
            results.clear();
            solid.collideWith(ray, results);
            if (results.size() == 0) {
                continue;
            }
            CollisionResult closest = results.getClosestCollision();
            float distance = closest.getDistance();
            if (distance > maxDistance || (best != null && distance >= best.distance)) {
                continue;
            }
            best = new Hit(distance, closest.getContactPoint().clone(), normalOf(closest, direction));
        }
        return best;
    }

    private static Vector3f normalOf(CollisionResult result, Vector3f direction) {
        Vector3f normal = result.getContactNormal();
        if (normal == null || normal.lengthSquared() < 1e-8f) {
            return direction.negate();
        }
        normal = normal.normalize();
        // Triangles are hit from both sides; always report the side facing the ray.
        if (normal.dot(direction) > 0f) {
            normal.negateLocal();
        }
        return normal;
    }

    /** One ray hit: distance from the ray origin, contact point and surface normal facing the ray. */
    public static final class Hit {
        public final float distance;
        public final Vector3f point;
        public final Vector3f normal;

        Hit(float distance, Vector3f point, Vector3f normal) {
            this.distance = distance;
            this.point = point;
            this.normal = normal;
        }
    }
}

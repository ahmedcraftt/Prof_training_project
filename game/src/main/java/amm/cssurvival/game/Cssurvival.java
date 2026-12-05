package amm.cssurvival.game;

import amm.cssurvival.game.story.Story;
import amm.cssurvival.game.story.StoryLoader;
import amm.cssurvival.game.ui.GameFlowAppState;
import amm.cssurvival.game.ui.BedroomFurniture;
import amm.cssurvival.game.ui.TitleScreenAppState;
import amm.cssurvival.game.world.BedroomMess;
import amm.cssurvival.game.world.Props;
import amm.cssurvival.game.world.Sleeper;
import amm.cssurvival.game.world.PlayerMotor;
import amm.cssurvival.game.world.WorldCollision;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.AppState;
import com.jme3.input.KeyInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.AnalogListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.input.controls.MouseAxisTrigger;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import kotlin.Unit;

/**
 * مشروع Last Lecture - a CS student's exam-day morning in Alexandria.
 * Author: Abdelrahman Samy - https://abdelrahmansamy.com
 */
public class Cssurvival extends SimpleApplication implements ActionListener, AnalogListener {

    public static final String GAME_TITLE = "مشروع Last Lecture";

    private static final String DEFAULT_STORY_PATH = "Stories/morning.json";
    private static final String BED_MODEL_PATH = "Models/bed.glb";
    private static final String ROOM_MODEL_PATH = "Models/customizable_simple_room.glb";

    private static final Vector3f SPAWN_EYE = new Vector3f(0f, 1.6f, 3f);
    private static final Vector3f SPAWN_LOOK_AT = new Vector3f(0f, 1.6f, 0f);

    private static final float FIELD_OF_VIEW = 60f;
    /** jME's default near plane is 1 m, which cuts walls away whenever you stand close to them. */
    private static final float NEAR_PLANE = 0.05f;
    private static final float FAR_PLANE = 200f;

    private static final float MAX_STEP_SECONDS = 1f / 30f;
    private static final int MAX_SUBSTEPS = 8;

    private final String storyPath;

    private final WorldCollision worldCollision = new WorldCollision();
    private BedroomFurniture furniture;
    private Sleeper sleeper;
    private final PlayerMotor player = new PlayerMotor(worldCollision);

    /** True only while the player is in the bedroom (set by GameFlowAppState). */
    private boolean roamingAllowed = false;
    /** Mouse-look (hidden cursor + crosshair) vs. free cursor. TAB switches. Walking works in both. */
    private boolean mouseLook = false;

    private boolean moveForward = false;
    private boolean moveBackward = false;
    private boolean moveLeft = false;
    private boolean moveRight = false;
    private boolean sprint = false;

    private final float jumpSpeed = 5f;
    private final float baseMoveSpeed = 4f;
    private final float sprintMultiplier = 1.8f;
    private final float lookSensitivity = 1.5f;

    private float yaw = 0f;
    private float pitch = 0f;

    /**
     * When the cursor is captured or released, GLFW reports the cursor "warping" as one huge mouse
     * move (often +big and -big in the same frame, which cancels yaw/pitch back to 0 in float maths).
     * So mouse-look ignores the first few frames after a switch, and any single impossible jump.
     */
    private static final int LOOK_SETTLE_FRAMES = 3;
    private static final float MAX_LOOK_EVENT = 0.5f;
    private int lookSettleFrames = 0;

    public Cssurvival() {
        this(DEFAULT_STORY_PATH);
    }

    public Cssurvival(String storyPath, AppState... initialStates) {
        super(initialStates);
        this.storyPath = storyPath;
    }

    /** Solids the player collides with. Other states add their furniture here. */
    public WorldCollision getWorldCollision() {
        return worldCollision;
    }

    public PlayerMotor getPlayer() {
        return player;
    }

    /** Desk, laptop, notebook, closet and door (the things you can use in the bedroom). */
    public BedroomFurniture getFurniture() {
        return furniture;
    }

    /** The player asleep in bed: shown behind the start screen and the alarm, hidden once you get up. */
    public void setSleeperVisible(boolean visible) {
        if (sleeper == null) {
            return;
        }
        if (visible) {
            rootNode.attachChild(sleeper.getNode());
        } else {
            sleeper.getNode().removeFromParent();
        }
    }

    /** Puts the camera back at the bedroom spawn point (after the start screen's camera move). */
    public void resetView() {
        player.spawn(SPAWN_EYE);
        cam.setLocation(SPAWN_EYE);
        cam.lookAt(SPAWN_LOOK_AT, Vector3f.UNIT_Y);
        syncYawPitchFromCamera();
    }

    /** Called by GameFlowAppState: true in the bedroom, false in dialogs and minigames. */
    public void setRoamingEnabled(boolean enabled) {
        roamingAllowed = enabled;
        setMouseLook(enabled);
    }

    @Override
    public void simpleInitApp() {
        viewPort.setBackgroundColor(new ColorRGBA(0.08f, 0.09f, 0.13f, 1f));
        cam.setFrustumPerspective(FIELD_OF_VIEW, (float) cam.getWidth() / cam.getHeight(), NEAR_PLANE, FAR_PLANE);

        initRoomAndBedScene();
        setupCamera();
        setupInput();

        // The start screen comes first; the story begins when the player presses START.
        stateManager.attach(new TitleScreenAppState(() -> {
            // From here the camera is the player's own eyes, so the sleeping body leaves the shot.
            setSleeperVisible(false);
            resetView();
            startStory();
            return Unit.INSTANCE;
        }));
    }

    private void startStory() {
        Story story = StoryLoader.INSTANCE.load(assetManager, storyPath);
        stateManager.attach(new GameFlowAppState(story));
    }

    private void initRoomAndBedScene() {
        Node sceneNode = new Node("RoomScene");
        rootNode.attachChild(sceneNode);

        Spatial bedroom = assetManager.loadModel(ROOM_MODEL_PATH);
        bedroom.setName("Bedroom");
        sceneNode.attachChild(bedroom);

        Spatial bed = assetManager.loadModel(BED_MODEL_PATH);
        bed.setName("Bed");
        sceneNode.attachChild(bed);

        // The room is ~1.3k triangles: collide with its real walls, floor and ceiling.
        worldCollision.add(bedroom);
        // The bed is ~160k triangles: use two boxes measured from the model instead.
        worldCollision.add(WorldCollision.box("Bed mattress collider",
                new Vector3f(-0.88f, 0f, -1.05f), new Vector3f(0.88f, 0.55f, 0.95f)));
        worldCollision.add(WorldCollision.box("Bed headboard collider",
                new Vector3f(-0.88f, 0f, 0.85f), new Vector3f(0.88f, 1.05f, 1.02f)));

        // The room model has a hole where its east wall should be (the wall exists for collisions but
        // is not drawn). Patch it with a plain wall in the same colours: plaster, dark tile skirting
        // at the bottom and the dark band at the top.
        Props props = new Props(assetManager);
        sceneNode.attachChild(props.box("East wall patch", new Vector3f(3.95f, -0.03f, -4.0f), new Vector3f(4.05f, 4.0f, 4.0f),
                props.lit(new ColorRGBA(0.84f, 0.82f, 0.78f, 1f))));
        sceneNode.attachChild(props.box("East wall skirting", new Vector3f(3.89f, -0.01f, -3.98f), new Vector3f(3.95f, 0.30f, 3.98f),
                props.lit(new ColorRGBA(0.22f, 0.22f, 0.24f, 1f))));
        sceneNode.attachChild(props.box("East wall top band", new Vector3f(3.89f, 3.69f, -3.98f), new Vector3f(3.95f, 4.0f, 3.98f),
                props.lit(new ColorRGBA(0.22f, 0.22f, 0.24f, 1f))));
        // The south wall (behind the bed) and the ceiling render black for the same reason
        // (their faces point out of the room). Cover them the same way; the start screen looks right at them.
        sceneNode.attachChild(props.box("South wall patch", new Vector3f(-4.0f, -0.03f, 3.96f), new Vector3f(4.0f, 4.0f, 4.06f),
                props.lit(new ColorRGBA(0.84f, 0.82f, 0.78f, 1f))));
        sceneNode.attachChild(props.box("South wall top band", new Vector3f(-3.98f, 3.69f, 3.90f), new Vector3f(3.98f, 4.0f, 3.96f),
                props.lit(new ColorRGBA(0.22f, 0.22f, 0.24f, 1f))));
        sceneNode.attachChild(props.box("Ceiling patch", new Vector3f(-4.1f, 3.97f, -4.1f), new Vector3f(4.1f, 4.07f, 4.1f),
                props.lit(new ColorRGBA(0.90f, 0.89f, 0.86f, 1f))));

        // Furniture, the mess, and you, still asleep.
        furniture = new BedroomFurniture(assetManager, worldCollision);
        rootNode.attachChild(furniture.getNode());
        rootNode.attachChild(new BedroomMess(assetManager, worldCollision).getNode());
        sleeper = new Sleeper(assetManager);
        rootNode.attachChild(sleeper.getNode());

        // Lights live on rootNode so everything added later (desk, laptop, notebook...) is lit too.
        AmbientLight ambient = new AmbientLight(ColorRGBA.White.mult(0.75f));
        rootNode.addLight(ambient);

        DirectionalLight sun = new DirectionalLight();
        sun.setDirection(new Vector3f(-0.6f, -1.2f, -0.8f).normalizeLocal());
        sun.setColor(ColorRGBA.White.mult(1.8f));
        rootNode.addLight(sun);
    }

    private void setupCamera() {
        if (flyCam != null) {
            // FlyByCamera also maps W/A/S/D/Q/Z and the mouse. We drive the camera ourselves,
            // so take its mappings out of the InputManager entirely instead of just disabling it.
            flyCam.setEnabled(false);
            flyCam.unregisterInput();
        }

        player.spawn(SPAWN_EYE);
        cam.setLocation(SPAWN_EYE);
        cam.lookAt(SPAWN_LOOK_AT, Vector3f.UNIT_Y);
        syncYawPitchFromCamera();
        setMouseLook(false);
    }

    private void syncYawPitchFromCamera() {
        Vector3f dir = cam.getDirection().normalize();
        pitch = (float) Math.asin(Math.max(-0.99f, Math.min(0.99f, dir.y)));
        yaw = (float) Math.atan2(-dir.x, -dir.z);
    }

    private void applyCameraLook() {
        float maxPitch = (float) (Math.PI / 2.0 - 0.05);
        pitch = Math.max(-maxPitch, Math.min(maxPitch, pitch));

        float cosPitch = (float) Math.cos(pitch);
        Vector3f direction = new Vector3f(
                -(float) Math.sin(yaw) * cosPitch,
                (float) Math.sin(pitch),
                -(float) Math.cos(yaw) * cosPitch
        );
        cam.lookAt(cam.getLocation().add(direction), Vector3f.UNIT_Y);
    }

    private void setupInput() {
        inputManager.addMapping("RoamForward", new KeyTrigger(KeyInput.KEY_W), new KeyTrigger(KeyInput.KEY_UP));
        inputManager.addMapping("RoamBackward", new KeyTrigger(KeyInput.KEY_S), new KeyTrigger(KeyInput.KEY_DOWN));
        inputManager.addMapping("RoamLeft", new KeyTrigger(KeyInput.KEY_A), new KeyTrigger(KeyInput.KEY_LEFT));
        inputManager.addMapping("RoamRight", new KeyTrigger(KeyInput.KEY_D), new KeyTrigger(KeyInput.KEY_RIGHT));
        inputManager.addMapping("RoamJump", new KeyTrigger(KeyInput.KEY_SPACE));
        inputManager.addMapping("RoamSprint", new KeyTrigger(KeyInput.KEY_LSHIFT), new KeyTrigger(KeyInput.KEY_RSHIFT));
        inputManager.addMapping("ToggleCursorMode", new KeyTrigger(KeyInput.KEY_TAB));

        inputManager.addMapping("LookLeft", new MouseAxisTrigger(0, true));
        inputManager.addMapping("LookRight", new MouseAxisTrigger(0, false));
        inputManager.addMapping("LookUp", new MouseAxisTrigger(1, true));
        inputManager.addMapping("LookDown", new MouseAxisTrigger(1, false));

        inputManager.addListener((ActionListener) this,
                "RoamForward", "RoamBackward", "RoamLeft", "RoamRight",
                "RoamJump", "RoamSprint", "ToggleCursorMode");
        inputManager.addListener((AnalogListener) this,
                "LookLeft", "LookRight", "LookUp", "LookDown");
    }

    private void setMouseLook(boolean enabled) {
        if (enabled != mouseLook) {
            lookSettleFrames = LOOK_SETTLE_FRAMES;
        }
        mouseLook = enabled;
        inputManager.setCursorVisible(!enabled);
    }

    private void clearHeldKeys() {
        moveForward = false;
        moveBackward = false;
        moveLeft = false;
        moveRight = false;
        sprint = false;
    }

    @Override
    public void onAction(String name, boolean isPressed, float tpf) {
        // Movement keys are tracked even while a dialog is open, so a key that is released during
        // a dialog is never left "stuck" down when you come back to the room.
        switch (name) {
            case "RoamForward":
                moveForward = isPressed;
                break;
            case "RoamBackward":
                moveBackward = isPressed;
                break;
            case "RoamLeft":
                moveLeft = isPressed;
                break;
            case "RoamRight":
                moveRight = isPressed;
                break;
            case "RoamSprint":
                sprint = isPressed;
                break;
            case "RoamJump":
                if (isPressed && roamingAllowed) {
                    player.jump(jumpSpeed);
                }
                break;
            case "ToggleCursorMode":
                if (isPressed && roamingAllowed) {
                    setMouseLook(!mouseLook);
                }
                break;
            default:
                break;
        }
    }

    @Override
    public void onAnalog(String name, float value, float tpf) {
        if (!roamingAllowed || !mouseLook || lookSettleFrames > 0 || value > MAX_LOOK_EVENT) {
            return;
        }

        float deltaLook = value * lookSensitivity;
        switch (name) {
            case "LookLeft":
                yaw += deltaLook;
                break;
            case "LookRight":
                yaw -= deltaLook;
                break;
            case "LookUp":
                pitch -= deltaLook;
                break;
            case "LookDown":
                pitch += deltaLook;
                break;
            default:
                return;
        }
        applyCameraLook();
    }

    @Override
    public void loseFocus() {
        super.loseFocus();
        // Key releases that happen while the window is unfocused never reach us.
        clearHeldKeys();
    }

    @Override
    public void simpleUpdate(float tpf) {
        if (sleeper != null && sleeper.getNode().getParent() != null) {
            sleeper.update(tpf);
        }
        if (lookSettleFrames > 0) {
            lookSettleFrames--;
        }
        if (!roamingAllowed) {
            return;
        }
        float sinYaw = (float) Math.sin(yaw);
        float cosYaw = (float) Math.cos(yaw);
        Vector3f forward = new Vector3f(-sinYaw, 0f, -cosYaw);
        Vector3f right = new Vector3f(cosYaw, 0f, -sinYaw);

        Vector3f move = new Vector3f();
        if (moveForward) {
            move.addLocal(forward);
        }
        if (moveBackward) {
            move.subtractLocal(forward);
        }
        if (moveRight) {
            move.addLocal(right);
        }
        if (moveLeft) {
            move.subtractLocal(right);
        }
        if (move.lengthSquared() > 1e-4f) {
            float speed = sprint ? baseMoveSpeed * sprintMultiplier : baseMoveSpeed;
            move.normalizeLocal().multLocal(speed * tpf);
        } else {
            move.set(0f, 0f, 0f);
        }

        // Long frames (slow PCs, loading hitches) are split into small steps so you can never
        // skip through a wall, and you still move at full speed. Capped so a huge stall cannot freeze us.
        int steps = Math.min(MAX_SUBSTEPS, Math.max(1, (int) Math.ceil(tpf / MAX_STEP_SECONDS)));
        float stepTime = Math.min(tpf, MAX_SUBSTEPS * MAX_STEP_SECONDS) / steps;
        Vector3f stepMove = move.divide(steps);
        for (int i = 0; i < steps; i++) {
            player.update(stepMove, stepTime);
        }
        cam.setLocation(player.getEyePosition());
    }
}

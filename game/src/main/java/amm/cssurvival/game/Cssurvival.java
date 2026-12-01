package amm.cssurvival.game;

import amm.cssurvival.game.story.Story;
import amm.cssurvival.game.story.StoryLoader;
import amm.cssurvival.game.ui.GameFlowAppState;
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
import com.jme3.math.Matrix3f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;

public class Cssurvival extends SimpleApplication implements ActionListener, AnalogListener {

    private static final String DEFAULT_STORY_PATH = "Stories/morning.json";
    private static final String BED_MODEL_PATH = "Models/bed.glb";
    private static String ROOM_MODEL_PATH = "Models/customizable_simple_room.glb";

    private final String storyPath;

    private boolean freeRoamActive = true;
    private boolean moveForward = false;
    private boolean moveBackward = false;
    private boolean moveLeft = false;
    private boolean moveRight = false;
    // Jumping and gravity
    private float verticalVelocity = 0f;
    private final float gravity = 14f;
    private final float groundHeight = 1.6f;
    private boolean grounded = true;

    private final float jumpSpeed = 5f;
    private boolean sprint = false;

    private float yaw = 0f;
    private float pitch = 0f;

    private final float baseMoveSpeed = 6f;
    private final float sprintMultiplier = 2.2f;
    private final float lookSensitivity = 1.5f;

    private final Quaternion cameraRotation = new Quaternion();
    private final Matrix3f yawMatrix = new Matrix3f();
    private final Matrix3f pitchMatrix = new Matrix3f();


    public Cssurvival() {
        this(DEFAULT_STORY_PATH);
    }

    public Cssurvival(String storyPath, AppState... initialStates) {
        super(initialStates);
        this.storyPath = storyPath;
    }

    public void setRoamingEnabled(boolean enabled) {
        setFreeRoamMode(enabled);
    }

    @Override
    public void simpleInitApp() {
        viewPort.setBackgroundColor(new ColorRGBA(0.08f, 0.09f, 0.13f, 1f));

        initRoomAndBedScene();
        setupFreeRoamCamera();
        setupFreeRoamInput();

        Story story = StoryLoader.INSTANCE.load(assetManager, storyPath);
        stateManager.attach(new GameFlowAppState(story));
    }

    private void initRoomAndBedScene() {
        Node sceneNode = new Node("RoomScene");
        rootNode.attachChild(sceneNode);

        // Load bedroom environment
        Spatial bedroom = assetManager.loadModel(ROOM_MODEL_PATH);
        bedroom.setName("Bedroom");

        // Load individual bed separately
        Spatial bed = assetManager.loadModel(BED_MODEL_PATH);
        bed.setName("Bed");

        // Add both to the scene
        sceneNode.attachChild(bedroom);
        sceneNode.attachChild(bed);

        // Lighting
        AmbientLight ambient = new AmbientLight(ColorRGBA.White.mult(0.75f));
        sceneNode.addLight(ambient);

        DirectionalLight sun = new DirectionalLight();
        sun.setDirection(new Vector3f(-0.6f, -1.2f, -0.8f).normalizeLocal());
        sun.setColor(ColorRGBA.White.mult(1.8f));
        sceneNode.addLight(sun);
    }

    private void setupFreeRoamCamera() {
        setFreeRoamMode(true);

        if (flyCam != null) {
            flyCam.setMoveSpeed(baseMoveSpeed);
            flyCam.setRotationSpeed(2.0f);
            flyCam.setEnabled(false);
        }

        cam.setLocation(new Vector3f(0f, 1.6f, 3f));
        cam.lookAt(new Vector3f(0f, 1.6f, 0f), Vector3f.UNIT_Y);

        syncYawPitchFromCamera();
    }

    private void syncYawPitchFromCamera() {
        if (cam == null) {
            return;
        }
        Vector3f dir = cam.getDirection().normalize();
        pitch = (float) Math.asin(Math.max(-0.99f, Math.min(0.99f, dir.y)));
        yaw = (float) Math.atan2(-dir.x, -dir.z);
    }
    private void applyCameraLook() {
        if (cam == null) {
            return;
        }

        float maxPitch = (float) (Math.PI / 2.0 - 0.05);
        pitch = Math.max(-maxPitch, Math.min(maxPitch, pitch));

        float cosPitch = (float) Math.cos(pitch);
        float sinPitch = (float) Math.sin(pitch);

        Vector3f direction = new Vector3f(
                -(float) Math.sin(yaw) * cosPitch,
                sinPitch,
                -(float) Math.cos(yaw) * cosPitch
        );

        cam.lookAt(
                cam.getLocation().add(direction),
                Vector3f.UNIT_Y
        );
    }
    private void setupFreeRoamInput() {
        inputManager.addMapping("RoamForward", new KeyTrigger(KeyInput.KEY_W));
        inputManager.addMapping("RoamBackward", new KeyTrigger(KeyInput.KEY_S));
        inputManager.addMapping("RoamLeft", new KeyTrigger(KeyInput.KEY_A));
        inputManager.addMapping("RoamRight", new KeyTrigger(KeyInput.KEY_D));
        inputManager.addMapping("RoamJump", new KeyTrigger(KeyInput.KEY_SPACE));
        inputManager.addMapping("RoamSprint", new KeyTrigger(KeyInput.KEY_LSHIFT));
        inputManager.addMapping("ToggleCursorMode", new KeyTrigger(KeyInput.KEY_TAB));

        inputManager.addMapping("LookLeft", new MouseAxisTrigger(0, true));
        inputManager.addMapping("LookRight", new MouseAxisTrigger(0, false));
        inputManager.addMapping("LookUp", new MouseAxisTrigger(1, true));
        inputManager.addMapping("LookDown", new MouseAxisTrigger(1, false));

        inputManager.addListener(
                this,
                "RoamForward",
                "RoamBackward",
                "RoamLeft",
                "RoamRight",
                "RoamJump",
                "RoamSprint",
                "ToggleCursorMode"
        );
        inputManager.addListener(
                this,
                "LookLeft",
                "LookRight",
                "LookUp",
                "LookDown"
        );
    }

    private void setFreeRoamMode(boolean enabled) {
        freeRoamActive = enabled;

        if (flyCam != null) {
            flyCam.setEnabled(false);
        }

        inputManager.setCursorVisible(!enabled);

        if (!enabled) {
            moveForward = false;
            moveBackward = false;
            moveLeft = false;
            moveRight = false;
            sprint = false;
        }
    }

    @Override
    public void onAction(String name, boolean isPressed, float tpf) {
        System.out.println("Key event: " + name + " | " + isPressed);
        if ("ToggleCursorMode".equals(name)) {
            if (isPressed) {
                setFreeRoamMode(!freeRoamActive);
            }
            return;
        }

        if (!freeRoamActive) {
            return;
        }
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
            case "RoamJump":
                if (isPressed && grounded) {
                    verticalVelocity = jumpSpeed;
                    grounded = false;
                }
                break;
            case "RoamSprint":
                sprint = isPressed;
                if (flyCam != null) {
                    flyCam.setMoveSpeed(sprint ? baseMoveSpeed * sprintMultiplier : baseMoveSpeed);
                }
                break;
            default:
                break;
        }
    }

    @Override
    public void onAnalog(String name, float value, float tpf) {
        if (!freeRoamActive || cam == null) {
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
                pitch += deltaLook;
                break;

            case "LookDown":
                pitch -= deltaLook;
                break;

            default:
                return;
        }

        applyCameraLook();
    }

    @Override
    public void simpleUpdate(float tpf) {
        if (!freeRoamActive || cam == null) {
            return;
        }
        if (moveForward || moveBackward || moveLeft || moveRight) {
            System.out.println(
                    "W:" + moveForward +
                            " S:" + moveBackward +
                            " A:" + moveLeft +
                            " D:" + moveRight +
                            " | Yaw: " + yaw +
                            " | Direction: " + cam.getDirection() +
                            " | Position: " + cam.getLocation()
            );
        }

        float currentSpeed = sprint
                ? baseMoveSpeed * sprintMultiplier
                : baseMoveSpeed;

        float speed = currentSpeed * tpf;

        // Calculate forward and right directions using camera yaw.
        float sinYaw = (float) Math.sin(yaw);
        float cosYaw = (float) Math.cos(yaw);

        Vector3f forward = new Vector3f(-sinYaw, 0f, -cosYaw);
        Vector3f right = new Vector3f(cosYaw, 0f, -sinYaw);

        // Calculate WASD movement.
        Vector3f moveDir = new Vector3f();

        if (moveForward) {
            moveDir.addLocal(forward);
        }

        if (moveBackward) {
            moveDir.subtractLocal(forward);
        }

        if (moveRight) {
            moveDir.addLocal(right);
        }

        if (moveLeft) {
            moveDir.subtractLocal(right);
        }

        // Apply horizontal movement.
        if (moveDir.lengthSquared() > 0.0001f) {
            moveDir.normalizeLocal().multLocal(speed);

            Vector3f position = cam.getLocation().clone();
            position.addLocal(moveDir);
            cam.setLocation(position);
        }

        // Apply gravity and jumping.
        verticalVelocity -= gravity * tpf;

        Vector3f position = cam.getLocation().clone();
        position.y += verticalVelocity * tpf;

        // Temporary floor collision.
        if (position.y <= groundHeight) {
            position.y = groundHeight;
            verticalVelocity = 0f;
            grounded = true;
        }

        cam.setLocation(position);
    }
}
package com.catacombes;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.ScreenAdapter;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.ScreenUtils;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Random;

final class ZombieScreen extends ScreenAdapter {
    private static final float CITY_WIDTH = 4400;
    private static final float CITY_HEIGHT = 2720;
    private static final float AGENT_RADIUS = 7;
    private static final float HUD_HEIGHT = 164;
    private static final int CIVILIAN_COUNT = 420;
    private static final int BUILDING_COUNT = 270;
    private static final int MIN_ZOMBIE_COUNT = 1;
    private static final int MAX_ZOMBIE_COUNT = 40;
    private static final float CITY_GRID_SIZE = 32;
    private static final float WATER_WIDTH = 112;
    private static final float FORTIFICATION_PIECE_LENGTH = 32;
    private static final float FORTIFICATION_WIDTH = 22;
    private static final float FORTIFICATION_BUILD_TIME = 2;
    private static final float FORTIFICATION_MAX_HEALTH = 4;
    private static final float ZOMBIE_FORTIFICATION_ATTACK_INTERVAL = 0.9f;
    private static final float SOLDIER_RANGE = 280;
    private static final float SOLDIER_FIRE_INTERVAL = 1.35f;
    private static final float SOLDIER_HIT_CHANCE = 0.62f;
    private static final int SOLDIER_OVERWHELMING_ZOMBIE_COUNT = 3;
    private static final float SOLDIER_DANGER_RADIUS = 230;
    private static final float ZOMBIE_LEAP_DURATION = 0.28f;
    private static final float ZOMBIE_TRANSFORM_DURATION = 1f;
    private static final String[] CITY_NAMES = {"Ville europeenne", "Ville asiatique", "Ville americaine"};

    private enum FeatureType {
        PARK,
        PLAZA,
        TEMPLE,
        INDUSTRIAL_YARD
    }

    private static final class Agent {
        boolean zombie;
        boolean soldier;
        boolean eliminated;
        final float phase;
        float x;
        float y;
        float vx;
        float vy;
        float leapTimer;
        float transformedTimer;
        float conversionTimer;
        float shotCooldown;
        float shotTimer;
        float shotX;
        float shotY;
        float fortificationAttackCooldown;
        float wanderAngle;
        float wanderTargetAngle;
        float wanderChangeTimer;
        float wanderSpeed;
        boolean selected;
        boolean hasDestination;
        float destinationX;
        float destinationY;
        Fortification constructionTarget;
        Agent attacker;
        Agent attackTarget;
        final ArrayDeque<Vector2> route = new ArrayDeque<>();

        Agent(boolean zombie, float x, float y, float vx, float vy, float phase) {
            this.zombie = zombie;
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
            this.phase = phase;
            this.wanderAngle = phase;
            this.wanderTargetAngle = phase;
            this.wanderSpeed = 28 + (Math.abs(MathUtils.cos(phase * 1.7f)) * 16);
        }
    }

    private static final class Building {
        final Rectangle bounds;
        final Color roof;

        Building(float x, float y, float width, float height, Color roof) {
            bounds = new Rectangle(x, y, width, height);
            this.roof = roof;
        }
    }

    private static final class Road {
        final float x1;
        final float y1;
        final float x2;
        final float y2;
        final float width;

        Road(float x1, float y1, float x2, float y2, float width) {
            this.x1 = x1;
            this.y1 = y1;
            this.x2 = x2;
            this.y2 = y2;
            this.width = width;
        }
    }

    private static final class Waterway {
        final float x1;
        final float y1;
        final float x2;
        final float y2;

        Waterway(float x1, float y1, float x2, float y2) {
            this.x1 = x1;
            this.y1 = y1;
            this.x2 = x2;
            this.y2 = y2;
        }
    }

    private static final class DistrictFeature {
        final Rectangle bounds;
        final FeatureType type;

        DistrictFeature(float x, float y, float width, float height, FeatureType type) {
            bounds = new Rectangle(x, y, width, height);
            this.type = type;
        }
    }

    private static final class Fortification {
        final float x1;
        final float y1;
        final float x2;
        final float y2;
        Agent builder;
        float constructionProgress;
        float health = FORTIFICATION_MAX_HEALTH;
        boolean built;

        Fortification(float x1, float y1, float x2, float y2) {
            this.x1 = x1;
            this.y1 = y1;
            this.x2 = x2;
            this.y2 = y2;
        }
    }

    private static final class PathNode {
        final int index;
        final float cost;
        final float priority;

        PathNode(int index, float cost, float priority) {
            this.index = index;
            this.cost = cost;
            this.priority = priority;
        }
    }

    private final Main main;
    private final GameAudio audio;
    private final SpriteBatch batch = new SpriteBatch();
    private final ShapeRenderer shapes = new ShapeRenderer();
    private final OrthographicCamera camera = new OrthographicCamera();
    private final OrthographicCamera uiCamera = new OrthographicCamera();
    private final List<Agent> agents = new ArrayList<>();
    private final List<Building> buildings = new ArrayList<>();
    private final List<Road> roads = new ArrayList<>();
    private final List<Waterway> waterways = new ArrayList<>();
    private final List<Road> bridges = new ArrayList<>();
    private final List<Fortification> fortifications = new ArrayList<>();
    private final List<DistrictFeature> districtFeatures = new ArrayList<>();
    private boolean[][] walkableCells;
    private final Random random = new Random(27);
    private float fitZoom = 1;
    private float zoom = 1;
    private float elapsed;
    private boolean cameraInitialized;
    private boolean cameraDragging;
    private boolean selecting;
    private boolean moveMode;
    private boolean fortificationMode;
    private boolean fortificationDragging;
    private boolean started;
    private boolean zombiesTogether = true;
    private int selectedMap;
    private int initialZombieCount = 8;
    private int transformedCount;
    private int lastDragX;
    private int lastDragY;
    private int selectionStartX;
    private int selectionStartY;
    private int selectionEndX;
    private int selectionEndY;
    private float fortificationStartX;
    private float fortificationStartY;
    private float fortificationEndX;
    private float fortificationEndY;
    private String constructionStatus = "";
    private final Vector3 projectedAgent = new Vector3();

    ZombieScreen(Main main, GameAudio audio) {
        this.main = main;
        this.audio = audio;
        Gdx.input.setInputProcessor(new InputAdapter() {
            @Override
            public boolean keyDown(int keycode) {
                if (keycode == Input.Keys.ESCAPE) {
                    main.showMenu();
                    return true;
                }
                if (!started) {
                    if (keycode == Input.Keys.LEFT) selectedMap = (selectedMap + CITY_NAMES.length - 1) % CITY_NAMES.length;
                    else if (keycode == Input.Keys.RIGHT) selectedMap = (selectedMap + 1) % CITY_NAMES.length;
                    else if (keycode == Input.Keys.UP) initialZombieCount = Math.min(MAX_ZOMBIE_COUNT, initialZombieCount + 1);
                    else if (keycode == Input.Keys.DOWN) initialZombieCount = Math.max(MIN_ZOMBIE_COUNT, initialZombieCount - 1);
                    else if (keycode == Input.Keys.TAB) zombiesTogether = !zombiesTogether;
                    else if (keycode == Input.Keys.ENTER || keycode == Input.Keys.SPACE) startSimulation();
                    else return false;
                    return true;
                }
                if (keycode == Input.Keys.PLUS || keycode == Input.Keys.EQUALS
                        || keycode == Input.Keys.NUMPAD_ADD) {
                    zoomAtCenter(0.85f);
                    return true;
                }
                if (keycode == Input.Keys.MINUS || keycode == Input.Keys.NUMPAD_SUBTRACT) {
                    zoomAtCenter(1.18f);
                    return true;
                }
                return false;
            }

            @Override
            public boolean touchDown(int screenX, int screenY, int pointer, int button) {
                if (!started) {
                    if (button != Input.Buttons.LEFT) return false;
                    handleSetupClick(screenX, screenY);
                    return true;
                }
                if (button == Input.Buttons.LEFT && screenY < HUD_HEIGHT) {
                    int action = actionButtonAt(screenX, screenY);
                    if (action >= 0) {
                        if (action == 0) {
                            moveMode = true;
                            fortificationMode = false;
                            constructionStatus = "Deplacement : clic droit sur la destination.";
                        } else if (action == 1) {
                            fortificationMode = !fortificationMode;
                            moveMode = false;
                            constructionStatus = fortificationMode
                                    ? "Fortification : clic droit-glisser du point A au point B."
                                    : "";
                        } else {
                            moveMode = false;
                            fortificationMode = false;
                            fortificationDragging = false;
                            convertSelectedToSoldiers();
                        }
                        return true;
                    }
                    return false;
                }
                if (button == Input.Buttons.RIGHT) {
                    if (screenY >= HUD_HEIGHT) {
                        if (fortificationMode) {
                            Vector3 start = screenToWorld(screenX, screenY);
                            fortificationStartX = start.x;
                            fortificationStartY = start.y;
                            fortificationEndX = start.x;
                            fortificationEndY = start.y;
                            fortificationDragging = true;
                        } else {
                            issueMoveOrder(screenX, screenY);
                            moveMode = false;
                        }
                    }
                    return true;
                }
                if (screenY < HUD_HEIGHT) return false;
                if (button != Input.Buttons.LEFT && button != Input.Buttons.MIDDLE) return false;
                lastDragX = screenX;
                lastDragY = screenY;
                if (button == Input.Buttons.MIDDLE) {
                    cameraDragging = true;
                    return true;
                }
                selecting = true;
                selectionStartX = screenX;
                selectionStartY = screenY;
                selectionEndX = screenX;
                selectionEndY = screenY;
                return true;
            }

            @Override
            public boolean touchDragged(int screenX, int screenY, int pointer) {
                if (fortificationDragging) {
                    Vector3 end = screenToWorld(screenX, clampWorldScreenY(screenY));
                    fortificationEndX = end.x;
                    fortificationEndY = end.y;
                    return true;
                }
                if (selecting) {
                    selectionEndX = MathUtils.clamp(screenX, 0, Gdx.graphics.getWidth());
                    selectionEndY = clampWorldScreenY(screenY);
                    return true;
                }
                if (!cameraDragging) return false;
                float worldPerPixelX = camera.viewportWidth * camera.zoom / Gdx.graphics.getWidth();
                float worldPerPixelY = camera.viewportHeight * camera.zoom / worldViewHeight();
                camera.position.x -= (screenX - lastDragX) * worldPerPixelX;
                camera.position.y += (screenY - lastDragY) * worldPerPixelY;
                lastDragX = screenX;
                lastDragY = screenY;
                clampCamera();
                return true;
            }

            @Override
            public boolean touchUp(int screenX, int screenY, int pointer, int button) {
                if (button == Input.Buttons.RIGHT && fortificationDragging) {
                    Vector3 end = screenToWorld(screenX, clampWorldScreenY(screenY));
                    fortificationEndX = end.x;
                    fortificationEndY = end.y;
                    fortificationDragging = false;
                    createFortificationOrder();
                    return true;
                }
                if (button == Input.Buttons.MIDDLE && cameraDragging) {
                    cameraDragging = false;
                    return true;
                }
                if (button == Input.Buttons.LEFT && selecting) {
                    selectionEndX = MathUtils.clamp(screenX, 0, Gdx.graphics.getWidth());
                    selectionEndY = clampWorldScreenY(screenY);
                    selectCivilians();
                    selecting = false;
                    return true;
                }
                return false;
            }

            @Override
            public boolean scrolled(float amountX, float amountY) {
                zoomAtCenter(amountY < 0 ? 0.88f : 1.14f);
                return true;
            }
        });
        updateCamera(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
    }

    @Override
    public void show() {
        audio.startApocalypse();
    }

    private void createCity() {
        buildings.clear();
        roads.clear();
        waterways.clear();
        bridges.clear();
        fortifications.clear();
        districtFeatures.clear();
        Color[] roofColors = roofColors();
        createStreetNetwork();
        createRiver();
        createBridges();
        createDistrictFeatures();

        int districtColumns = selectedMap == 1 ? 9 : selectedMap == 2 ? 6 : 7;
        int districtRows = selectedMap == 1 ? 6 : 4;
        float districtWidth = CITY_WIDTH / districtColumns;
        float districtHeight = CITY_HEIGHT / districtRows;
        int buildingIndex = 0;
        for (int row = 0; row < districtRows; row++) {
            for (int column = 0; column < districtColumns; column++) {
                int districtIndex = row * districtColumns + column;
                int districtBuildingCount = BUILDING_COUNT / (districtColumns * districtRows)
                        + (districtIndex < BUILDING_COUNT % (districtColumns * districtRows) ? 1 : 0);
                float left = column * districtWidth + 105;
                float right = (column + 1) * districtWidth - 105;
                float bottom = row * districtHeight + 105;
                float top = (row + 1) * districtHeight - 105;
                int attempts = 0;
                int placed = 0;
                while (placed < districtBuildingCount && attempts++ < 1600) {
                    float[] size = randomBuildingSize(row, column);
                    if (tryPlaceBuilding(left + random.nextFloat() * (right - left - size[0]),
                            bottom + random.nextFloat() * (top - bottom - size[1]),
                            size[0], size[1], roofColors[buildingIndex++ % roofColors.length])) {
                        placed++;
                    }
                }
            }
        }
        int fallbackAttempts = 0;
        int maxFallbackAttempts = BUILDING_COUNT * 1200;
        while (buildings.size() < BUILDING_COUNT && fallbackAttempts++ < maxFallbackAttempts) {
            float[] size = randomBuildingSize(fallbackAttempts % districtRows,
                    fallbackAttempts % districtColumns);
            float width = size[0];
            float height = size[1];
            float x = 105 + random.nextFloat() * (CITY_WIDTH - 210 - width);
            float y = 105 + random.nextFloat() * (CITY_HEIGHT - 210 - height);
            tryPlaceBuilding(x, y, width, height, roofColors[buildingIndex++ % roofColors.length]);
        }
        if (buildings.size() < BUILDING_COUNT) {
            throw new IllegalStateException("Impossible de generer les " + BUILDING_COUNT
                    + " batiments de la ville (generes : " + buildings.size() + ").");
        }
        buildWalkableGrid();
    }

    private Color[] roofColors() {
        if (selectedMap == 1) {
            return new Color[] {
                    new Color(0.57f, 0.27f, 0.23f, 1f),
                    new Color(0.43f, 0.34f, 0.29f, 1f),
                    new Color(0.38f, 0.43f, 0.39f, 1f),
                    new Color(0.62f, 0.45f, 0.28f, 1f),
                    new Color(0.34f, 0.39f, 0.43f, 1f)
            };
        }
        if (selectedMap == 2) {
            return new Color[] {
                    new Color(0.43f, 0.39f, 0.34f, 1f),
                    new Color(0.50f, 0.45f, 0.37f, 1f),
                    new Color(0.35f, 0.39f, 0.41f, 1f),
                    new Color(0.49f, 0.34f, 0.28f, 1f),
                    new Color(0.40f, 0.42f, 0.39f, 1f)
            };
        }
        return new Color[] {
                new Color(0.45f, 0.32f, 0.26f, 1f),
                new Color(0.47f, 0.43f, 0.34f, 1f),
                new Color(0.36f, 0.39f, 0.39f, 1f),
                new Color(0.50f, 0.37f, 0.30f, 1f),
                new Color(0.39f, 0.36f, 0.32f, 1f)
        };
    }

    private float[] randomBuildingSize(int row, int column) {
        float variation = 0.82f + random.nextFloat() * 0.36f;
        if (selectedMap == 1) {
            boolean towerDistrict = (row + column) % 4 == 0;
            float width = towerDistrict ? 72 + random.nextFloat() * 35 : 48 + random.nextFloat() * 34;
            float height = towerDistrict ? 92 + random.nextFloat() * 50 : 52 + random.nextFloat() * 38;
            return new float[] {width * variation, height * variation};
        }
        if (selectedMap == 2) {
            boolean warehouseDistrict = row == 0 && column >= 3;
            boolean downtownDistrict = row >= 2 && row <= 3 && column >= 2 && column <= 4;
            if (warehouseDistrict) {
                return new float[] {118 + random.nextFloat() * 54, 74 + random.nextFloat() * 38};
            }
            if (downtownDistrict) {
                return new float[] {78 + random.nextFloat() * 48, 96 + random.nextFloat() * 48};
            }
            return new float[] {68 + random.nextFloat() * 48, 56 + random.nextFloat() * 38};
        }
        boolean historicCenter = row == 1 || row == 2;
        float width = historicCenter ? 56 + random.nextFloat() * 40 : 76 + random.nextFloat() * 48;
        float height = historicCenter ? 86 + random.nextFloat() * 55 : 65 + random.nextFloat() * 45;
        return new float[] {width * variation, height * variation};
    }

    private void createStreetNetwork() {
        int columns = selectedMap == 1 ? 9 : selectedMap == 2 ? 6 : 7;
        int rows = selectedMap == 1 ? 6 : 4;
        float[][] x = new float[rows + 1][columns + 1];
        float[][] y = new float[rows + 1][columns + 1];
        float jitter = selectedMap == 0 ? 90 : selectedMap == 1 ? 24 : 18;
        for (int row = 0; row <= rows; row++) {
            for (int column = 0; column <= columns; column++) {
                float jitterX = column == 0 || column == columns ? 0 : random.nextFloat() * jitter - jitter / 2;
                float jitterY = row == 0 || row == rows ? 0 : random.nextFloat() * jitter - jitter / 2;
                x[row][column] = column * CITY_WIDTH / columns + jitterX;
                y[row][column] = row * CITY_HEIGHT / rows + jitterY;
            }
        }
        for (int row = 0; row <= rows; row++) {
            for (int column = 0; column < columns; column++) {
                float width = roadWidth(row == rows / 2);
                roads.add(new Road(x[row][column], y[row][column],
                        x[row][column + 1], y[row][column + 1], width));
            }
        }
        for (int column = 0; column <= columns; column++) {
            for (int row = 0; row < rows; row++) {
                float width = roadWidth(column == columns / 2);
                roads.add(new Road(x[row][column], y[row][column],
                        x[row + 1][column], y[row + 1][column], width));
            }
        }
        if (selectedMap == 0) {
            roads.add(new Road(CITY_WIDTH * 0.50f, CITY_HEIGHT * 0.50f,
                    CITY_WIDTH * 0.08f, CITY_HEIGHT * 0.92f, 82));
            roads.add(new Road(CITY_WIDTH * 0.50f, CITY_HEIGHT * 0.50f,
                    CITY_WIDTH * 0.92f, CITY_HEIGHT * 0.10f, 82));
            roads.add(new Road(CITY_WIDTH * 0.50f, CITY_HEIGHT * 0.50f,
                    CITY_WIDTH * 0.10f, CITY_HEIGHT * 0.12f, 72));
            roads.add(new Road(CITY_WIDTH * 0.50f, CITY_HEIGHT * 0.50f,
                    CITY_WIDTH * 0.90f, CITY_HEIGHT * 0.88f, 72));
        } else if (selectedMap == 1) {
            roads.add(new Road(CITY_WIDTH * 0.08f, CITY_HEIGHT * 0.20f,
                    CITY_WIDTH * 0.92f, CITY_HEIGHT * 0.80f, 58));
            roads.add(new Road(CITY_WIDTH * 0.10f, CITY_HEIGHT * 0.83f,
                    CITY_WIDTH * 0.91f, CITY_HEIGHT * 0.28f, 58));
        } else {
            roads.add(new Road(CITY_WIDTH * 0.06f, CITY_HEIGHT * 0.12f,
                    CITY_WIDTH * 0.94f, CITY_HEIGHT * 0.88f, 108));
            roads.add(new Road(CITY_WIDTH * 0.06f, CITY_HEIGHT * 0.88f,
                    CITY_WIDTH * 0.94f, CITY_HEIGHT * 0.12f, 108));
        }
    }

    private float roadWidth(boolean arterial) {
        if (selectedMap == 1) return arterial ? 86 : 36 + random.nextFloat() * 10;
        if (selectedMap == 2) return arterial ? 112 : 56 + random.nextFloat() * 14;
        return arterial ? 88 : 58 + random.nextFloat() * 12;
    }

    private void createRiver() {
        float[][] points;
        if (selectedMap == 1) {
            points = new float[][] {
                    {-0.02f, 0.23f}, {0.14f, 0.28f}, {0.29f, 0.47f}, {0.45f, 0.42f},
                    {0.59f, 0.57f}, {0.74f, 0.54f}, {0.87f, 0.75f}, {1.02f, 0.72f}
            };
        } else if (selectedMap == 2) {
            points = new float[][] {
                    {-0.02f, 0.84f}, {0.25f, 0.70f}, {0.50f, 0.52f},
                    {0.75f, 0.34f}, {1.02f, 0.17f}
            };
        } else {
            points = new float[][] {
                    {-0.02f, 0.70f}, {0.14f, 0.72f}, {0.28f, 0.61f}, {0.42f, 0.59f},
                    {0.58f, 0.48f}, {0.72f, 0.46f}, {0.86f, 0.32f}, {1.02f, 0.30f}
            };
        }
        for (int i = 0; i < points.length - 1; i++) {
            waterways.add(new Waterway(points[i][0] * CITY_WIDTH, points[i][1] * CITY_HEIGHT,
                    points[i + 1][0] * CITY_WIDTH, points[i + 1][1] * CITY_HEIGHT));
        }
    }

    private void createBridges() {
        for (Road road : roads) {
            if (bridges.size() >= 5) break;
            for (Waterway waterway : waterways) {
                if (bridges.size() >= 5) break;
                Vector2 crossing = segmentIntersection(road.x1, road.y1, road.x2, road.y2,
                        waterway.x1, waterway.y1, waterway.x2, waterway.y2);
                if (crossing == null || bridgeIsNear(crossing.x, crossing.y)) continue;
                float roadX = road.x2 - road.x1;
                float roadY = road.y2 - road.y1;
                float roadLength = (float) Math.sqrt(roadX * roadX + roadY * roadY);
                float waterX = waterway.x2 - waterway.x1;
                float waterY = waterway.y2 - waterway.y1;
                float waterLength = (float) Math.sqrt(waterX * waterX + waterY * waterY);
                float crossingAngle = Math.abs((-waterY / waterLength) * roadX / roadLength
                        + (waterX / waterLength) * roadY / roadLength);
                if (crossingAngle < 0.35f) continue;
                float halfLength = (WATER_WIDTH / 2 + 30) / crossingAngle;
                bridges.add(new Road(crossing.x - roadX / roadLength * halfLength,
                        crossing.y - roadY / roadLength * halfLength,
                        crossing.x + roadX / roadLength * halfLength,
                        crossing.y + roadY / roadLength * halfLength, road.width));
            }
        }
    }

    private boolean bridgeIsNear(float x, float y) {
        for (Road bridge : bridges) {
            if (distanceSquaredToSegment(x, y, bridge.x1, bridge.y1, bridge.x2, bridge.y2) < 280 * 280) {
                return true;
            }
        }
        return false;
    }

    private static Vector2 segmentIntersection(float ax, float ay, float bx, float by,
            float cx, float cy, float dx, float dy) {
        float firstX = bx - ax;
        float firstY = by - ay;
        float secondX = dx - cx;
        float secondY = dy - cy;
        float denominator = firstX * secondY - firstY * secondX;
        if (Math.abs(denominator) < 0.001f) return null;
        float offsetX = cx - ax;
        float offsetY = cy - ay;
        float firstProgress = (offsetX * secondY - offsetY * secondX) / denominator;
        float secondProgress = (offsetX * firstY - offsetY * firstX) / denominator;
        if (firstProgress < 0 || firstProgress > 1 || secondProgress < 0 || secondProgress > 1) {
            return null;
        }
        return new Vector2(ax + firstProgress * firstX, ay + firstProgress * firstY);
    }

    private void createDistrictFeatures() {
        if (selectedMap == 0) {
            addDistrictFeature(0.39f, 0.38f, 0.13f, 0.12f, FeatureType.PLAZA);
            addDistrictFeature(0.77f, 0.73f, 0.15f, 0.16f, FeatureType.PARK);
            addDistrictFeature(0.08f, 0.79f, 0.14f, 0.11f, FeatureType.PARK);
        } else if (selectedMap == 1) {
            addDistrictFeature(0.15f, 0.76f, 0.14f, 0.13f, FeatureType.TEMPLE);
            addDistrictFeature(0.69f, 0.22f, 0.16f, 0.14f, FeatureType.PLAZA);
            addDistrictFeature(0.76f, 0.78f, 0.12f, 0.12f, FeatureType.PARK);
        } else {
            addDistrictFeature(0.10f, 0.12f, 0.20f, 0.24f, FeatureType.PARK);
            addDistrictFeature(0.75f, 0.08f, 0.17f, 0.18f, FeatureType.INDUSTRIAL_YARD);
            addDistrictFeature(0.43f, 0.73f, 0.12f, 0.11f, FeatureType.PLAZA);
        }
    }

    private void addDistrictFeature(float x, float y, float width, float height, FeatureType type) {
        districtFeatures.add(new DistrictFeature(CITY_WIDTH * x, CITY_HEIGHT * y,
                CITY_WIDTH * width, CITY_HEIGHT * height, type));
    }

    private Building createBuilding(float x, float y, float width, float height, Color roof) {
        return new Building(x, y, width, height, roof);
    }

    private boolean tryPlaceBuilding(float x, float y, float width, float height, Color roof) {
        Building candidate = createBuilding(x, y, width, height, roof);
        if (buildingTouchesWater(candidate.bounds)
                || buildingTouchesRoad(candidate.bounds)
                || buildingTouchesDistrictFeature(candidate.bounds)
                || overlapsBuilding(candidate.bounds, 12)) {
            return false;
        }
        buildings.add(candidate);
        return true;
    }

    private boolean overlapsBuilding(Rectangle bounds, float padding) {
        for (Building building : buildings) {
            if (bounds.x - padding < building.bounds.x + building.bounds.width
                    && bounds.x + bounds.width + padding > building.bounds.x
                    && bounds.y - padding < building.bounds.y + building.bounds.height
                    && bounds.y + bounds.height + padding > building.bounds.y) {
                return true;
            }
        }
        return false;
    }

    private boolean buildingTouchesRoad(Rectangle bounds) {
        for (Road road : roads) {
            float minimumDistance = road.width / 2 + 12;
            for (int row = 0; row <= 4; row++) {
                for (int column = 0; column <= 4; column++) {
                    float x = bounds.x + bounds.width * column / 4;
                    float y = bounds.y + bounds.height * row / 4;
                    if (distanceSquaredToSegment(x, y, road.x1, road.y1, road.x2, road.y2)
                            <= minimumDistance * minimumDistance) {
                        return true;
                    }
                }
            }
        }
        for (Road bridge : bridges) {
            float minimumDistance = bridge.width / 2 + 12;
            for (int row = 0; row <= 4; row++) {
                for (int column = 0; column <= 4; column++) {
                    float x = bounds.x + bounds.width * column / 4;
                    float y = bounds.y + bounds.height * row / 4;
                    if (distanceSquaredToSegment(x, y, bridge.x1, bridge.y1, bridge.x2, bridge.y2)
                            <= minimumDistance * minimumDistance) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean buildingTouchesWater(Rectangle bounds) {
        for (int row = 0; row <= 4; row++) {
            for (int column = 0; column <= 4; column++) {
                float x = bounds.x + bounds.width * column / 4;
                float y = bounds.y + bounds.height * row / 4;
                if (insideWater(x, y, 0)) return true;
            }
        }
        return false;
    }

    private boolean buildingTouchesDistrictFeature(Rectangle bounds) {
        for (DistrictFeature feature : districtFeatures) {
            if (bounds.overlaps(feature.bounds)) return true;
        }
        return false;
    }

    private void buildWalkableGrid() {
        int columns = (int) Math.ceil(CITY_WIDTH / CITY_GRID_SIZE);
        int rows = (int) Math.ceil(CITY_HEIGHT / CITY_GRID_SIZE);
        walkableCells = new boolean[rows][columns];
        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                float centerX = cellCenterX(column);
                float centerY = cellCenterY(row);
                walkableCells[row][column] = centerX < CITY_WIDTH && centerY < CITY_HEIGHT
                        && !insideBuilding(centerX, centerY, AGENT_RADIUS + 2);
            }
        }
    }

    private static float distanceSquaredToSegment(float x, float y,
            float x1, float y1, float x2, float y2) {
        float segmentX = x2 - x1;
        float segmentY = y2 - y1;
        float lengthSquared = segmentX * segmentX + segmentY * segmentY;
        float progress = MathUtils.clamp(((x - x1) * segmentX + (y - y1) * segmentY)
                / lengthSquared, 0, 1);
        float dx = x - (x1 + segmentX * progress);
        float dy = y - (y1 + segmentY * progress);
        return dx * dx + dy * dy;
    }

    private void startSimulation() {
        started = true;
        createCity();
        populateCity();
        updateCamera(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
    }

    private void handleSetupClick(int screenX, int screenY) {
        float width = Gdx.graphics.getWidth();
        float height = Gdx.graphics.getHeight();
        float y = height - screenY;
        float cardWidth = Math.min(280, (width - 72) / 3f);
        float gap = 18;
        float totalWidth = cardWidth * 3 + gap * 2;
        float firstX = (width - totalWidth) / 2f;
        float cardY = height * 0.49f;
        for (int i = 0; i < CITY_NAMES.length; i++) {
            if (inside(screenX, y, firstX + i * (cardWidth + gap), cardY, cardWidth, 160)) {
                selectedMap = i;
                return;
            }
        }
        float controlsY = height * 0.31f;
        if (inside(screenX, y, width / 2f - 120, controlsY, 240, 50)) {
            zombiesTogether = !zombiesTogether;
        } else if (inside(screenX, y, width / 2f - 145, height * 0.20f, 290, 58)) {
            startSimulation();
        } else if (inside(screenX, y, width / 2f + 58, height * 0.39f, 46, 40)) {
            initialZombieCount = Math.min(MAX_ZOMBIE_COUNT, initialZombieCount + 1);
        } else if (inside(screenX, y, width / 2f - 104, height * 0.39f, 46, 40)) {
            initialZombieCount = Math.max(MIN_ZOMBIE_COUNT, initialZombieCount - 1);
        }
    }

    private static boolean inside(float x, float y, float left, float bottom, float width, float height) {
        return x >= left && x <= left + width && y >= bottom && y <= bottom + height;
    }

    private void selectCivilians() {
        float left = Math.min(selectionStartX, selectionEndX);
        float right = Math.max(selectionStartX, selectionEndX);
        float top = Math.min(selectionStartY, selectionEndY);
        float bottom = Math.max(selectionStartY, selectionEndY);
        if (right - left < 8) {
            left -= 8;
            right += 8;
        }
        if (bottom - top < 8) {
            top -= 8;
            bottom += 8;
        }
        for (Agent agent : agents) {
            agent.selected = false;
            if (agent.zombie || agent.attacker != null) continue;
            projectedAgent.set(agent.x, agent.y, 0);
            camera.project(projectedAgent, 0, 0, Gdx.graphics.getWidth(), worldViewHeight());
            float projectedScreenY = Gdx.graphics.getHeight() - projectedAgent.y;
            float screenRadius = AGENT_RADIUS * Gdx.graphics.getWidth()
                    / (camera.viewportWidth * camera.zoom);
            agent.selected = projectedAgent.x + screenRadius >= left
                    && projectedAgent.x - screenRadius <= right
                    && projectedScreenY + screenRadius >= top
                    && projectedScreenY - screenRadius <= bottom;
        }
    }

    private void issueMoveOrder(int screenX, int screenY) {
        Vector3 destination = screenToWorld(screenX, screenY);
        float destinationX = MathUtils.clamp(destination.x, AGENT_RADIUS, CITY_WIDTH - AGENT_RADIUS);
        float destinationY = MathUtils.clamp(destination.y, AGENT_RADIUS, CITY_HEIGHT - AGENT_RADIUS);
        if (insideBuilding(destinationX, destinationY, AGENT_RADIUS)) {
            int[] cell = nearestWalkableCell(destinationX, destinationY);
            destinationX = cellCenterX(cell[0]);
            destinationY = cellCenterY(cell[1]);
        }
        for (Agent agent : agents) {
            if (!agent.selected || agent.zombie || agent.attacker != null) continue;
            releaseFortification(agent);
            List<Vector2> route = findRoute(agent.x, agent.y, destinationX, destinationY);
            float dx = destinationX - agent.x;
            float dy = destinationY - agent.y;
            if (route.isEmpty() && dx * dx + dy * dy > CITY_GRID_SIZE * CITY_GRID_SIZE) continue;
            agent.destinationX = destinationX;
            agent.destinationY = destinationY;
            agent.hasDestination = true;
            agent.route.clear();
            agent.route.addAll(route);
        }
    }

    private int actionButtonAt(int screenX, int screenY) {
        float slotSize = 36;
        float slotGap = 8;
        float slotsX = Gdx.graphics.getWidth() - (3 * slotSize + 2 * slotGap) - 24;
        float uiY = Gdx.graphics.getHeight() - screenY;
        float slotBottom = Gdx.graphics.getHeight() - HUD_HEIGHT + 8;
        if (uiY < slotBottom || uiY > slotBottom + slotSize) return -1;
        for (int index = 0; index < 3; index++) {
            float slotX = slotsX + index * (slotSize + slotGap);
            if (screenX >= slotX && screenX <= slotX + slotSize) return index;
        }
        return -1;
    }

    private void createFortificationOrder() {
        int selectedBuilders = 0;
        for (Agent agent : agents) {
            if (agent.selected && !agent.zombie && agent.attacker == null) selectedBuilders++;
        }
        if (selectedBuilders == 0) {
            constructionStatus = "Selectionnez des humains avant de construire.";
            return;
        }
        if (insideBuilding(fortificationStartX, fortificationStartY, FORTIFICATION_WIDTH / 2)
                || insideWaterway(fortificationStartX, fortificationStartY, FORTIFICATION_WIDTH / 2)
                || insideBuilding(fortificationEndX, fortificationEndY, FORTIFICATION_WIDTH / 2)
                || insideWaterway(fortificationEndX, fortificationEndY, FORTIFICATION_WIDTH / 2)) {
            constructionStatus = "Impossible de placer une extremite dans un obstacle ou l'eau.";
            return;
        }

        List<Vector2> path = findFortificationPath(fortificationStartX, fortificationStartY,
                fortificationEndX, fortificationEndY);
        if (path.size() < 2) {
            constructionStatus = "Aucun trace praticable entre ces deux points.";
            return;
        }
        int previousCount = fortifications.size();
        addFortificationPieces(path);
        if (fortifications.size() == previousCount) {
            constructionStatus = "Le trace est trop court pour construire une fortification.";
            return;
        }
        for (Agent agent : agents) {
            if (agent.selected && !agent.zombie && agent.attacker == null
                    && agent.constructionTarget == null) {
                assignNextFortification(agent);
            }
        }
        constructionStatus = "Fortification en cours : 2 s par element.";
    }

    private void convertSelectedToSoldiers() {
        int converted = 0;
        for (Agent agent : agents) {
            if (!agent.selected || agent.zombie || agent.soldier || agent.attacker != null) continue;
            releaseFortification(agent);
            agent.soldier = true;
            agent.shotCooldown = 0;
            agent.hasDestination = false;
            agent.route.clear();
            converted++;
        }
        constructionStatus = converted == 0
                ? "Selectionnez des civils pour les transformer en soldats."
                : converted + (converted == 1 ? " civil transforme en soldat." : " civils transformes en soldats.");
    }

    private List<Vector2> findFortificationPath(float startX, float startY, float endX, float endY) {
        int columns = (int) Math.ceil(CITY_WIDTH / CITY_GRID_SIZE);
        int rows = (int) Math.ceil(CITY_HEIGHT / CITY_GRID_SIZE);
        int[] start = nearestFortificationCell(startX, startY);
        int[] goal = nearestFortificationCell(endX, endY);
        int startIndex = start[1] * columns + start[0];
        int goalIndex = goal[1] * columns + goal[0];
        int[] parents = new int[columns * rows];
        Arrays.fill(parents, -2);
        float[] costs = new float[columns * rows];
        Arrays.fill(costs, Float.POSITIVE_INFINITY);
        PriorityQueue<PathNode> open = new PriorityQueue<>(Comparator.comparingDouble(node -> node.priority));
        costs[startIndex] = 0;
        parents[startIndex] = -1;
        open.add(new PathNode(startIndex, 0, fortificationHeuristic(start[0], start[1], goal[0], goal[1])));
        int[] dxs = {-1, 0, 1, -1, 1, -1, 0, 1};
        int[] dys = {-1, -1, -1, 0, 0, 1, 1, 1};

        while (!open.isEmpty()) {
            PathNode current = open.remove();
            if (current.cost > costs[current.index]) continue;
            if (current.index == goalIndex) break;
            int x = current.index % columns;
            int y = current.index / columns;
            for (int direction = 0; direction < dxs.length; direction++) {
                int nextX = x + dxs[direction];
                int nextY = y + dys[direction];
                if (!fortificationCellWalkable(nextX, nextY)) continue;
                if (dxs[direction] != 0 && dys[direction] != 0
                        && (!fortificationCellWalkable(x + dxs[direction], y)
                                || !fortificationCellWalkable(x, y + dys[direction]))) {
                    continue;
                }
                int nextIndex = nextY * columns + nextX;
                float nextCost = current.cost + (dxs[direction] != 0 && dys[direction] != 0
                        ? (float) Math.sqrt(2) : 1);
                if (nextCost >= costs[nextIndex]) continue;
                costs[nextIndex] = nextCost;
                parents[nextIndex] = current.index;
                float priority = nextCost + fortificationHeuristic(nextX, nextY, goal[0], goal[1]);
                open.add(new PathNode(nextIndex, nextCost, priority));
            }
        }

        if (parents[goalIndex] == -2) return new ArrayList<>();
        List<Vector2> reversePath = new ArrayList<>();
        for (int current = goalIndex; current >= 0; current = parents[current]) {
            reversePath.add(new Vector2(cellCenterX(current % columns), cellCenterY(current / columns)));
            if (current == startIndex) break;
        }
        List<Vector2> path = new ArrayList<>();
        for (int index = reversePath.size() - 1; index >= 0; index--) path.add(reversePath.get(index));
        return smoothFortificationPath(path);
    }

    private int[] nearestFortificationCell(float x, float y) {
        int columns = (int) Math.ceil(CITY_WIDTH / CITY_GRID_SIZE);
        int rows = (int) Math.ceil(CITY_HEIGHT / CITY_GRID_SIZE);
        int nearestX = -1;
        int nearestY = -1;
        float bestDistance = Float.MAX_VALUE;
        for (int cellY = 0; cellY < rows; cellY++) {
            for (int cellX = 0; cellX < columns; cellX++) {
                if (!fortificationCellWalkable(cellX, cellY)) continue;
                float dx = cellCenterX(cellX) - x;
                float dy = cellCenterY(cellY) - y;
                float distance = dx * dx + dy * dy;
                if (distance < bestDistance) {
                    bestDistance = distance;
                    nearestX = cellX;
                    nearestY = cellY;
                }
            }
        }
        if (nearestX < 0) return new int[] {0, 0};
        return new int[] {nearestX, nearestY};
    }

    private boolean fortificationCellWalkable(int x, int y) {
        if (!walkableCell(x, y)) return false;
        float centerX = cellCenterX(x);
        float centerY = cellCenterY(y);
        if (insideBuilding(centerX, centerY, FORTIFICATION_WIDTH / 2)
                || insideWaterway(centerX, centerY, FORTIFICATION_WIDTH / 2)) return false;
        for (Fortification fortification : fortifications) {
            if (fortification.built && distanceSquaredToSegment(centerX, centerY,
                    fortification.x1, fortification.y1, fortification.x2, fortification.y2)
                    <= (FORTIFICATION_WIDTH + CITY_GRID_SIZE) * (FORTIFICATION_WIDTH + CITY_GRID_SIZE)) {
                return false;
            }
        }
        return true;
    }

    private float fortificationHeuristic(int x, int y, int goalX, int goalY) {
        int dx = Math.abs(goalX - x);
        int dy = Math.abs(goalY - y);
        return Math.max(dx, dy) + ((float) Math.sqrt(2) - 1) * Math.min(dx, dy);
    }

    private List<Vector2> smoothFortificationPath(List<Vector2> path) {
        if (path.size() < 3) return path;
        List<Vector2> smoothed = new ArrayList<>();
        int start = 0;
        smoothed.add(path.get(0));
        while (start < path.size() - 1) {
            int next = path.size() - 1;
            while (next > start + 1 && !hasFortificationClearRouteSegment(
                    path.get(start).x, path.get(start).y, path.get(next).x, path.get(next).y)) {
                next--;
            }
            smoothed.add(path.get(next));
            start = next;
        }
        return smoothed;
    }

    private boolean hasFortificationClearRouteSegment(float fromX, float fromY, float toX, float toY) {
        float dx = toX - fromX;
        float dy = toY - fromY;
        int samples = Math.max(1, (int) (Math.sqrt(dx * dx + dy * dy) / 8));
        for (int index = 0; index <= samples; index++) {
            float progress = index / (float) samples;
            float x = fromX + dx * progress;
            float y = fromY + dy * progress;
            if (insideBuilding(x, y, FORTIFICATION_WIDTH / 2)
                    || insideWaterway(x, y, FORTIFICATION_WIDTH / 2)) return false;
            for (Fortification fortification : fortifications) {
                if (fortification.built && distanceSquaredToSegment(x, y,
                        fortification.x1, fortification.y1, fortification.x2, fortification.y2)
                        <= (FORTIFICATION_WIDTH * 2) * (FORTIFICATION_WIDTH * 2)) return false;
            }
        }
        return true;
    }

    private void addFortificationPieces(List<Vector2> path) {
        Vector2 pieceStart = path.get(0);
        float pieceProgress = 0;
        for (int index = 1; index < path.size(); index++) {
            Vector2 edgeStart = path.get(index - 1);
            Vector2 edgeEnd = path.get(index);
            float dx = edgeEnd.x - edgeStart.x;
            float dy = edgeEnd.y - edgeStart.y;
            float edgeLength = (float) Math.sqrt(dx * dx + dy * dy);
            if (edgeLength <= 0) continue;
            float consumed = 0;
            while (consumed < edgeLength) {
                float remaining = FORTIFICATION_PIECE_LENGTH - pieceProgress;
                float step = Math.min(remaining, edgeLength - consumed);
                consumed += step;
                pieceProgress += step;
                Vector2 pieceEnd = new Vector2(edgeStart.x + dx * consumed / edgeLength,
                        edgeStart.y + dy * consumed / edgeLength);
                if (pieceProgress >= FORTIFICATION_PIECE_LENGTH - 0.01f) {
                    fortifications.add(new Fortification(pieceStart.x, pieceStart.y,
                            pieceEnd.x, pieceEnd.y));
                    pieceStart = pieceEnd;
                    pieceProgress = 0;
                }
            }
        }
        Vector2 pathEnd = path.get(path.size() - 1);
        if (pieceProgress > 2) {
            fortifications.add(new Fortification(pieceStart.x, pieceStart.y, pathEnd.x, pathEnd.y));
        }
    }

    private void assignNextFortification(Agent builder) {
        Fortification closest = null;
        float closestDistance = Float.MAX_VALUE;
        for (Fortification fortification : fortifications) {
            if (fortification.built || fortification.builder != null) continue;
            float targetX = (fortification.x1 + fortification.x2) / 2;
            float targetY = (fortification.y1 + fortification.y2) / 2;
            float dx = targetX - builder.x;
            float dy = targetY - builder.y;
            float distance = dx * dx + dy * dy;
            if (distance < closestDistance) {
                closest = fortification;
                closestDistance = distance;
            }
        }
        if (closest == null) return;
        float targetX = (closest.x1 + closest.x2) / 2;
        float targetY = (closest.y1 + closest.y2) / 2;
        List<Vector2> route = findRoute(builder.x, builder.y, targetX, targetY);
        if (route.isEmpty() && closestDistance > CITY_GRID_SIZE * CITY_GRID_SIZE) return;
        closest.builder = builder;
        builder.constructionTarget = closest;
        builder.destinationX = targetX;
        builder.destinationY = targetY;
        builder.hasDestination = true;
        builder.route.clear();
        builder.route.addAll(route);
    }

    private void releaseFortification(Agent builder) {
        if (builder.constructionTarget != null && !builder.constructionTarget.built
                && builder.constructionTarget.builder == builder) {
            builder.constructionTarget.builder = null;
            builder.constructionTarget.constructionProgress = 0;
        }
        builder.constructionTarget = null;
    }

    private void advanceFortificationConstruction(float delta) {
        for (Fortification fortification : fortifications) {
            if (fortification.built || fortification.builder == null) continue;
            Agent builder = fortification.builder;
            if (builder.zombie || builder.attacker != null || builder.attackTarget != null) {
                releaseFortification(builder);
                continue;
            }
            float targetX = (fortification.x1 + fortification.x2) / 2;
            float targetY = (fortification.y1 + fortification.y2) / 2;
            float dx = targetX - builder.x;
            float dy = targetY - builder.y;
            if (dx * dx + dy * dy > 24 * 24) continue;
            fortification.constructionProgress += delta;
            if (fortification.constructionProgress >= FORTIFICATION_BUILD_TIME) {
                fortification.built = true;
                builder.constructionTarget = null;
                builder.hasDestination = false;
                builder.route.clear();
                assignNextFortification(builder);
            }
        }
    }

    private boolean insideWaterway(float x, float y, float padding) {
        float blockedDistance = WATER_WIDTH / 2 + padding;
        for (Waterway waterway : waterways) {
            if (distanceSquaredToSegment(x, y, waterway.x1, waterway.y1,
                    waterway.x2, waterway.y2) <= blockedDistance * blockedDistance) return true;
        }
        return false;
    }

    private Vector3 screenToWorld(int screenX, int screenY) {
        float height = worldViewHeight();
        return camera.unproject(new Vector3(screenX, screenY, 0),
                0, 0, Gdx.graphics.getWidth(), height);
    }

    private int clampWorldScreenY(int screenY) {
        return MathUtils.clamp(screenY, (int) HUD_HEIGHT, Gdx.graphics.getHeight());
    }

    private float worldViewHeight() {
        return Math.max(1, Gdx.graphics.getHeight() - HUD_HEIGHT);
    }

    private List<Vector2> findRoute(float startX, float startY, float destinationX, float destinationY) {
        int columns = (int) Math.ceil(CITY_WIDTH / CITY_GRID_SIZE);
        int rows = (int) Math.ceil(CITY_HEIGHT / CITY_GRID_SIZE);
        int[] start = nearestWalkableCell(startX, startY);
        int[] goal = nearestWalkableCell(destinationX, destinationY);
        int startIndex = start[1] * columns + start[0];
        int goalIndex = goal[1] * columns + goal[0];
        int[] parents = new int[columns * rows];
        java.util.Arrays.fill(parents, -2);
        int[] queue = new int[columns * rows];
        int head = 0;
        int tail = 0;
        queue[tail++] = startIndex;
        parents[startIndex] = -1;
        int[] dxs = {0, 0, -1, 1};
        int[] dys = {-1, 1, 0, 0};
        while (head < tail && parents[goalIndex] == -2) {
            int current = queue[head++];
            int x = current % columns;
            int y = current / columns;
            for (int direction = 0; direction < dxs.length; direction++) {
                int nextX = x + dxs[direction];
                int nextY = y + dys[direction];
                if (nextX < 0 || nextX >= columns || nextY < 0 || nextY >= rows) continue;
                int next = nextY * columns + nextX;
                if (parents[next] != -2 || !walkableCell(nextX, nextY)) continue;
                parents[next] = current;
                queue[tail++] = next;
            }
        }
        List<Vector2> route = new ArrayList<>();
        if (parents[goalIndex] == -2) return route;
        List<Integer> reversePath = new ArrayList<>();
        for (int current = goalIndex; current != startIndex; current = parents[current]) {
            reversePath.add(current);
        }
        for (int i = reversePath.size() - 1; i >= 0; i--) {
            int cell = reversePath.get(i);
            route.add(new Vector2(cellCenterX(cell % columns), cellCenterY(cell / columns)));
        }
        if (!insideBuilding(destinationX, destinationY, AGENT_RADIUS)) {
            route.add(new Vector2(destinationX, destinationY));
        }
        return smoothRoute(startX, startY, route);
    }

    private List<Vector2> smoothRoute(float startX, float startY, List<Vector2> route) {
        List<Vector2> smoothed = new ArrayList<>();
        float fromX = startX;
        float fromY = startY;
        for (int i = 0; i < route.size();) {
            int furthest = i;
            for (int candidate = route.size() - 1; candidate > i; candidate--) {
                Vector2 waypoint = route.get(candidate);
                if (hasClearRouteSegment(fromX, fromY, waypoint.x, waypoint.y)) {
                    furthest = candidate;
                    break;
                }
            }
            Vector2 waypoint = route.get(furthest);
            smoothed.add(waypoint);
            fromX = waypoint.x;
            fromY = waypoint.y;
            i = furthest + 1;
        }
        return smoothed;
    }

    private boolean hasClearRouteSegment(float fromX, float fromY, float toX, float toY) {
        float dx = toX - fromX;
        float dy = toY - fromY;
        int samples = Math.max(1, (int) (Math.sqrt(dx * dx + dy * dy) / 12));
        for (int i = 1; i < samples; i++) {
            float progress = i / (float) samples;
            if (insideBuilding(fromX + dx * progress, fromY + dy * progress, AGENT_RADIUS + 2)) {
                return false;
            }
        }
        return true;
    }

    private int[] nearestWalkableCell(float x, float y) {
        int columns = (int) Math.ceil(CITY_WIDTH / CITY_GRID_SIZE);
        int rows = (int) Math.ceil(CITY_HEIGHT / CITY_GRID_SIZE);
        int nearestX = 0;
        int nearestY = 0;
        float bestDistance = Float.MAX_VALUE;
        for (int cellY = 0; cellY < rows; cellY++) {
            for (int cellX = 0; cellX < columns; cellX++) {
                if (!walkableCell(cellX, cellY)) continue;
                float dx = cellCenterX(cellX) - x;
                float dy = cellCenterY(cellY) - y;
                float distance = dx * dx + dy * dy;
                if (distance < bestDistance) {
                    bestDistance = distance;
                    nearestX = cellX;
                    nearestY = cellY;
                }
            }
        }
        return new int[] {nearestX, nearestY};
    }

    private boolean walkableCell(int x, int y) {
        return walkableCells != null && y >= 0 && y < walkableCells.length
                && x >= 0 && x < walkableCells[y].length && walkableCells[y][x];
    }

    private float cellCenterX(int x) {
        return Math.min(CITY_WIDTH - AGENT_RADIUS, (x + 0.5f) * CITY_GRID_SIZE);
    }

    private float cellCenterY(int y) {
        return Math.min(CITY_HEIGHT - AGENT_RADIUS, (y + 0.5f) * CITY_GRID_SIZE);
    }

    private void drawConfiguration() {
        float width = Gdx.graphics.getWidth();
        float height = Gdx.graphics.getHeight();
        float cardWidth = Math.min(280, (width - 72) / 3f);
        float gap = 18;
        float firstX = (width - (cardWidth * 3 + gap * 2)) / 2f;
        float cardY = height * 0.49f;
        uiCamera.setToOrtho(false, width, height);
        shapes.setProjectionMatrix(uiCamera.combined);
        batch.setProjectionMatrix(uiCamera.combined);

        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(0.055f, 0.065f, 0.065f, 1f);
        shapes.rect(0, 0, width, height);
        shapes.setColor(0.16f, 0.19f, 0.17f, 1f);
        shapes.rect(0, height * 0.46f, width, 3);
        for (int i = 0; i < CITY_NAMES.length; i++) {
            float x = firstX + i * (cardWidth + gap);
            shapes.setColor(i == selectedMap ? 0.33f : 0.14f,
                    i == selectedMap ? 0.25f : 0.17f,
                    i == selectedMap ? 0.15f : 0.16f, 1f);
            shapes.rect(x, cardY, cardWidth, 160);
            shapes.setColor(i == selectedMap ? 0.87f : 0.31f,
                    i == selectedMap ? 0.57f : 0.34f,
                    i == selectedMap ? 0.23f : 0.31f, 1f);
            shapes.rect(x, cardY + 156, cardWidth, 4);
            drawMapPreview(x + 14, cardY + 44, cardWidth - 28, 98, i);
        }
        shapes.setColor(0.10f, 0.13f, 0.13f, 1f);
        shapes.rect(width / 2f - 120, height * 0.31f, 240, 50);
        shapes.setColor(0.18f, 0.22f, 0.20f, 1f);
        shapes.rect(width / 2f - 145, height * 0.20f, 290, 58);
        shapes.setColor(0.72f, 0.44f, 0.20f, 1f);
        shapes.rect(width / 2f - 145, height * 0.20f, 290, 4);
        float counterY = height * 0.39f;
        shapes.setColor(0.16f, 0.18f, 0.18f, 1f);
        shapes.rect(width / 2f - 104, counterY, 46, 40);
        shapes.rect(width / 2f + 58, counterY, 46, 40);
        shapes.end();

        batch.begin();
        Fonts.get().setColor(0.92f, 0.95f, 0.91f, 1f);
        Fonts.get().getData().setScale(1.65f);
        Fonts.get().draw(batch, "CONFIGURATION DE LA PARTIE", width / 2f - 225, height - 52);
        Fonts.get().getData().setScale(1f);
        Fonts.get().setColor(0.68f, 0.73f, 0.68f, 1f);
        Fonts.get().draw(batch, "420 habitants, 270 batiments et des ponts sur la riviere.",
                width / 2f - 228, height - 83);
        for (int i = 0; i < CITY_NAMES.length; i++) {
            float x = firstX + i * (cardWidth + gap);
            Fonts.get().setColor(i == selectedMap ? Color.GOLD : Color.WHITE);
            Fonts.get().draw(batch, CITY_NAMES[i], x + 12, cardY + 28);
        }
        Fonts.get().setColor(0.82f, 0.86f, 0.82f, 1f);
        Fonts.get().draw(batch, "ZOMBIES AU DEPART", width / 2f - 68, height * 0.45f);
        Fonts.get().setColor(Color.WHITE);
        Fonts.get().draw(batch, "-", width / 2f - 86, counterY + 27);
        Fonts.get().draw(batch, "+" , width / 2f + 73, counterY + 27);
        Fonts.get().setColor(0.49f, 0.94f, 0.52f, 1f);
        Fonts.get().draw(batch, Integer.toString(initialZombieCount), width / 2f - 8, counterY + 27);
        Fonts.get().setColor(0.82f, 0.86f, 0.82f, 1f);
        Fonts.get().draw(batch, zombiesTogether ? "DEPART GROUPE : depuis le carrefour" : "DEPART DISPERSE : repartis en ville",
                width / 2f - 153, height * 0.31f + 30);
        Fonts.get().setColor(0.98f, 0.81f, 0.52f, 1f);
        Fonts.get().draw(batch, "LANCER LA SIMULATION", width / 2f - 92, height * 0.20f + 36);
        Fonts.get().setColor(0.68f, 0.73f, 0.68f, 1f);
        Fonts.get().draw(batch, "Fleches : choix   Haut/Bas : nombre   Tab : depart groupe/disperse   Entree : lancer   Echap : menu",
                24, 30);
        Fonts.get().setColor(Color.WHITE);
        batch.end();
    }

    private void drawMapPreview(float x, float y, float width, float height, int mapIndex) {
        shapes.setColor(mapIndex == 1 ? 0.26f : mapIndex == 2 ? 0.34f : 0.31f,
                mapIndex == 1 ? 0.29f : mapIndex == 2 ? 0.34f : 0.32f,
                mapIndex == 1 ? 0.25f : mapIndex == 2 ? 0.30f : 0.28f, 1f);
        shapes.rect(x, y, width, height);
        shapes.setColor(0.18f, 0.20f, 0.20f, 1f);
        int streetRows = mapIndex == 1 ? 6 : 4;
        int streetColumns = mapIndex == 1 ? 9 : mapIndex == 2 ? 5 : 6;
        float streetWidth = mapIndex == 1 ? height * 0.035f
                : mapIndex == 2 ? height * 0.075f : height * 0.052f;
        for (int row = 1; row < streetRows; row++) {
            float roadY = y + height * row / streetRows;
            shapes.rect(x, roadY, width, streetWidth);
        }
        for (int column = 1; column < streetColumns; column++) {
            float roadX = x + width * column / streetColumns;
            shapes.rect(roadX, y, streetWidth, height);
        }
        if (mapIndex == 0) {
            shapes.rectLine(x + width * 0.47f, y + height * 0.50f,
                    x + width * 0.08f, y + height * 0.95f, streetWidth * 0.8f);
            shapes.rectLine(x + width * 0.47f, y + height * 0.50f,
                    x + width * 0.94f, y + height * 0.12f, streetWidth * 0.8f);
        } else if (mapIndex == 2) {
            shapes.rectLine(x + width * 0.03f, y + height * 0.08f,
                    x + width * 0.96f, y + height * 0.92f, streetWidth * 1.5f);
        }
        shapes.setColor(mapIndex == 2 ? 0.38f : mapIndex == 1 ? 0.49f : 0.45f,
                mapIndex == 2 ? 0.42f : mapIndex == 1 ? 0.44f : 0.37f,
                mapIndex == 2 ? 0.43f : mapIndex == 1 ? 0.36f : 0.31f, 1f);
        int buildingRows = mapIndex == 1 ? 5 : 3;
        int buildingColumns = mapIndex == 1 ? 8 : mapIndex == 2 ? 4 : 6;
        for (int row = 0; row < buildingRows; row++) {
            for (int column = 0; column < buildingColumns; column++) {
                float cellX = x + width * (column + 0.14f) / buildingColumns;
                float cellY = y + height * (row + 0.15f) / buildingRows;
                float buildingWidth = width / buildingColumns
                        * (mapIndex == 1 ? 0.48f : mapIndex == 2 ? 0.76f : 0.62f);
                float buildingHeight = height / buildingRows
                        * (mapIndex == 2 ? 0.68f : mapIndex == 1 ? 0.60f : 0.72f);
                if (mapIndex == 0) {
                    cellX += MathUtils.sin((row * buildingColumns + column) * 1.7f) * width * 0.018f;
                    cellY += MathUtils.cos((row * buildingColumns + column) * 1.2f) * height * 0.025f;
                }
                shapes.rect(cellX, cellY, buildingWidth, buildingHeight);
            }
        }
        if (mapIndex == 0) {
            shapes.setColor(0.58f, 0.50f, 0.39f, 1f);
            shapes.rect(x + width * 0.40f, y + height * 0.35f, width * 0.15f, height * 0.18f);
        } else if (mapIndex == 1) {
            shapes.setColor(0.60f, 0.34f, 0.21f, 1f);
            shapes.rect(x + width * 0.13f, y + height * 0.71f, width * 0.18f, height * 0.18f);
        } else {
            shapes.setColor(0.29f, 0.39f, 0.27f, 1f);
            shapes.rect(x + width * 0.04f, y + height * 0.06f, width * 0.21f, height * 0.22f);
        }
        shapes.setColor(0.19f, 0.43f, 0.54f, 1f);
        float[][] riverPoints = mapIndex == 1
                ? new float[][] {{-0.03f, 0.24f}, {0.30f, 0.46f}, {0.58f, 0.56f},
                    {0.86f, 0.75f}, {1.03f, 0.70f}}
                : mapIndex == 2
                ? new float[][] {{-0.03f, 0.84f}, {0.50f, 0.52f}, {1.03f, 0.17f}}
                : new float[][] {{-0.03f, 0.70f}, {0.28f, 0.61f}, {0.58f, 0.48f},
                    {0.86f, 0.32f}, {1.03f, 0.30f}};
        for (int i = 0; i < riverPoints.length - 1; i++) {
            shapes.rectLine(x + width * riverPoints[i][0], y + height * riverPoints[i][1],
                    x + width * riverPoints[i + 1][0], y + height * riverPoints[i + 1][1],
                    height * 0.09f);
        }
        shapes.setColor(mapIndex == 1 ? 0.62f : 0.73f, 0.64f, 0.47f, 1f);
        for (int i = 0; i < 3; i++) {
            float bridgeX = x + width * (0.24f + i * 0.26f);
            float bridgeY = y + height * (mapIndex == 2 ? 0.70f - i * 0.17f : 0.46f);
            shapes.rect(bridgeX - width * 0.025f, bridgeY - height * 0.05f,
                    width * 0.05f, height * 0.10f);
        }
    }

    private void populateCity() {
        for (int i = 0; i < CIVILIAN_COUNT; i++) {
            float[] position = randomWalkablePosition();
            float angle = random.nextFloat() * MathUtils.PI2;
            agents.add(new Agent(false, position[0], position[1],
                    MathUtils.cos(angle) * 20, MathUtils.sin(angle) * 20,
                    random.nextFloat() * MathUtils.PI2));
        }
        float[] origin = {CITY_WIDTH * 3 / 7f, CITY_HEIGHT * 0.25f};
        if (insideBuilding(origin[0], origin[1], AGENT_RADIUS + 25)) {
            origin = randomWalkablePosition();
        }
        for (int i = 0; i < initialZombieCount; i++) {
            float[] position;
            if (zombiesTogether) {
                float angle = random.nextFloat() * MathUtils.PI2;
                float distance = random.nextFloat() * 25;
                float x = origin[0] + MathUtils.cos(angle) * distance;
                float y = origin[1] + MathUtils.sin(angle) * distance;
                position = insideBuilding(x, y, AGENT_RADIUS)
                        ? origin : new float[] {x, y};
            } else {
                position = randomWalkablePosition();
            }
            float angle = random.nextFloat() * MathUtils.PI2;
            agents.add(new Agent(true, position[0], position[1],
                    MathUtils.cos(angle) * 17, MathUtils.sin(angle) * 17,
                    random.nextFloat() * MathUtils.PI2));
        }
    }

    private float[] randomWalkablePosition() {
        for (int attempt = 0; attempt < 1000; attempt++) {
            float x = AGENT_RADIUS + random.nextFloat() * (CITY_WIDTH - AGENT_RADIUS * 2);
            float y = AGENT_RADIUS + random.nextFloat() * (CITY_HEIGHT - AGENT_RADIUS * 2);
            if (!insideBuilding(x, y, AGENT_RADIUS + 8)) return new float[] {x, y};
        }
        throw new IllegalStateException("Impossible de placer une unite dans la ville.");
    }

    @Override
    public void render(float delta) {
        float step = Math.min(delta, 0.05f);
        elapsed += step;
        if (!started) {
            Gdx.gl.glViewport(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
            drawConfiguration();
            return;
        }
        moveCameraWithKeys(step);
        updateAgents(step);
        ScreenUtils.clear(0.10f, 0.14f, 0.13f, 1f);
        Gdx.gl.glViewport(0, 0, Gdx.graphics.getWidth(), (int) worldViewHeight());
        camera.update();
        batch.setProjectionMatrix(camera.combined);
        shapes.setProjectionMatrix(camera.combined);
        drawCity();
        drawAgents();
        drawInterface();
    }

    private void updateAgents(float delta) {
        advanceInfection(delta);
        updateSoldierCombat(delta);
        int count = agents.size();
        float[] oldX = new float[count];
        float[] oldY = new float[count];
        float[] oldVx = new float[count];
        float[] oldVy = new float[count];
        boolean[] oldZombie = new boolean[count];
        float[] nextX = new float[count];
        float[] nextY = new float[count];
        float[] nextVx = new float[count];
        float[] nextVy = new float[count];
        for (int i = 0; i < count; i++) {
            Agent agent = agents.get(i);
            oldX[i] = agent.x;
            oldY[i] = agent.y;
            oldVx[i] = agent.vx;
            oldVy[i] = agent.vy;
            oldZombie[i] = agent.zombie;
            agent.transformedTimer = Math.max(0, agent.transformedTimer - delta);
        }

        for (int i = 0; i < count; i++) {
            Agent agent = agents.get(i);
            if (agent.attacker != null || agent.attackTarget != null) {
                nextX[i] = oldX[i];
                nextY[i] = oldY[i];
                nextVx[i] = 0;
                nextVy[i] = 0;
                continue;
            }
            agent.fortificationAttackCooldown = Math.max(0,
                    agent.fortificationAttackCooldown - delta);
            float separationX = 0;
            float separationY = 0;
            float flockX = 0;
            float flockY = 0;
            float velocityX = 0;
            float velocityY = 0;
            int neighbors = 0;
            for (int j = 0; j < count; j++) {
                if (i == j || agents.get(j).eliminated || oldZombie[j] != oldZombie[i]) continue;
                float dx = oldX[j] - oldX[i];
                float dy = oldY[j] - oldY[i];
                float distanceSquared = dx * dx + dy * dy;
                if (distanceSquared > 120 * 120) continue;
                float distance = (float) Math.sqrt(distanceSquared);
                flockX += oldX[j];
                flockY += oldY[j];
                velocityX += oldVx[j];
                velocityY += oldVy[j];
                neighbors++;
                if (distance > 0 && distance < 38) {
                    float strength = (38 - distance) / 38;
                    separationX -= dx / distance * strength;
                    separationY -= dy / distance * strength;
                }
            }

            float steeringX = 0;
            float steeringY = 0;
            if (neighbors > 0) {
                if (!oldZombie[i] && !agent.soldier && !agent.hasDestination) {
                    flockX = flockX / neighbors - oldX[i];
                    flockY = flockY / neighbors - oldY[i];
                    steeringX += normalizeX(flockX, flockY) * 4;
                    steeringY += normalizeY(flockX, flockY) * 4;
                    steeringX += (velocityX / neighbors - oldVx[i]) * 0.14f;
                    steeringY += (velocityY / neighbors - oldVy[i]) * 0.14f;
                }
                steeringX += separationX * 68;
                steeringY += separationY * 68;
            }

            int target = -1;
            float targetDistanceSquared = Float.MAX_VALUE;
            int visibleThreat = -1;
            for (int j = 0; j < count; j++) {
                Agent other = agents.get(j);
                if (agents.get(j).eliminated || oldZombie[j] == oldZombie[i]) continue;
                if (other.attacker != null) continue;
                float dx = oldX[j] - oldX[i];
                float dy = oldY[j] - oldY[i];
                float distanceSquared = dx * dx + dy * dy;
                if (distanceSquared > 430 * 430 || distanceSquared >= targetDistanceSquared
                        || !hasLineOfSight(oldX[i], oldY[i], oldX[j], oldY[j])) continue;
                targetDistanceSquared = distanceSquared;
                if (oldZombie[i]) target = j;
                else visibleThreat = j;
            }

            Fortification blockingFortification = oldZombie[i] && target < 0
                    ? findBlockingFortification(oldX[i], oldY[i]) : null;
            float maxSpeed;
            if (oldZombie[i] && target >= 0) {
                float dx = oldX[target] - oldX[i];
                float dy = oldY[target] - oldY[i];
                float distance = (float) Math.sqrt(dx * dx + dy * dy);
                maxSpeed = distance < 100 ? 118 : 62;
                float[] seek = steeringToward(oldX[i], oldY[i], oldVx[i], oldVy[i],
                        oldX[target], oldY[target], maxSpeed, 22);
                steeringX += seek[0];
                steeringY += seek[1];
            } else if (oldZombie[i] && blockingFortification != null) {
                float closestX = closestSegmentX(oldX[i], oldY[i],
                        blockingFortification.x1, blockingFortification.y1,
                        blockingFortification.x2, blockingFortification.y2);
                float closestY = closestSegmentY(oldX[i], oldY[i],
                        blockingFortification.x1, blockingFortification.y1,
                        blockingFortification.x2, blockingFortification.y2);
                float distanceSquared = distanceSquaredToSegment(oldX[i], oldY[i],
                        blockingFortification.x1, blockingFortification.y1,
                        blockingFortification.x2, blockingFortification.y2);
                float attackRange = FORTIFICATION_WIDTH / 2 + AGENT_RADIUS + 5;
                if (distanceSquared <= attackRange * attackRange) {
                    maxSpeed = 0;
                    if (agent.fortificationAttackCooldown <= 0) {
                        blockingFortification.health -= 1;
                        agent.fortificationAttackCooldown = ZOMBIE_FORTIFICATION_ATTACK_INTERVAL;
                        if (blockingFortification.health <= 0) blockingFortification.built = false;
                    }
                } else {
                    maxSpeed = 62;
                    float[] seek = steeringToward(oldX[i], oldY[i], oldVx[i], oldVy[i],
                            closestX, closestY, maxSpeed, attackRange * 0.65f);
                    steeringX += seek[0];
                    steeringY += seek[1];
                }
            } else if (!oldZombie[i] && agent.soldier && visibleThreat >= 0) {
                int exposedThreats = 0;
                float threatX = 0;
                float threatY = 0;
                for (int j = 0; j < count; j++) {
                    Agent other = agents.get(j);
                    if (!oldZombie[j] || other.eliminated) continue;
                    float dx = oldX[j] - oldX[i];
                    float dy = oldY[j] - oldY[i];
                    if (dx * dx + dy * dy > SOLDIER_DANGER_RADIUS * SOLDIER_DANGER_RADIUS
                            || !hasLineOfSight(oldX[i], oldY[i], oldX[j], oldY[j])
                            || hasFortificationCover(oldX[i], oldY[i], oldX[j], oldY[j])) continue;
                    exposedThreats++;
                    threatX += dx;
                    threatY += dy;
                }
                if (exposedThreats >= SOLDIER_OVERWHELMING_ZOMBIE_COUNT) {
                    steeringX -= normalizeX(threatX, threatY) * 34;
                    steeringY -= normalizeY(threatX, threatY) * 34;
                    maxSpeed = 30;
                } else {
                    maxSpeed = 8;
                }
            } else if (!oldZombie[i] && visibleThreat >= 0) {
                float dx = oldX[i] - oldX[visibleThreat];
                float dy = oldY[i] - oldY[visibleThreat];
                steeringX += normalizeX(dx, dy) * 105;
                steeringY += normalizeY(dx, dy) * 105;
                maxSpeed = 76;
            } else if (!oldZombie[i] && agent.hasDestination) {
                Vector2 waypoint = agent.route.peekFirst();
                float targetX = waypoint == null ? agent.destinationX : waypoint.x;
                float targetY = waypoint == null ? agent.destinationY : waypoint.y;
                float dx = targetX - oldX[i];
                float dy = targetY - oldY[i];
                while (waypoint != null && dx * dx + dy * dy < 12 * 12) {
                    agent.route.removeFirst();
                    waypoint = agent.route.peekFirst();
                    targetX = waypoint == null ? agent.destinationX : waypoint.x;
                    targetY = waypoint == null ? agent.destinationY : waypoint.y;
                    dx = targetX - oldX[i];
                    dy = targetY - oldY[i];
                }
                float[] seek = steeringToward(oldX[i], oldY[i], oldVx[i], oldVy[i],
                        targetX, targetY, 62, waypoint == null ? 8 : 5);
                steeringX += seek[0];
                steeringY += seek[1];
                maxSpeed = 62;
            } else if (!oldZombie[i] && !agent.soldier) {
                agent.wanderChangeTimer -= delta;
                if (agent.wanderChangeTimer <= 0) {
                    agent.wanderTargetAngle = random.nextFloat() * MathUtils.PI2;
                    agent.wanderChangeTimer = 1.2f + random.nextFloat() * 2.8f;
                    agent.wanderSpeed = 27 + random.nextFloat() * 19;
                }
                agent.wanderAngle = MathUtils.lerpAngle(agent.wanderAngle,
                        agent.wanderTargetAngle, Math.min(1, delta * 1.4f));
                steeringX += (MathUtils.cos(agent.wanderAngle) * agent.wanderSpeed - oldVx[i]) * 1.8f;
                steeringY += (MathUtils.sin(agent.wanderAngle) * agent.wanderSpeed - oldVy[i]) * 1.8f;
                maxSpeed = agent.wanderSpeed;
            } else {
                float turnNoise = oldZombie[i] ? 2.8f : 1.3f;
                agent.wanderAngle += (random.nextFloat() - 0.5f) * delta * turnNoise;
                float wanderStrength = oldZombie[i] ? 25 : 9;
                steeringX += MathUtils.cos(agent.wanderAngle) * wanderStrength;
                steeringY += MathUtils.sin(agent.wanderAngle) * wanderStrength;
                maxSpeed = oldZombie[i] ? 27 : 38;
            }

            float[] obstacleSteering = obstacleAvoidance(oldX[i], oldY[i]);
            steeringX += obstacleSteering[0];
            steeringY += obstacleSteering[1];
            if (oldX[i] < 90) steeringX += 75;
            if (oldX[i] > CITY_WIDTH - 90) steeringX -= 75;
            if (oldY[i] < 90) steeringY += 75;
            if (oldY[i] > CITY_HEIGHT - 90) steeringY -= 75;

            float vx = oldVx[i] + steeringX * delta;
            float vy = oldVy[i] + steeringY * delta;
            float speed = (float) Math.sqrt(vx * vx + vy * vy);
            if (speed < 0.01f) {
                vx = MathUtils.cos(agent.phase);
                vy = MathUtils.sin(agent.phase);
                speed = 1;
            }
            if (speed > maxSpeed) {
                vx = vx / speed * maxSpeed;
                vy = vy / speed * maxSpeed;
            }
            float candidateX = MathUtils.clamp(oldX[i] + vx * delta, AGENT_RADIUS, CITY_WIDTH - AGENT_RADIUS);
            float candidateY = MathUtils.clamp(oldY[i] + vy * delta, AGENT_RADIUS, CITY_HEIGHT - AGENT_RADIUS);
            if (insideAgentObstacle(candidateX, candidateY, AGENT_RADIUS, oldZombie[i])) {
                float xOnly = MathUtils.clamp(oldX[i] + vx * delta, AGENT_RADIUS, CITY_WIDTH - AGENT_RADIUS);
                float yOnly = MathUtils.clamp(oldY[i] + vy * delta, AGENT_RADIUS, CITY_HEIGHT - AGENT_RADIUS);
                boolean canMoveX = !insideAgentObstacle(xOnly, oldY[i], AGENT_RADIUS, oldZombie[i]);
                boolean canMoveY = !insideAgentObstacle(oldX[i], yOnly, AGENT_RADIUS, oldZombie[i]);
                if (canMoveX && canMoveY) {
                    if (Math.abs(vx) >= Math.abs(vy)) {
                        candidateX = xOnly;
                        candidateY = oldY[i];
                        vy *= -0.45f;
                    } else {
                        candidateX = oldX[i];
                        candidateY = yOnly;
                        vx *= -0.45f;
                    }
                } else if (canMoveX) {
                    candidateX = xOnly;
                    candidateY = oldY[i];
                    vy *= -0.45f;
                } else if (canMoveY) {
                    candidateX = oldX[i];
                    candidateY = yOnly;
                    vx *= -0.45f;
                } else {
                    candidateX = oldX[i];
                    candidateY = oldY[i];
                    vx *= -0.35f;
                    vy *= -0.35f;
                }
            }
            nextX[i] = candidateX;
            nextY[i] = candidateY;
            nextVx[i] = vx;
            nextVy[i] = vy;
        }

        for (int i = 0; i < count; i++) {
            Agent agent = agents.get(i);
            agent.x = nextX[i];
            agent.y = nextY[i];
            agent.vx = nextVx[i];
            agent.vy = nextVy[i];
        }
        fortifications.removeIf(fortification -> !fortification.built
                && fortification.health <= 0);
        advanceFortificationConstruction(delta);
        tryStartInfection();
    }

    private void updateSoldierCombat(float delta) {
        for (Agent soldier : agents) {
            if (soldier.zombie || !soldier.soldier || soldier.eliminated) continue;
            soldier.shotCooldown = Math.max(0, soldier.shotCooldown - delta);
            soldier.shotTimer = Math.max(0, soldier.shotTimer - delta);
            Agent target = null;
            float nearestDistance = SOLDIER_RANGE * SOLDIER_RANGE;
            for (Agent candidate : agents) {
                if (!candidate.zombie || candidate.eliminated) continue;
                float dx = candidate.x - soldier.x;
                float dy = candidate.y - soldier.y;
                float distance = dx * dx + dy * dy;
                if (distance >= nearestDistance
                        || !hasLineOfSight(soldier.x, soldier.y, candidate.x, candidate.y)) continue;
                nearestDistance = distance;
                target = candidate;
            }
            if (target == null || soldier.shotCooldown > 0) continue;
            soldier.shotCooldown = SOLDIER_FIRE_INTERVAL;
            soldier.shotTimer = 0.16f;
            soldier.shotX = target.x;
            soldier.shotY = target.y;
            if (random.nextFloat() >= SOLDIER_HIT_CHANCE) continue;
            target.eliminated = true;
            if (target.attackTarget != null) {
                target.attackTarget.attacker = null;
                target.attackTarget = null;
            }
        }
        agents.removeIf(agent -> agent.eliminated);
    }

    private boolean hasFortificationCover(float fromX, float fromY, float toX, float toY) {
        for (Fortification fortification : fortifications) {
            if (fortification.built && segmentIntersection(fromX, fromY, toX, toY,
                    fortification.x1, fortification.y1, fortification.x2, fortification.y2) != null) {
                return true;
            }
        }
        return false;
    }

    private void advanceInfection(float delta) {
        for (Agent zombie : agents) {
            Agent human = zombie.attackTarget;
            if (human == null) continue;
            zombie.x = human.x;
            zombie.y = human.y;
            zombie.vx = 0;
            zombie.vy = 0;
            if (zombie.leapTimer > 0) {
                zombie.leapTimer = Math.max(0, zombie.leapTimer - delta);
                if (zombie.leapTimer == 0) zombie.conversionTimer = ZOMBIE_TRANSFORM_DURATION;
                return;
            }
            zombie.conversionTimer = Math.max(0, zombie.conversionTimer - delta);
            if (zombie.conversionTimer == 0) {
                human.zombie = true;
                human.soldier = false;
                human.wanderAngle = human.phase;
                human.transformedTimer = 0.8f;
                human.attacker = null;
                human.selected = false;
                human.hasDestination = false;
                human.route.clear();
                zombie.attackTarget = null;
                transformedCount++;
            }
            return;
        }
    }

    private void tryStartInfection() {
        for (Agent agent : agents) {
            if (agent.attackTarget != null) return;
        }
        Agent attacker = null;
        Agent target = null;
        float nearestDistance = 24 * 24;
        for (Agent zombie : agents) {
            if (!zombie.zombie) continue;
            for (Agent human : agents) {
                if (human.zombie || human.attacker != null) continue;
                float dx = human.x - zombie.x;
                float dy = human.y - zombie.y;
                float distance = dx * dx + dy * dy;
                if (distance < nearestDistance && hasLineOfSight(zombie.x, zombie.y, human.x, human.y)) {
                    nearestDistance = distance;
                    attacker = zombie;
                    target = human;
                }
            }
        }
        if (attacker != null) {
            attacker.attackTarget = target;
            attacker.leapTimer = ZOMBIE_LEAP_DURATION;
            target.attacker = attacker;
            target.hasDestination = false;
            target.route.clear();
            target.selected = false;
        }
    }

    private float[] obstacleAvoidance(float x, float y) {
        float steeringX = 0;
        float steeringY = 0;
        float padding = AGENT_RADIUS + 48;
        for (Building building : buildings) {
            Rectangle bounds = building.bounds;
            float left = bounds.x - padding;
            float right = bounds.x + bounds.width + padding;
            float bottom = bounds.y - padding;
            float top = bounds.y + bounds.height + padding;
            float nearestX = MathUtils.clamp(x, left, right);
            float nearestY = MathUtils.clamp(y, bottom, top);
            float dx = x - nearestX;
            float dy = y - nearestY;
            float distance = (float) Math.sqrt(dx * dx + dy * dy);
            if (distance >= 72) continue;
            if (distance < 0.001f) {
                float leftDistance = x - left;
                float rightDistance = right - x;
                float bottomDistance = y - bottom;
                float topDistance = top - y;
                distance = Math.min(Math.min(leftDistance, rightDistance), Math.min(bottomDistance, topDistance));
                if (distance == leftDistance) dx = -1;
                else if (distance == rightDistance) dx = 1;
                else if (distance == bottomDistance) dy = -1;
                else dy = 1;
            }
            float strength = (72 - distance) / 72 * 115;
            steeringX += dx / Math.max(1, (float) Math.sqrt(dx * dx + dy * dy)) * strength;
            steeringY += dy / Math.max(1, (float) Math.sqrt(dx * dx + dy * dy)) * strength;
        }
        for (Waterway waterway : waterways) {
            if (nearBridge(x, y, waterway)) continue;
            float segmentX = waterway.x2 - waterway.x1;
            float segmentY = waterway.y2 - waterway.y1;
            float segmentLengthSquared = segmentX * segmentX + segmentY * segmentY;
            float progress = MathUtils.clamp(((x - waterway.x1) * segmentX
                    + (y - waterway.y1) * segmentY) / segmentLengthSquared, 0, 1);
            float nearestX = waterway.x1 + segmentX * progress;
            float nearestY = waterway.y1 + segmentY * progress;
            float dx = x - nearestX;
            float dy = y - nearestY;
            float distance = (float) Math.sqrt(dx * dx + dy * dy);
            float threshold = WATER_WIDTH / 2 + padding + 72;
            if (distance >= threshold) continue;
            if (distance < 0.001f) {
                dx = -segmentY;
                dy = segmentX;
                distance = Math.max(1, (float) Math.sqrt(dx * dx + dy * dy));
            }
            float strength = (threshold - distance) / threshold * 115;
            steeringX += dx / distance * strength;
            steeringY += dy / distance * strength;
        }
        return new float[] {steeringX, steeringY};
    }

    private boolean hasLineOfSight(float fromX, float fromY, float toX, float toY) {
        if (hasFortificationCover(fromX, fromY, toX, toY)) return false;
        float dx = toX - fromX;
        float dy = toY - fromY;
        int samples = Math.max(1, (int) (Math.sqrt(dx * dx + dy * dy) / 18));
        for (int i = 1; i < samples; i++) {
            float progress = i / (float) samples;
            if (insideBuilding(fromX + dx * progress, fromY + dy * progress, 0)) return false;
        }
        return true;
    }

    private Fortification findBlockingFortification(float zombieX, float zombieY) {
        Fortification target = null;
        float nearestWallDistance = Float.MAX_VALUE;
        for (Agent human : agents) {
            if (human.zombie || human.eliminated || human.attacker != null) continue;
            float humanX = human.x - zombieX;
            float humanY = human.y - zombieY;
            if (humanX * humanX + humanY * humanY > 430 * 430) continue;
            if (!hasClearBuildingAndWaterLine(zombieX, zombieY, human.x, human.y)) continue;
            for (Fortification fortification : fortifications) {
                if (!fortification.built || segmentIntersection(zombieX, zombieY, human.x, human.y,
                        fortification.x1, fortification.y1, fortification.x2, fortification.y2) == null) {
                    continue;
                }
                float wallDistance = distanceSquaredToSegment(zombieX, zombieY,
                        fortification.x1, fortification.y1, fortification.x2, fortification.y2);
                if (wallDistance < nearestWallDistance) {
                    target = fortification;
                    nearestWallDistance = wallDistance;
                }
            }
        }
        return target;
    }

    private boolean hasClearBuildingAndWaterLine(float fromX, float fromY, float toX, float toY) {
        float dx = toX - fromX;
        float dy = toY - fromY;
        int samples = Math.max(1, (int) (Math.sqrt(dx * dx + dy * dy) / 18));
        for (int index = 1; index < samples; index++) {
            float progress = index / (float) samples;
            if (insideBuilding(fromX + dx * progress, fromY + dy * progress, 0)) return false;
        }
        return true;
    }

    private static float closestSegmentX(float x, float y, float x1, float y1, float x2, float y2) {
        float segmentX = x2 - x1;
        float segmentY = y2 - y1;
        float lengthSquared = segmentX * segmentX + segmentY * segmentY;
        float progress = MathUtils.clamp(((x - x1) * segmentX + (y - y1) * segmentY)
                / lengthSquared, 0, 1);
        return x1 + segmentX * progress;
    }

    private static float closestSegmentY(float x, float y, float x1, float y1, float x2, float y2) {
        float segmentX = x2 - x1;
        float segmentY = y2 - y1;
        float lengthSquared = segmentX * segmentX + segmentY * segmentY;
        float progress = MathUtils.clamp(((x - x1) * segmentX + (y - y1) * segmentY)
                / lengthSquared, 0, 1);
        return y1 + segmentY * progress;
    }

    private boolean insideBuilding(float x, float y, float padding) {
        for (Building building : buildings) {
            if (x >= building.bounds.x - padding && x <= building.bounds.x + building.bounds.width + padding
                    && y >= building.bounds.y - padding
                    && y <= building.bounds.y + building.bounds.height + padding) return true;
        }
        return insideWater(x, y, padding);
    }

    private boolean insideAgentObstacle(float x, float y, float padding, boolean zombie) {
        return insideBuilding(x, y, padding)
                || (zombie && insideFortification(x, y, padding));
    }

    private boolean insideFortification(float x, float y, float padding) {
        for (Fortification fortification : fortifications) {
            if (fortification.built && distanceSquaredToSegment(x, y,
                    fortification.x1, fortification.y1, fortification.x2, fortification.y2)
                    <= (FORTIFICATION_WIDTH / 2 + padding) * (FORTIFICATION_WIDTH / 2 + padding)) {
                return true;
            }
        }
        return false;
    }

    private boolean insideWater(float x, float y, float padding) {
        for (Road bridge : bridges) {
            float bridgeClearance = Math.max(0, bridge.width / 2 - padding);
            if (distanceSquaredToSegment(x, y, bridge.x1, bridge.y1, bridge.x2, bridge.y2)
                    <= bridgeClearance * bridgeClearance) return false;
        }
        float blockedDistance = WATER_WIDTH / 2 + padding;
        for (Waterway waterway : waterways) {
            if (distanceSquaredToSegment(x, y, waterway.x1, waterway.y1, waterway.x2, waterway.y2)
                    <= blockedDistance * blockedDistance) return true;
        }
        return false;
    }

    private boolean nearBridge(float x, float y, Waterway waterway) {
        for (Road bridge : bridges) {
            if (distanceSquaredToSegment(x, y, bridge.x1, bridge.y1, bridge.x2, bridge.y2)
                    < (WATER_WIDTH + 90) * (WATER_WIDTH + 90)
                    && segmentIntersection(bridge.x1, bridge.y1, bridge.x2, bridge.y2,
                            waterway.x1, waterway.y1, waterway.x2, waterway.y2) != null) {
                return true;
            }
        }
        return false;
    }

    private static float normalizeX(float x, float y) {
        float length = (float) Math.sqrt(x * x + y * y);
        return length > 0.001f ? x / length : 0;
    }

    private static float[] steeringToward(float x, float y, float vx, float vy,
            float targetX, float targetY, float maxSpeed, float arrivalRadius) {
        float dx = targetX - x;
        float dy = targetY - y;
        float distance = (float) Math.sqrt(dx * dx + dy * dy);
        float desiredSpeed = Math.min(maxSpeed,
                (float) Math.sqrt(220 * Math.max(0, distance - arrivalRadius)));
        float desiredVx = distance > 0.001f ? dx / distance * desiredSpeed : 0;
        float desiredVy = distance > 0.001f ? dy / distance * desiredSpeed : 0;
        float steeringX = (desiredVx - vx) * 2.4f;
        float steeringY = (desiredVy - vy) * 2.4f;
        float steeringLength = (float) Math.sqrt(steeringX * steeringX + steeringY * steeringY);
        if (steeringLength > 180) {
            steeringX = steeringX / steeringLength * 180;
            steeringY = steeringY / steeringLength * 180;
        }
        return new float[] {steeringX, steeringY};
    }

    private static float normalizeY(float x, float y) {
        float length = (float) Math.sqrt(x * x + y * y);
        return length > 0.001f ? y / length : 0;
    }

    private void drawCity() {
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(0.31f, 0.32f, 0.28f, 1f);
        shapes.rect(0, 0, CITY_WIDTH, CITY_HEIGHT);

        drawDistrictFeatures();
        for (Road road : roads) {
            shapes.setColor(0.43f, 0.42f, 0.37f, 1f);
            shapes.rectLine(road.x1, road.y1, road.x2, road.y2, road.width + 12);
        }
        for (Road road : roads) {
            shapes.setColor(0.18f, 0.20f, 0.20f, 1f);
            shapes.rectLine(road.x1, road.y1, road.x2, road.y2, road.width);
        }
        shapes.setColor(0.76f, 0.65f, 0.39f, 0.75f);
        for (Road road : roads) {
            if (road.width < 80) continue;
            float dx = road.x2 - road.x1;
            float dy = road.y2 - road.y1;
            float length = (float) Math.sqrt(dx * dx + dy * dy);
            int dashes = (int) (length / 110);
            for (int i = 0; i < dashes; i += 2) {
                float start = i / (float) dashes;
                float end = Math.min(1, (i + 1) / (float) dashes);
                shapes.rectLine(road.x1 + dx * start, road.y1 + dy * start,
                        road.x1 + dx * end, road.y1 + dy * end, 3);
            }
        }
        for (Waterway waterway : waterways) {
            shapes.setColor(0.47f, 0.48f, 0.43f, 1f);
            shapes.rectLine(waterway.x1, waterway.y1, waterway.x2, waterway.y2,
                    WATER_WIDTH + 22);
        }
        for (Waterway waterway : waterways) {
            shapes.setColor(0.19f, 0.43f, 0.54f, 1f);
            shapes.rectLine(waterway.x1, waterway.y1, waterway.x2, waterway.y2,
                    WATER_WIDTH);
            shapes.circle(waterway.x1, waterway.y1, WATER_WIDTH / 2);
        }
        drawBridges();

        for (Building building : buildings) {
            Rectangle bounds = building.bounds;
            shapes.setColor(0.12f, 0.14f, 0.13f, 0.55f);
            shapes.rect(bounds.x + 9, bounds.y - 9, bounds.width, bounds.height);
            if (selectedMap == 1) shapes.setColor(0.35f, 0.27f, 0.23f, 1f);
            else if (selectedMap == 2) shapes.setColor(0.32f, 0.34f, 0.34f, 1f);
            else shapes.setColor(0.35f, 0.33f, 0.29f, 1f);
            shapes.rect(bounds.x - 5, bounds.y - 5, bounds.width + 10, bounds.height + 10);
            shapes.setColor(building.roof);
            shapes.rect(bounds.x, bounds.y, bounds.width, bounds.height);
            drawBuildingDetails(bounds);
        }
        drawFortifications();
        shapes.end();
    }

    private void drawFortifications() {
        for (Fortification fortification : fortifications) {
            float dx = fortification.x2 - fortification.x1;
            float dy = fortification.y2 - fortification.y1;
            if (fortification.built) {
                float healthRatio = MathUtils.clamp(fortification.health / FORTIFICATION_MAX_HEALTH, 0, 1);
                shapes.setColor(0.18f, 0.16f, 0.12f, 1f);
                shapes.rectLine(fortification.x1, fortification.y1,
                        fortification.x2, fortification.y2, FORTIFICATION_WIDTH + 8);
                shapes.setColor(0.25f + healthRatio * 0.23f,
                        0.20f + healthRatio * 0.12f, 0.16f + healthRatio * 0.03f, 1f);
                shapes.rectLine(fortification.x1, fortification.y1,
                        fortification.x2, fortification.y2, FORTIFICATION_WIDTH);
                shapes.setColor(0.70f, 0.52f, 0.31f, 1f);
                shapes.rectLine(fortification.x1, fortification.y1,
                        fortification.x2, fortification.y2, 4);
                float length = (float) Math.sqrt(dx * dx + dy * dy);
                float postX = -dy / length * (FORTIFICATION_WIDTH / 2 + 2);
                float postY = dx / length * (FORTIFICATION_WIDTH / 2 + 2);
                shapes.setColor(0.30f, 0.22f, 0.15f, 1f);
                shapes.rectLine(fortification.x1 - postX, fortification.y1 - postY,
                        fortification.x1 + postX, fortification.y1 + postY, 3);
                shapes.rectLine(fortification.x2 - postX, fortification.y2 - postY,
                        fortification.x2 + postX, fortification.y2 + postY, 3);
                if (healthRatio < 1) {
                    shapes.setColor(0.12f, 0.10f, 0.08f, 1f);
                    float crackX = (fortification.x1 + fortification.x2) / 2;
                    float crackY = (fortification.y1 + fortification.y2) / 2;
                    shapes.line(crackX - postX * 0.65f, crackY - postY * 0.65f,
                            crackX + postX * 0.65f, crackY + postY * 0.65f);
                    if (healthRatio <= 0.5f) {
                        shapes.line(crackX - postX * 0.5f, crackY + postY * 0.5f,
                                crackX + postX * 0.5f, crackY - postY * 0.5f);
                    }
                }
            } else {
                shapes.setColor(0.28f, 0.60f, 0.66f, 0.55f);
                shapes.rectLine(fortification.x1, fortification.y1,
                        fortification.x2, fortification.y2, 4);
                float progress = MathUtils.clamp(
                        fortification.constructionProgress / FORTIFICATION_BUILD_TIME, 0, 1);
                shapes.setColor(0.89f, 0.76f, 0.40f, 1f);
                shapes.rectLine(fortification.x1, fortification.y1,
                        fortification.x1 + dx * progress, fortification.y1 + dy * progress, 6);
            }
        }
        if (fortificationDragging) {
            boolean blocked = insideBuilding(fortificationStartX, fortificationStartY, FORTIFICATION_WIDTH / 2)
                    || insideWaterway(fortificationStartX, fortificationStartY, FORTIFICATION_WIDTH / 2)
                    || insideBuilding(fortificationEndX, fortificationEndY, FORTIFICATION_WIDTH / 2)
                    || insideWaterway(fortificationEndX, fortificationEndY, FORTIFICATION_WIDTH / 2);
            shapes.setColor(blocked ? 0.94f : 0.95f, blocked ? 0.28f : 0.76f,
                    blocked ? 0.24f : 0.35f, 0.9f);
            shapes.rectLine(fortificationStartX, fortificationStartY,
                    fortificationEndX, fortificationEndY, 5);
            shapes.circle(fortificationStartX, fortificationStartY, 9);
            shapes.circle(fortificationEndX, fortificationEndY, 9);
        }
    }

    private void drawDistrictFeatures() {
        for (DistrictFeature feature : districtFeatures) {
            Rectangle bounds = feature.bounds;
            switch (feature.type) {
                case PARK:
                    shapes.setColor(selectedMap == 1 ? 0.25f : 0.29f,
                            selectedMap == 1 ? 0.39f : 0.40f, 0.28f, 1f);
                    shapes.rect(bounds.x, bounds.y, bounds.width, bounds.height);
                    shapes.setColor(0.56f, 0.50f, 0.39f, 1f);
                    shapes.rect(bounds.x + bounds.width * 0.46f, bounds.y + 12,
                            bounds.width * 0.08f, bounds.height - 24);
                    shapes.rect(bounds.x + 12, bounds.y + bounds.height * 0.48f,
                            bounds.width - 24, bounds.height * 0.07f);
                    shapes.setColor(0.17f, 0.28f, 0.20f, 1f);
                    for (int i = 0; i < 9; i++) {
                        float treeX = bounds.x + bounds.width * (0.08f + (i * 37 % 83) / 100f);
                        float treeY = bounds.y + bounds.height * (0.10f + (i * 53 % 79) / 100f);
                        shapes.circle(treeX, treeY, Math.min(bounds.width, bounds.height) * 0.035f);
                    }
                    break;
                case PLAZA:
                    shapes.setColor(selectedMap == 0 ? 0.61f : 0.54f, 0.52f, 0.42f, 1f);
                    shapes.rect(bounds.x, bounds.y, bounds.width, bounds.height);
                    shapes.setColor(0.42f, 0.57f, 0.60f, 1f);
                    shapes.circle(bounds.x + bounds.width / 2, bounds.y + bounds.height / 2,
                            Math.min(bounds.width, bounds.height) * 0.09f);
                    shapes.setColor(0.72f, 0.64f, 0.49f, 1f);
                    shapes.circle(bounds.x + bounds.width / 2, bounds.y + bounds.height / 2,
                            Math.min(bounds.width, bounds.height) * 0.12f);
                    break;
                case TEMPLE:
                    shapes.setColor(0.36f, 0.40f, 0.31f, 1f);
                    shapes.rect(bounds.x, bounds.y, bounds.width, bounds.height);
                    shapes.setColor(0.50f, 0.39f, 0.25f, 1f);
                    shapes.rect(bounds.x + bounds.width * 0.20f, bounds.y + bounds.height * 0.22f,
                            bounds.width * 0.60f, bounds.height * 0.55f);
                    shapes.setColor(0.63f, 0.29f, 0.20f, 1f);
                    shapes.rect(bounds.x + bounds.width * 0.14f, bounds.y + bounds.height * 0.70f,
                            bounds.width * 0.72f, bounds.height * 0.12f);
                    shapes.setColor(0.82f, 0.64f, 0.32f, 1f);
                    shapes.rect(bounds.x + bounds.width * 0.32f, bounds.y + bounds.height * 0.40f,
                            bounds.width * 0.36f, bounds.height * 0.05f);
                    break;
                case INDUSTRIAL_YARD:
                    shapes.setColor(0.38f, 0.39f, 0.36f, 1f);
                    shapes.rect(bounds.x, bounds.y, bounds.width, bounds.height);
                    shapes.setColor(0.66f, 0.47f, 0.27f, 1f);
                    for (int i = 0; i < 5; i++) {
                        float lineX = bounds.x + bounds.width * (0.12f + i * 0.17f);
                        shapes.rect(lineX, bounds.y + bounds.height * 0.18f, 5, bounds.height * 0.64f);
                    }
                    break;
                default:
                    throw new IllegalStateException("Type de quartier inconnu : " + feature.type);
            }
        }
    }

    private void drawBridges() {
        for (Road bridge : bridges) {
            shapes.setColor(0.47f, 0.40f, 0.31f, 1f);
            shapes.rectLine(bridge.x1, bridge.y1, bridge.x2, bridge.y2, bridge.width + 18);
            shapes.setColor(selectedMap == 1 ? 0.43f : 0.27f,
                    selectedMap == 1 ? 0.27f : 0.29f,
                    selectedMap == 1 ? 0.20f : 0.29f, 1f);
            shapes.rectLine(bridge.x1, bridge.y1, bridge.x2, bridge.y2, bridge.width);
            float dx = bridge.x2 - bridge.x1;
            float dy = bridge.y2 - bridge.y1;
            float length = (float) Math.sqrt(dx * dx + dy * dy);
            float normalX = -dy / length * bridge.width * 0.43f;
            float normalY = dx / length * bridge.width * 0.43f;
            shapes.setColor(0.72f, 0.65f, 0.49f, 1f);
            shapes.rectLine(bridge.x1 + normalX, bridge.y1 + normalY,
                    bridge.x2 + normalX, bridge.y2 + normalY, 5);
            shapes.rectLine(bridge.x1 - normalX, bridge.y1 - normalY,
                    bridge.x2 - normalX, bridge.y2 - normalY, 5);
        }
    }

    private void drawBuildingDetails(Rectangle bounds) {
        if (selectedMap == 1) {
            shapes.setColor(0.77f, 0.55f, 0.31f, 0.82f);
            shapes.rect(bounds.x + bounds.width * 0.15f, bounds.y + bounds.height * 0.18f,
                    bounds.width * 0.70f, 3);
            shapes.rect(bounds.x + bounds.width * 0.15f, bounds.y + bounds.height * 0.78f,
                    bounds.width * 0.70f, 3);
            shapes.setColor(0.28f, 0.31f, 0.31f, 1f);
            shapes.rect(bounds.x + bounds.width * 0.38f, bounds.y + bounds.height * 0.38f,
                    bounds.width * 0.24f, bounds.height * 0.24f);
        } else if (selectedMap == 2) {
            shapes.setColor(0.70f, 0.66f, 0.56f, 0.78f);
            float unit = Math.min(bounds.width, bounds.height) * 0.12f;
            shapes.rect(bounds.x + bounds.width * 0.22f, bounds.y + bounds.height * 0.22f, unit, unit);
            shapes.rect(bounds.x + bounds.width * 0.65f, bounds.y + bounds.height * 0.22f, unit, unit);
            shapes.rect(bounds.x + bounds.width * 0.22f, bounds.y + bounds.height * 0.65f, unit, unit);
            shapes.rect(bounds.x + bounds.width * 0.65f, bounds.y + bounds.height * 0.65f, unit, unit);
        } else {
            shapes.setColor(0.67f, 0.60f, 0.47f, 0.65f);
            shapes.rect(bounds.x + 7, bounds.y + bounds.height - 7, bounds.width - 14, 3);
            shapes.rect(bounds.x + 7, bounds.y + 6, bounds.width - 14, 2);
            shapes.setColor(0.32f, 0.35f, 0.34f, 1f);
            shapes.rect(bounds.x + bounds.width * 0.43f, bounds.y + bounds.height * 0.43f,
                    bounds.width * 0.14f, bounds.height * 0.14f);
        }
    }

    private void drawAgents() {
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        for (Agent agent : agents) {
            shapes.setColor(0.04f, 0.06f, 0.05f, 0.55f);
            shapes.circle(agent.x + 2, agent.y - 2, AGENT_RADIUS + 1);
            float jumpHeight = agent.leapTimer > 0
                    ? MathUtils.sin((1f - agent.leapTimer / ZOMBIE_LEAP_DURATION) * MathUtils.PI) * 17 : 0;
            if (agent.zombie) {
                shapes.setColor(0.24f, 0.92f, 0.31f, 1f);
                shapes.circle(agent.x, agent.y + jumpHeight, AGENT_RADIUS);
                shapes.setColor(agent.transformedTimer > 0 ? 0.96f : 0.10f,
                        agent.transformedTimer > 0 ? 0.84f : 0.42f,
                        agent.transformedTimer > 0 ? 0.34f : 0.17f, 1f);
                shapes.circle(agent.x, agent.y + jumpHeight, 2.3f);
                if (agent.leapTimer > 0) {
                    shapes.setColor(0.72f, 0.95f, 0.48f, 0.65f);
                    shapes.circle(agent.x, agent.y, AGENT_RADIUS + 3);
                }
            } else {
                if (agent.soldier) {
                    shapes.setColor(0.19f, 0.36f, 0.43f, 1f);
                    shapes.circle(agent.x, agent.y, AGENT_RADIUS);
                    shapes.setColor(0.75f, 0.70f, 0.43f, 1f);
                    shapes.circle(agent.x, agent.y + 3, 3.5f);
                    shapes.rect(agent.x - 4.5f, agent.y + 4, 9, 2.5f);
                } else {
                    shapes.setColor(agent.attacker != null ? 1f : 0.96f,
                            agent.attacker != null ? 0.73f : 0.97f,
                            agent.attacker != null ? 0.31f : 0.91f, 1f);
                    shapes.circle(agent.x, agent.y, agent.attacker != null ? AGENT_RADIUS : AGENT_RADIUS - 1);
                }
            }
        }
        shapes.end();

        shapes.begin(ShapeRenderer.ShapeType.Line);
        for (Agent agent : agents) {
            if (agent.soldier && agent.shotTimer > 0) {
                shapes.setColor(1f, 0.84f, 0.36f, 0.92f);
                shapes.line(agent.x, agent.y, agent.shotX, agent.shotY);
            }
            if (agent.selected) {
                shapes.setColor(0.28f, 0.80f, 1f, 1f);
                shapes.circle(agent.x, agent.y, AGENT_RADIUS + 5);
            } else if (agent.attacker != null) {
                float progress = agent.attacker.leapTimer > 0
                        ? 0.12f : 1f - agent.attacker.conversionTimer / ZOMBIE_TRANSFORM_DURATION;
                shapes.setColor(1f, 0.73f, 0.28f, 1f);
                shapes.arc(agent.x, agent.y, AGENT_RADIUS + 5, 90, Math.max(20, progress * 360));
            }
            if (agent.selected && agent.hasDestination) {
                shapes.setColor(0.28f, 0.80f, 1f, 0.75f);
                Vector2 previous = new Vector2(agent.x, agent.y);
                for (Vector2 waypoint : agent.route) {
                    shapes.line(previous, waypoint);
                    previous = waypoint;
                }
                shapes.line(previous.x, previous.y, agent.destinationX, agent.destinationY);
                shapes.circle(agent.destinationX, agent.destinationY, 9);
            }
        }
        shapes.end();
    }

    private void drawInterface() {
        Gdx.gl.glViewport(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        batch.setProjectionMatrix(uiCamera.combined);
        shapes.setProjectionMatrix(uiCamera.combined);
        int zombies = 0;
        int civilians = 0;
        int soldiers = 0;
        int selected = 0;
        for (Agent agent : agents) {
            if (agent.zombie) zombies++;
            else if (agent.soldier) soldiers++;
            else civilians++;
            if (agent.selected) selected++;
        }

        shapes.begin(ShapeRenderer.ShapeType.Filled);
        float height = Gdx.graphics.getHeight();
        shapes.setColor(0.025f, 0.035f, 0.035f, 0.97f);
        shapes.rect(0, height - HUD_HEIGHT, Gdx.graphics.getWidth(), HUD_HEIGHT);
        shapes.setColor(0.29f, 0.82f, 0.34f, 1f);
        shapes.circle(28, height - 47, 5);
        shapes.setColor(0.95f, 0.96f, 0.92f, 1f);
        shapes.circle(28, height - 70, 5);
        shapes.setColor(0.32f, 0.37f, 0.35f, 1f);
        shapes.rect(18, height - HUD_HEIGHT + 1, Gdx.graphics.getWidth() - 36, 1);
        shapes.end();

        batch.begin();
        Fonts.get().getData().setScale(1.1f);
        Fonts.get().setColor(0.98f, 0.80f, 0.46f, 1f);
        Fonts.get().draw(batch, "SURVIE EN VILLE", 46, height - 34);
        Fonts.get().getData().setScale(1f);
        Fonts.get().setColor(0.47f, 0.96f, 0.51f, 1f);
        Fonts.get().draw(batch, "Zombies : " + zombies, 46, height - 52);
        Fonts.get().setColor(Color.WHITE);
        Fonts.get().draw(batch, "Civils : " + civilians, 46, height - 75);
        Fonts.get().setColor(0.46f, 0.76f, 1f, 1f);
        Fonts.get().draw(batch, "Soldats : " + soldiers, 150, height - 75);
        Fonts.get().setColor(0.96f, 0.57f, 0.37f, 1f);
        Fonts.get().draw(batch, "Transformes : " + transformedCount, 255, height - 75);
        Fonts.get().setColor(0.38f, 0.82f, 1f, 1f);
        Fonts.get().draw(batch, "Selection : " + selected, 405, height - 75);
        Fonts.get().setColor(0.82f, 0.84f, 0.80f, 1f);
        Fonts.get().draw(batch, "Carte : " + CITY_NAMES[selectedMap]
                + " | Depart : " + (zombiesTogether ? "groupe" : "disperse"),
                500, height - 52);
        Fonts.get().draw(batch, "Selection : glisser gauche    Deplacement : icone puis clic droit    "
                + "Fortification : icone puis clic droit-glisser", 46, height - 108);
        Fonts.get().setColor(0.73f, 0.80f, 0.77f, 1f);
        Fonts.get().draw(batch, constructionStatus.isEmpty()
                ? "Camera : ZQSD / bouton milieu    Zoom : molette / +/-    Echap : menu"
                : constructionStatus, 46, height - 132);
        Fonts.get().setColor(Color.WHITE);
        batch.end();

        float slotSize = 36;
        float slotGap = 8;
        float slotsWidth = 3 * slotSize + 2 * slotGap;
        float slotsX = Gdx.graphics.getWidth() - slotsWidth - 24;
        float hudBottom = height - HUD_HEIGHT;
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        for (int i = 0; i < 3; i++) {
            boolean active = i == 0 && moveMode || i == 1 && fortificationMode;
            if (!active) continue;
            shapes.setColor(0.20f, 0.43f, 0.34f, 1f);
            shapes.rect(slotsX + i * (slotSize + slotGap), hudBottom + 8, slotSize, slotSize);
        }
        shapes.end();
        shapes.begin(ShapeRenderer.ShapeType.Line);
        for (int i = 0; i < 3; i++) {
            shapes.setColor(i == 0 && moveMode || i == 1 && fortificationMode
                    ? 0.65f : 0.40f, i == 0 && moveMode || i == 1 && fortificationMode
                            ? 0.94f : 0.67f, i == 0 && moveMode || i == 1 && fortificationMode
                                    ? 0.60f : 0.70f, 0.95f);
            shapes.rect(slotsX + i * (slotSize + slotGap), hudBottom + 8, slotSize, slotSize);
        }
        shapes.end();
        drawActionIcons(slotsX, hudBottom + 8, slotSize, slotGap);
        batch.begin();
        Fonts.get().setColor(0.55f, 0.74f, 0.75f, 1f);
        Fonts.get().draw(batch, "DEPL", slotsX + 3, hudBottom + 59);
        Fonts.get().draw(batch, "MUR", slotsX + slotSize + slotGap + 7, hudBottom + 59);
        Fonts.get().draw(batch, "SOLD", slotsX + 2 * (slotSize + slotGap) + 3, hudBottom + 59);
        batch.end();

        if (selecting) {
            float left = Math.min(selectionStartX, selectionEndX);
            float top = Math.max(HUD_HEIGHT, Math.min(selectionStartY, selectionEndY));
            float bottom = Math.min(Gdx.graphics.getHeight(),
                    Math.max(selectionStartY, selectionEndY));
            float boxY = Gdx.graphics.getHeight() - bottom;
            float boxWidth = Math.abs(selectionEndX - selectionStartX);
            float boxHeight = bottom - top;
            shapes.begin(ShapeRenderer.ShapeType.Filled);
            shapes.setColor(0.28f, 0.80f, 1f, 0.13f);
            shapes.rect(left, boxY, boxWidth, boxHeight);
            shapes.end();
            shapes.begin(ShapeRenderer.ShapeType.Line);
            shapes.setColor(0.38f, 0.86f, 1f, 0.95f);
            shapes.rect(left, boxY, boxWidth, boxHeight);
            shapes.end();
        }
    }

    private void drawActionIcons(float x, float y, float size, float gap) {
        shapes.begin(ShapeRenderer.ShapeType.Line);
        shapes.setColor(0.84f, 0.91f, 0.86f, 1f);
        float centerX = x + size / 2;
        float centerY = y + size / 2;
        shapes.rectLine(centerX - 9, centerY, centerX + 9, centerY, 3);
        shapes.rectLine(centerX, centerY - 9, centerX, centerY + 9, 3);
        shapes.line(centerX + 9, centerY, centerX + 4, centerY + 4);
        shapes.line(centerX + 9, centerY, centerX + 4, centerY - 4);
        shapes.line(centerX - 9, centerY, centerX - 4, centerY + 4);
        shapes.line(centerX - 9, centerY, centerX - 4, centerY - 4);
        shapes.line(centerX, centerY + 9, centerX + 4, centerY + 4);
        shapes.line(centerX, centerY + 9, centerX - 4, centerY + 4);
        shapes.line(centerX, centerY - 9, centerX + 4, centerY - 4);
        shapes.line(centerX, centerY - 9, centerX - 4, centerY - 4);

        float wallX = x + size + gap;
        shapes.rectLine(wallX + 6, centerY - 8, wallX + 30, centerY - 8, 3);
        shapes.rectLine(wallX + 8, centerY - 5, wallX + 8, centerY + 9, 3);
        shapes.rectLine(wallX + 20, centerY - 5, wallX + 20, centerY + 9, 3);
        shapes.rectLine(wallX + 28, centerY - 5, wallX + 28, centerY + 9, 3);
        shapes.rectLine(wallX + 8, centerY + 9, wallX + 14, centerY + 9, 3);
        shapes.rectLine(wallX + 20, centerY + 9, wallX + 25, centerY + 9, 3);

        float soldierX = x + 2 * (size + gap);
        shapes.circle(soldierX + 18, centerY + 4, 5);
        shapes.line(soldierX + 11, centerY + 10, soldierX + 25, centerY + 10);
        shapes.rectLine(soldierX + 11, centerY + 3, soldierX + 25, centerY - 7, 4);
        shapes.rectLine(soldierX + 21, centerY - 3, soldierX + 31, centerY - 3, 3);
        shapes.end();
    }

    private void zoomAtCenter(float factor) {
        zoom = MathUtils.clamp(zoom * factor, 0.08f, 1f);
        updateCamera(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
    }

    private void moveCameraWithKeys(float delta) {
        float moveX = (Gdx.input.isKeyPressed(Input.Keys.D) ? 1 : 0)
                - (Gdx.input.isKeyPressed(Input.Keys.Q) || Gdx.input.isKeyPressed(Input.Keys.A) ? 1 : 0);
        float moveY = (Gdx.input.isKeyPressed(Input.Keys.Z) || Gdx.input.isKeyPressed(Input.Keys.W) ? 1 : 0)
                - (Gdx.input.isKeyPressed(Input.Keys.S) ? 1 : 0);
        if (moveX == 0 && moveY == 0) return;

        float length = (float) Math.sqrt(moveX * moveX + moveY * moveY);
        float speed = 700 * camera.zoom * delta / length;
        camera.position.x += moveX * speed;
        camera.position.y += moveY * speed;
        clampCamera();
    }

    private void updateCamera(int width, int height) {
        if (width == 0 || height == 0) return;
        float centerX = cameraInitialized ? camera.position.x : CITY_WIDTH / 2f;
        float centerY = cameraInitialized ? camera.position.y : CITY_HEIGHT / 2f;
        float viewHeight = Math.max(1, height - HUD_HEIGHT);
        fitZoom = Math.max(CITY_WIDTH / width, CITY_HEIGHT / viewHeight);
        camera.setToOrtho(false, width, viewHeight);
        camera.zoom = fitZoom * zoom;
        camera.position.set(centerX, centerY, 0);
        cameraInitialized = true;
        uiCamera.setToOrtho(false, width, height);
        clampCamera();
    }

    private void clampCamera() {
        float halfWidth = camera.viewportWidth * camera.zoom / 2f;
        float halfHeight = camera.viewportHeight * camera.zoom / 2f;
        float centerX = CITY_WIDTH / 2f;
        float centerY = CITY_HEIGHT / 2f;
        camera.position.x = halfWidth * 2 >= CITY_WIDTH
                ? centerX : MathUtils.clamp(camera.position.x, halfWidth, CITY_WIDTH - halfWidth);
        camera.position.y = halfHeight * 2 >= CITY_HEIGHT
                ? centerY : MathUtils.clamp(camera.position.y, halfHeight, CITY_HEIGHT - halfHeight);
    }

    @Override
    public void resize(int width, int height) {
        updateCamera(width, height);
    }

    @Override
    public void hide() {
        cameraDragging = false;
        selecting = false;
        Gdx.gl.glViewport(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        audio.stopApocalypse();
    }

    @Override
    public void dispose() {
        batch.dispose();
        shapes.dispose();
    }
}

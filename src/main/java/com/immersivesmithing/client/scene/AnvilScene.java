package com.immersivesmithing.client.scene;

import com.immersivesmithing.station.AnvilStation;
import com.pockyl.diegesis.api.client.DiegesisClient;
import com.pockyl.diegesis.api.scene.Box;
import com.pockyl.diegesis.api.scene.CameraRig;
import com.pockyl.diegesis.api.scene.GainOptions;
import com.pockyl.diegesis.api.scene.InterfaceOptions;
import com.pockyl.diegesis.api.scene.NodeDefinition;
import com.pockyl.diegesis.api.scene.SceneDefinition;
import org.joml.Vector3f;

/**
 * Сцена наковальни. Координаты — пиксели блока (16 = блок), фронт наковальни (сторона игрока) — −Z,
 * сцена поворачивается вместе с FACING так же, как наша локальная сетка, поэтому пиксели сцены
 * пересчитываются в воксели через AnvilGeometry: воксель — полпикселя, сетка — квадрат 4..12 по X и Z.
 */
public final class AnvilScene {
    /** Узел-зона ударов над рабочей поверхностью (получает Stroke-события мыши). */
    public static final String NODE_WORK = "work";
    /** Узел без вида: на нём рисуется кодом подсветка вокселя и молот. */
    public static final String NODE_FX = "fx";

    private AnvilScene() {}

    public static void register() {
        SceneDefinition scene = SceneDefinition.builder()
                // камера спереди и сверху, близко: сетка занимает 8×8 пикселей в центре рабочей поверхности
                .camera(CameraRig.of(new Vector3f(8, 21.5F, 4.6F), new Vector3f(8, 12, 8.2F)).withNeighbors(com.pockyl.diegesis.api.scene.CameraNeighbors.NONE))
                .workPlane(18)
                .gains(GainOptions.OFF)
                .putAway(false)
                .ui(InterfaceOptions.DEFAULT.toBuilder()
                        .hidePlayer(true) // камера стоит над наковальней — тело игрока в кадре не нужно
                        .hoverOutline(false, 0xFFFFFFFF)
                        .shadows(false, 0)
                        .build())
                .node(NodeDefinition.builder(NODE_WORK)
                        .at(8, 12, 8)
                        .collider(new Box(new Vector3f(-8, -0.5F, -8), new Vector3f(8, 8, 8)))
                        .strokes()
                        .build())
                .node(NodeDefinition.builder(NODE_FX)
                        .at(0, 0, 0)
                        .notPickable()
                        .build())
                .build();

        DiegesisClient.registerScene(AnvilStation.ID, scene);
        DiegesisClient.registerBehavior(AnvilStation.ID, AnvilStationBehavior::new);
    }
}

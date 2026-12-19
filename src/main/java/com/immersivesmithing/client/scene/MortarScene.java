package com.immersivesmithing.client.scene;

import com.immersivesmithing.station.MortarStation;
import com.pockyl.diegesis.api.client.DiegesisClient;
import com.pockyl.diegesis.api.scene.Box;
import com.pockyl.diegesis.api.scene.CameraRig;
import com.pockyl.diegesis.api.scene.GainOptions;
import com.pockyl.diegesis.api.scene.InterfaceOptions;
import com.pockyl.diegesis.api.scene.NodeDefinition;
import com.pockyl.diegesis.api.scene.SceneDefinition;
import org.joml.Vector3f;

/**
 * Сцена ступки. Координаты — пиксели блока, фронт (сторона игрока) — −Z. Чаша — X/Z 2..14, верх Y 8,
 * дно внутри — Y 2. Камера спереди-сверху: видно и дно чаши, и пестик во весь ход.
 */
public final class MortarScene {
    public static final String NODE_MORTAR = "mortar";

    private MortarScene() {}

    public static void register() {
        SceneDefinition scene = SceneDefinition.builder()
                .camera(CameraRig.of(new Vector3f(8, 23, -7), new Vector3f(8, 6, 8)).withNeighbors(com.pockyl.diegesis.api.scene.CameraNeighbors.NONE))
                .workPlane(8)
                .gains(GainOptions.OFF)
                .putAway(false)
                .ui(InterfaceOptions.DEFAULT.toBuilder()
                        .hidePlayer(true)
                        .hoverOutline(false, 0xFFFFFFFF)
                        .shadows(false, 0)
                        .build())
                .node(NodeDefinition.builder(NODE_MORTAR)
                        .at(8, 4, 8)
                        .collider(new Box(new Vector3f(-6, -4, -6), new Vector3f(6, 4, 6)))
                        .notPickable()
                        .build())
                .build();
        DiegesisClient.registerScene(MortarStation.ID, scene);
        DiegesisClient.registerBehavior(MortarStation.ID, MortarStationBehavior::new);
    }
}

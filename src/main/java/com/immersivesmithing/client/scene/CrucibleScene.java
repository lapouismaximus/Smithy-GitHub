package com.immersivesmithing.client.scene;

import com.immersivesmithing.station.CrucibleStation;
import com.pockyl.diegesis.api.client.DiegesisClient;
import com.pockyl.diegesis.api.scene.Box;
import com.pockyl.diegesis.api.scene.CameraRig;
import com.pockyl.diegesis.api.scene.GainOptions;
import com.pockyl.diegesis.api.scene.InterfaceOptions;
import com.pockyl.diegesis.api.scene.NodeDefinition;
import com.pockyl.diegesis.api.scene.SceneDefinition;
import org.joml.Vector3f;

/** Сцена тигля: камера спереди-сверху, видно дно тигля (Y 1) и стенки до Y 8. */
public final class CrucibleScene {
    private CrucibleScene() {}

    public static void register() {
        SceneDefinition scene = SceneDefinition.builder()
                .camera(CameraRig.of(new Vector3f(8, 19, -4), new Vector3f(8, 3, 8)).withNeighbors(com.pockyl.diegesis.api.scene.CameraNeighbors.NONE))
                .workPlane(6)
                .gains(GainOptions.OFF)
                .putAway(false)
                .ui(InterfaceOptions.DEFAULT.toBuilder()
                        .hidePlayer(true)
                        .hoverOutline(false, 0xFFFFFFFF)
                        .shadows(false, 0)
                        .build())
                .node(NodeDefinition.builder("crucible")
                        .at(8, 4, 8)
                        .collider(new Box(new Vector3f(-4.5F, -4, -4.5F), new Vector3f(4.5F, 4, 4.5F)))
                        .notPickable()
                        .build())
                .build();
        DiegesisClient.registerScene(CrucibleStation.ID, scene);
        DiegesisClient.registerBehavior(CrucibleStation.ID, CrucibleStationBehavior::new);
    }
}

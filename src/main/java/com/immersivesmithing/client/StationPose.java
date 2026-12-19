package com.immersivesmithing.client;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.network.StationPosePacket;
import com.immersivesmithing.network.StationPosePacket.Client.State;
import com.immersivesmithing.registry.ModItems;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import org.joml.Vector3f;

/**
 * Как другие игроки видят кузнеца, который работает в сцене станции (позы приходят {@link StationPosePacket}):
 * <ul>
 *   <li>ступка — рабочая рука держит пестик за верх и ходит за ним вверх-вниз;</li>
 *   <li>наковальня — рабочая рука с молотом: между ударами занесена, удар — вниз к металлу (как в сцене: 0,1 с),
 *       отскок, снова замах; вторая рука держит клещами край заготовки (клещей в руке нет — рисуем их сами).</li>
 * </ul>
 * Руки целятся в мировые точки станции, так что поза верна, куда бы игрок ни стоял к ней лицом.
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID, value = Dist.CLIENT)
public final class StationPose {
    private StationPose() {}

    /** Фазы удара, сек — как в сцене наковальни (AnvilStationBehavior). */
    private static final float SWING_DOWN = 0.1F, BOUNCE = 0.14F, SWING_UP = 0.24F;
    /** Сколько держать замах после удара и за сколько опустить молот в «готовность», сек. */
    private static final float HOLD = 1.2F, RELAX = 0.4F;
    /** Наклон руки с молотом относительно направления на точку удара, рад (минус — выше). */
    private static final float READY = -0.9F, WINDUP = -1.9F, IMPACT = 0.1F, BOUNCE_UP = 0.45F;
    /**
     * Насколько предмет в кулаке смотрит вперёд от оси руки, рад: молот/клещи держат как обычный предмет в руке,
     * и боёк (губки) уходит от линии руки вперёд-вверх. Без поправки рука целит в металл кулаком, а молот бьёт
     * над ним. Значения меряются по модели (handheld: 0, −90, 55); подстраиваются отладочной командой
     * {@link DebugPoseCommand} — потому не final.
     */
    static float hammerHead = 0.78F, tongsJaws = 0.86F;
    /** Губки клещей — самую малость выше точки захвата. */
    private static final float TONGS_RAISE = -0.05F;

    static void poseArm(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        ModelPart part = arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
        State s = StationPosePacket.Client.get(entity.getId());
        if (s == null) { // поза уже снята — как обычный предмет в руке
            part.xRot = part.xRot * 0.5F - (float) Math.PI / 10;
            part.yRot = 0;
            return;
        }
        long now = System.currentTimeMillis();
        s.smooth(now);
        float pt = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        boolean main = arm == entity.getMainArm();
        Vector3f target;
        float extra;
        if (s.kind == StationPosePacket.MORTAR) {
            target = pestleTop(s.pos, s.shownLift);
            extra = 0;
        } else if (main) {
            target = s.shownA;
            extra = hammerHead + hammer(s, now); // целим бойком, а не кулаком
        } else {
            target = s.shownB;
            extra = tongsJaws + TONGS_RAISE;     // губками на кончик заготовки
        }
        float[] aim = aim(entity, arm, target, pt);
        part.xRot = aim[0] + extra;
        part.yRot = Mth.clamp(aim[1], -1.3F, 1.3F);
        part.zRot = 0;
    }

    /** Верх пестика в ступке pos: он стоит посередине, от дна (2 пикселя) поднимается на 7, сам 11 в высоту. */
    public static Vector3f pestleTop(BlockPos pos, float lift) {
        return new Vector3f(pos.getX() + 0.5F, pos.getY() + (2 + 11 + lift * 7) / 16.0F, pos.getZ() + 0.5F);
    }

    /** {наклон, поворот} руки (рад), чтобы она смотрела из плеча на точку target (мир). */
    private static float[] aim(LivingEntity e, HumanoidArm arm, Vector3f target, float pt) {
        Vec3 p = e.getPosition(pt);
        float bodyDeg = Mth.rotLerp(pt, e.yBodyRotO, e.yBodyRot);
        float body = bodyDeg * Mth.DEG_TO_RAD;
        double side = (arm == HumanoidArm.RIGHT ? 1 : -1) * 0.31;
        // вправо от взгляда при повороте тела body
        double sx = p.x - Math.cos(body) * side, sz = p.z - Math.sin(body) * side;
        double sy = p.y + (e.isCrouching() ? 1.05 : 1.3);
        double vx = target.x - sx, vy = target.y - sy, vz = target.z - sz;
        double horiz = Math.sqrt(vx * vx + vz * vz);
        float yaw = (float) (Mth.atan2(vz, vx) * Mth.RAD_TO_DEG) - 90;
        float rel = Mth.wrapDegrees(yaw - bodyDeg) * Mth.DEG_TO_RAD;
        float down = (float) Mth.atan2(-vy, horiz);
        return new float[]{-Mth.HALF_PI + down, rel};
    }

    /** Наклон руки с молотом от времени последних ударов. */
    private static float hammer(State s, long now) {
        if (s.strikeAt < 0) return READY;
        float t = (now - s.strikeAt) / 1000.0F;
        if (t < SWING_DOWN) {
            float from = s.prevStrikeAt < 0 ? READY : after((s.strikeAt - s.prevStrikeAt) / 1000.0F);
            float k = t / SWING_DOWN;
            return Mth.lerp(k * k, from, IMPACT); // ускоряется к удару
        }
        if (t < SWING_DOWN + BOUNCE) {
            // отскок: молот подпрыгивает от металла и снова касается его
            float kb = (t - SWING_DOWN) / BOUNCE;
            return IMPACT - BOUNCE_UP * Mth.sin(kb * Mth.PI);
        }
        return after(t);
    }

    /** После отскока: снова замах, держим его, потом молот опускается в «готовность». */
    private static float after(float t) {
        float up = SWING_DOWN + BOUNCE;
        if (t < up) return IMPACT;
        if (t < up + SWING_UP) {
            float k = (t - up) / SWING_UP;
            k = 1.0F - (1.0F - k) * (1.0F - k);
            return Mth.lerp(k, IMPACT, WINDUP);
        }
        float held = t - up - SWING_UP;
        if (held < HOLD) return WINDUP;
        if (held < HOLD + RELAX) return Mth.lerp((held - HOLD) / RELAX, WINDUP, READY);
        return READY;
    }

    /** Позы рук уже выбраны по предметам — станции переопределяют их до setupAnim. */
    @SubscribeEvent
    public static void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        Player player = event.getEntity();
        State s = StationPosePacket.Client.get(player.getId());
        if (s == null || player.isUsingItem()) return;
        PlayerModel<AbstractClientPlayer> model = event.getRenderer().getModel();
        HumanoidModel.ArmPose pose = StationArmPose.ARM_POSE.getValue();
        boolean right = player.getMainArm() == HumanoidArm.RIGHT;
        if (right) model.rightArmPose = pose;
        else model.leftArmPose = pose;
        if (s.kind == StationPosePacket.ANVIL) {
            if (right) model.leftArmPose = pose;
            else model.rightArmPose = pose;
        }
    }

    private static final Vector3f ZERO = new Vector3f();

    /** Своя поза за станцией — серверу (тот разошлёт тем, кто нас видит); частоту ограничивает пакет. */
    public static void send(byte kind, BlockPos pos, float lift, Vector3f a, Vector3f b, boolean strike) {
        // отладка: показать эту позу и на себе — в окошке «я сбоку» поверх сцены
        if (DebugPoseCommand.selfView() && Minecraft.getInstance().player != null) {
            StationPosePacket.Client.apply(Minecraft.getInstance().player.getId(), kind, pos, lift, a, b, strike);
        }
        if (Minecraft.getInstance().getConnection() == null) return;
        StationPosePacket p = StationPosePacket.Client.outgoing(kind, pos, lift, a, b, strike);
        if (p != null) net.neoforged.neoforge.network.PacketDistributor.sendToServer(p);
    }

    /** Сцену закрыли — поза снята. */
    public static void sendNone(BlockPos pos) {
        send(StationPosePacket.NONE, pos, 0, ZERO, ZERO, false);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        StationPosePacket.Client.clear();
    }

    @SubscribeEvent
    public static void addLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : event.getSkins()) {
            EntityRenderer<? extends Player> renderer = event.getSkin(skin);
            if (renderer instanceof PlayerRenderer pr) pr.addLayer(new TongsLayer(pr));
        }
    }

    /** Клещи во второй руке кузнеца у наковальни (если она пуста): держат край заготовки. */
    private static final class TongsLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        private ItemStack tongs = ItemStack.EMPTY;

        TongsLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                           float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                           float netHeadYaw, float headPitch) {
            State s = StationPosePacket.Client.get(player.getId());
            if (s == null || s.kind != StationPosePacket.ANVIL || !player.getOffhandItem().isEmpty()) return;
            if (tongs.isEmpty()) tongs = new ItemStack(ModItems.SMITHING_TONGS.get());
            HumanoidArm arm = player.getMainArm().getOpposite();
            boolean left = arm == HumanoidArm.LEFT;
            // как ванильный слой «предмет в руке»
            pose.pushPose();
            getParentModel().translateToHand(arm, pose);
            pose.mulPose(Axis.XP.rotationDegrees(-90.0F));
            pose.mulPose(Axis.YP.rotationDegrees(180.0F));
            pose.translate((left ? -1 : 1) / 16.0F, 0.125F, -0.625F);
            Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer().renderItem(player, tongs,
                    left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                    left, pose, buffers, light);
            pose.popPose();
        }
    }
}

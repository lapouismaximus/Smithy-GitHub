package com.immersivesmithing.client;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.network.StationPosePacket;
import com.immersivesmithing.network.StationPosePacket.Client.State;
import com.immersivesmithing.smithing.AnvilGeometry;
import com.mojang.brigadier.arguments.FloatArgumentType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

/**
 * Только для разработки (в собранном моде команды нет): {@code /smithypose anvil|mortar|off} ставит на тебе самом
 * позу, которую обычно видят другие игроки, — смотри на себя через F5. Наковальня/ступка — блок под взглядом.
 * {@code /smithypose hammer <рад>} и {@code tongs <рад>} подстраивают, насколько молот и клещи смотрят вперёд от руки.
 * {@code /smithypose self} — окошко «я сбоку» справа внизу поверх сцены станции: твоя настоящая поза за работой
 * (та, что уходит другим игрокам); {@code /smithypose view <градусы>} — с какой стороны смотреть.
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID, value = Dist.CLIENT)
public final class DebugPoseCommand {
    private DebugPoseCommand() {}

    /** Пауза между ударами в отладке, мс; полный ход пестика, мс. */
    private static final long STRIKE_EVERY = 900, PESTLE_CYCLE = 1000;
    private static State state;
    private static long nextStrike;

    @SubscribeEvent
    public static void onCommands(RegisterClientCommandsEvent event) {
        if (FMLEnvironment.production) return;
        event.getDispatcher().register(Commands.literal("smithypose")
                .then(Commands.literal("anvil").executes(c -> start(StationPosePacket.ANVIL)))
                .then(Commands.literal("mortar").executes(c -> start(StationPosePacket.MORTAR)))
                .then(Commands.literal("off").executes(c -> stop()))
                .then(Commands.literal("self").executes(c -> {
                    self = !self;
                    if (!self && Minecraft.getInstance().player != null) {
                        StationPosePacket.Client.debugPut(Minecraft.getInstance().player.getId(), null);
                    }
                    return say(self ? "«Я сбоку» включено: открой станцию — окошко будет справа внизу" : "«Я сбоку» выключено");
                }))
                .then(Commands.literal("view").then(Commands.argument("deg", FloatArgumentType.floatArg(-180, 180))
                        .executes(c -> {
                            viewAngle = FloatArgumentType.getFloat(c, "deg");
                            return say("view = " + viewAngle + "° (90 — справа, −90 — слева, 0 — спереди)");
                        })))
                .then(Commands.literal("hammer").then(Commands.argument("rad", FloatArgumentType.floatArg(-3, 3))
                        .executes(c -> {
                            StationPose.hammerHead = FloatArgumentType.getFloat(c, "rad");
                            return say("hammer = " + StationPose.hammerHead);
                        })))
                .then(Commands.literal("tongs").then(Commands.argument("rad", FloatArgumentType.floatArg(-3, 3))
                        .executes(c -> {
                            StationPose.tongsJaws = FloatArgumentType.getFloat(c, "rad");
                            return say("tongs = " + StationPose.tongsJaws);
                        }))));
    }

    // ---- «я сбоку»: окошко поверх сцены станции ----

    private static boolean self;
    /** С какой стороны смотреть, градусы: 90 — справа от кузнеца, −90 — слева, 0 — спереди, 180 — сзади. */
    private static float viewAngle = 90;

    /** Включён ли режим «я сбоку» (StationPose тогда отдаёт свою позу и себе). */
    public static boolean selfView() {
        return self;
    }

    @SubscribeEvent
    public static void onSceneRender(net.neoforged.neoforge.client.event.ScreenEvent.Render.Post event) {
        if (!self || !com.pockyl.diegesis.api.client.DiegesisClient.isFocused()) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;
        net.minecraft.client.gui.GuiGraphics g = event.getGuiGraphics();
        int w = 130, h = 170, x1 = g.guiWidth() - 6, y1 = g.guiHeight() - 6, x0 = x1 - w, y0 = y1 - h;
        g.fill(x0 - 1, y0 - 1, x1 + 1, y1 + 1, 0xFF3B281A);
        g.fill(x0, y0, x1, y1, 0xC0202830);
        g.drawString(mc.font, "smithypose: " + Math.round(viewAngle) + "°", x0 + 4, y0 + 4, 0xFFE0E0E0, false);
        float pt = mc.getTimer().getGameTimeDeltaPartialTick(false);
        float body = Mth.rotLerp(pt, player.yBodyRotO, player.yBodyRot);
        // как кукла в инвентаре, но тело не крутим (по нему считается поза рук) — крутим взгляд
        org.joml.Quaternionf pose = new org.joml.Quaternionf().rotateZ(Mth.PI)
                .rotateY((body - 180 + viewAngle) * Mth.DEG_TO_RAD);
        g.enableScissor(x0, y0, x1, y1);
        net.minecraft.client.gui.screens.inventory.InventoryScreen.renderEntityInInventory(g, (x0 + x1) / 2.0F, y1 - 14,
                62, new org.joml.Vector3f(0, 0, 0), pose, null, player);
        g.disableScissor();
    }

    private static int start(byte kind) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return 0;
        HitResult hit = mc.hitResult;
        if (!(hit instanceof BlockHitResult bh) || hit.getType() != HitResult.Type.BLOCK) return say("Смотри на наковальню или ступку");
        BlockPos pos = bh.getBlockPos();
        State s = new State();
        s.kind = kind;
        s.pos = pos;
        // молот бьёт в середину рабочей поверхности, клещи держат кончик заготовки — со стороны второй руки
        float y = (float) (pos.getY() + AnvilGeometry.SURFACE_Y + 1 / 32.0);
        s.a.set(pos.getX() + 0.5F, y, pos.getZ() + 0.5F);
        float yaw = player.yBodyRot * Mth.DEG_TO_RAD;
        float side = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? -1 : 1;
        s.b.set(s.a.x - Mth.cos(yaw) * 0.22F * side, y, s.a.z - Mth.sin(yaw) * 0.22F * side);
        s.updatedAt = System.currentTimeMillis();
        state = StationPosePacket.Client.debugPut(player.getId(), s);
        nextStrike = s.updatedAt + 400;
        return say("Поза включена — F5, чтобы посмотреть со стороны; /smithypose off — снять");
    }

    private static int stop() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) StationPosePacket.Client.debugPut(player.getId(), null);
        state = null;
        return say("Поза снята");
    }

    private static int say(String text) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(Component.literal("[smithypose] " + text), false);
        return 1;
    }

    /** Держим позу живой и сами «бьём» / «толчём», как будто пакеты идут от кузнеца. */
    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        if (state == null) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            state = null;
            return;
        }
        long now = System.currentTimeMillis();
        state.updatedAt = now;
        if (state.kind == StationPosePacket.ANVIL && now >= nextStrike) {
            state.prevStrikeAt = state.strikeAt;
            state.strikeAt = now;
            nextStrike = now + STRIKE_EVERY;
        }
        if (state.kind == StationPosePacket.MORTAR) {
            // подъём 0,55 с, бросок 0,1 с, пауза — как в сцене
            float c = (now % PESTLE_CYCLE) / 1000.0F;
            state.lift = c < 0.55F ? 1 - (1 - c / 0.55F) * (1 - c / 0.55F)
                    : c < 0.65F ? 1 - ((c - 0.55F) / 0.1F) * ((c - 0.55F) / 0.1F) : 0;
        }
    }
}

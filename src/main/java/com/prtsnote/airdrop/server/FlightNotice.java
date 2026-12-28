package com.prtsnote.airdrop.server;

import com.prtsnote.airdrop.config.AirdropConfig;
import com.prtsnote.airdrop.config.AirdropConfig.Broadcast;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Sent once at dispatch. Recipient-relative bearings are never extrapolated across dimensions. */
public final class FlightNotice {
    private static final String PREFIX = "message.airdrop_supply_drops.";
    private static final String[] BEARINGS = {"north", "northeast", "east", "southeast",
            "south", "southwest", "west", "northwest"};

    private FlightNotice() {}

    public static String bearing(int dx, int dz) {
        if (dx == 0 && dz == 0) return "here";
        return BEARINGS[(int) Math.round(Math.atan2(dx, -dz) * 4 / Math.PI) & 7];
    }

    public static boolean receives(Broadcast scope, boolean target, boolean sameDimension) {
        return switch (scope) {
            case OFF -> false;
            case TARGET -> target;
            case DIMENSION -> sameDimension;
            case SERVER -> true;
        };
    }

    public static Component message(String dimension, BlockPos recipient, BlockPos ground) {
        var result = Component.translatable(PREFIX + "incoming");
        if (dimension != null) result.append(" [" + dimension + "]");
        if (recipient != null && AirdropConfig.SHOW_DIRECTION.get()) {
            String direction = bearing(ground.getX() - recipient.getX(), ground.getZ() - recipient.getZ());
            result.append(" · ").append(Component.translatable(PREFIX + "direction." + direction));
        }
        if (AirdropConfig.SHOW_COORDINATES.get()) result.append(" · XYZ " + ground.toShortString());
        return result;
    }

    public static void send(ServerLevel level, ServerPlayer target, BlockPos ground) {
        Broadcast scope = AirdropConfig.BROADCAST.get();
        if (scope == Broadcast.OFF) return;
        String dimension = scope == Broadcast.SERVER ? level.dimension().location().toString() : null;
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
            boolean same = player.serverLevel() == level;
            if (receives(scope, player == target, same)) {
                player.sendSystemMessage(message(dimension, same ? player.blockPosition() : null, ground));
            }
        }
    }
}

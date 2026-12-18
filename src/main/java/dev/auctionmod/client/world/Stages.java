package dev.auctionmod.client.world;

import dev.auctionmod.client.AuctionModClient;
import dev.auctionmod.core.Auction;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

/** Hält die Tafeln in der Welt synchron zu den Auktionen. */
public final class Stages {
    private final Map<Integer, AuctionStage> stages = new HashMap<>();
    private ClientLevel level;

    /** Setzt den Anker einer neuen Auktion vor den Spieler und weicht anderen Tafeln seitlich aus. */
    public static void placeInFront(Auction a, LocalPlayer player, Iterable<Auction> others) {
        double dist = AuctionModClient.config().panelDistance;
        float yaw = player.getYRot();
        double r = Math.toRadians(yaw);
        Vec3 fwd = new Vec3(-Math.sin(r), 0, Math.cos(r));
        Vec3 right = new Vec3(-Math.cos(r), 0, -Math.sin(r));
        Vec3 base = player.getEyePosition().add(fwd.scale(dist)).add(0, -0.35, 0);
        Vec3 pos = base;
        for (int step = 1; step < 12 && occupied(pos, a, others); step++) {
            // abwechselnd rechts und links ausweichen: +1, -1, +2, -2, ...
            int n = (step + 1) / 2;
            pos = base.add(right.scale((step % 2 == 1 ? n : -n) * 3.8));
        }
        a.x = pos.x;
        a.y = pos.y;
        a.z = pos.z;
        // Die Tafel schaut zum Spieler
        a.yaw = yaw;
        a.dimension = player.level().dimension().identifier().toString();
    }

    private static boolean occupied(Vec3 pos, Auction self, Iterable<Auction> others) {
        for (Auction o : others) {
            if (o != self && !o.state.equals(Auction.State.CANCELLED) && new Vec3(o.x, o.y, o.z).distanceTo(pos) < 3.6) {
                return true;
            }
        }
        return false;
    }

    public AuctionStage get(int auctionId) {
        return stages.get(auctionId);
    }

    public void tick(Iterable<Auction> auctions, long now) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel current = mc.level;
        if (current != level) {
            // Welt gewechselt: alte Entities sind mit der alten Welt verschwunden
            stages.clear();
            level = current;
        }
        if (level == null) {
            return;
        }
        String dim = level.dimension().identifier().toString();
        long keep = AuctionModClient.config().keepEndedSeconds * 1000L;

        Map<Integer, Auction> wanted = new HashMap<>();
        for (Auction a : auctions) {
            boolean visible = a.isRunning() || (a.state == Auction.State.ENDED && now - a.endedAt < keep);
            if (visible && dim.equals(a.dimension)) {
                wanted.put(a.id, a);
            }
        }

        for (Auction a : wanted.values()) {
            if (!stages.containsKey(a.id)) {
                stages.put(a.id, new AuctionStage(a, level));
            }
        }

        Iterator<Map.Entry<Integer, AuctionStage>> it = stages.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, AuctionStage> e = it.next();
            AuctionStage stage = e.getValue();
            if (!wanted.containsKey(e.getKey())) {
                stage.despawn();
            }
            stage.tick(now);
            if (stage.isGone()) {
                stage.remove();
                it.remove();
            }
        }
    }

    public void removeAll() {
        for (AuctionStage s : stages.values()) {
            s.remove();
        }
        stages.clear();
    }

    /** Baut die Tafel einer Auktion neu, z. B. nach dem Verschieben. */
    public void rebuild(int auctionId) {
        AuctionStage s = stages.remove(auctionId);
        if (s != null) {
            s.remove();
        }
    }
}

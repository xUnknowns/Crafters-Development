package net.craftersdev.anticheat.bukkit.protocol;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.ProtocolManager;
import com.comphenix.protocol.events.ListenerPriority;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketEvent;
import com.comphenix.protocol.events.PacketContainer;
import com.comphenix.protocol.reflect.StructureModifier;
import com.comphenix.protocol.wrappers.EnumWrappers;
import net.craftersdev.anticheat.api.data.IPlayerData;
import net.craftersdev.anticheat.bukkit.event.EventBus;
import net.craftersdev.anticheat.core.data.PlayerDataManager;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.UUID;

/**
 * The actual ProtocolLib logic lives in this dedicated class so it is only class-loaded
 * when ProtocolLibrary has already been confirmed to be on the classpath.
 */
final class PacketHandlerBridge {

    private final Plugin plugin;
    private final PlayerDataManager dataManager;
    private final EventBus eventBus;

    PacketHandlerBridge(Plugin plugin, PlayerDataManager dataManager, EventBus eventBus) {
        this.plugin = plugin;
        this.dataManager = dataManager;
        this.eventBus = eventBus;
    }

    void register() {
        ProtocolManager protocolManager = ProtocolLibrary.getProtocolManager();
        protocolManager.addPacketListener(new PacketAdapter(
                plugin,
                ListenerPriority.NORMAL,
                PacketType.Play.Server.KEEP_ALIVE,
                PacketType.Play.Client.KEEP_ALIVE,
                PacketType.Play.Client.USE_ENTITY,
                PacketType.Play.Client.LOOK,
                PacketType.Play.Client.POSITION_LOOK
        ) {
            private final java.util.Map<UUID, Long> pendingServerKeepAlive = new java.util.concurrent.ConcurrentHashMap<>();

            @Override
            public void onPacketSending(PacketEvent event) {
                if (event.getPacketType() == PacketType.Play.Server.KEEP_ALIVE) {
                    StructureModifier<Long> longs = event.getPacket().getLongs();
                    long id = longs.readSafely(0);
                    Player p = event.getPlayer();
                    if (p != null) {
                        pendingServerKeepAlive.put(p.getUniqueId(), System.currentTimeMillis());
                        java.util.Iterator<java.util.Map.Entry<UUID, Long>> it = pendingServerKeepAlive.entrySet().iterator();
                        long now = System.currentTimeMillis();
                        while (it.hasNext()) {
                            if (now - it.next().getValue() > 30_000L) it.remove();
                        }
                    }
                }
            }

            @Override
            public void onPacketReceiving(PacketEvent event) {
                Player player = event.getPlayer();
                if (player == null) return;
                PacketType type = event.getPacketType();
                if (type == PacketType.Play.Client.KEEP_ALIVE) {
                    UUID id = player.getUniqueId();
                    Long sent = pendingServerKeepAlive.remove(id);
                    if (sent != null) {
                        int ping = (int) Math.min(5000L, (System.currentTimeMillis() - sent));
                        IPlayerData data = dataManager.getOrCreate(id);
                        if (data != null) {
                            int smooth = (data.getPing() * 3 + ping) / 4;
                            data.setPing(smooth);
                        }
                    }
                    return;
                }

                IPlayerData data = dataManager.getOrCreate(player.getUniqueId());
                if (data == null) return;

                if (type == PacketType.Play.Client.USE_ENTITY) {
                    PacketContainer pkt = event.getPacket();
                    StructureModifier<EnumWrappers.EntityUseAction> actions = pkt.getEntityUseActions();
                    EnumWrappers.EntityUseAction action = actions.readSafely(0);
                    if (action == EnumWrappers.EntityUseAction.ATTACK) {
                        StructureModifier<Integer> ints = pkt.getIntegers();
                        int eid = ints.readSafely(0);
                        Entity target = null;
                        for (Entity e : player.getWorld().getEntities()) {
                            if (e.getEntityId() == eid) { target = e; break; }
                        }
                        if (target != null) {
                            eventBus.postPacketAttack(player, target, data);
                        }
                    }
                    return;
                }

                if (type == PacketType.Play.Client.LOOK || type == PacketType.Play.Client.POSITION_LOOK) {
                    PacketContainer pkt = event.getPacket();
                    StructureModifier<Float> floats = pkt.getFloat();
                    if (floats.size() >= 2) {
                        float yaw = floats.readSafely(0);
                        float pitch = floats.readSafely(1);
                        eventBus.postPacketRotation(player, yaw, pitch, data);
                    }
                }
            }
        });
    }
}

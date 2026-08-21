package com.craftersstaff.proxy.shared;

import java.io.*;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class StaffStateManager {

    private static final String STAFF_MODE_UPDATE = "STAFF_MODE_UPDATE";
    private static final String STAFF_MODE_RESPONSE = "STAFF_MODE_RESPONSE";
    private static final String STAFF_CHAT = "STAFF_CHAT";
    private static final String STAFF_BROADCAST = "STAFF_BROADCAST";
    private static final String STAFF_COUNT_REQUEST = "STAFF_COUNT_REQUEST";
    private static final String STAFF_COUNT_RESPONSE = "STAFF_COUNT_RESPONSE";
    private static final String WEB_DATA_REQUEST = "WEB_DATA_REQUEST";
    private static final String WEB_DATA_RESPONSE = "WEB_DATA_RESPONSE";
    private static final String CONSOLE_COMMAND = "CONSOLE_COMMAND";
    private static final String CONSOLE_RESPONSE = "CONSOLE_RESPONSE";

    private final Map<UUID, StaffState> staffStates = new ConcurrentHashMap<>();

    private boolean syncStaffMode = true;
    private boolean syncVanish = true;
    private boolean syncFreeze = true;
    private boolean syncEnabled = true;
    private boolean debug = false;

    public void configure(boolean syncEnabled, boolean syncStaffMode, boolean syncVanish, boolean syncFreeze, boolean debug) {
        this.syncEnabled = syncEnabled;
        this.syncStaffMode = syncStaffMode;
        this.syncVanish = syncVanish;
        this.syncFreeze = syncFreeze;
        this.debug = debug;
    }

    public StaffState getState(UUID uuid) {
        return staffStates.get(uuid);
    }

    public StaffState getOrCreate(UUID uuid, String name) {
        return staffStates.computeIfAbsent(uuid, k -> new StaffState(uuid, name));
    }

    public void removeState(UUID uuid) {
        staffStates.remove(uuid);
    }

    /**
     * Parses an incoming plugin message and updates the stored staff state.
     * Returns the sub-channel type so the caller knows what kind of message it was.
     */
    public String handleIncomingMessage(byte[] data) {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
            String subChannel = in.readUTF();

            if (subChannel.equals(STAFF_MODE_UPDATE) && syncEnabled) {
                String serverName = in.readUTF();
                UUID uuid = UUID.fromString(in.readUTF());
                String playerName = in.readUTF();
                boolean staffMode = in.readBoolean();
                boolean vanish = in.readBoolean();
                boolean frozen = in.readBoolean();
                String originServer = in.readUTF();

                StaffState state = getOrCreate(uuid, playerName);
                state.setPlayerName(playerName);
                if (syncStaffMode) state.setStaffMode(staffMode);
                if (syncVanish) state.setVanished(vanish);
                if (syncFreeze) state.setFrozen(frozen);
                state.setLastServer(originServer.isEmpty() ? serverName : originServer);

                if (debug) {
                    System.out.println("[CraftersStaff-Proxy] State updated for " + playerName +
                            " | staff=" + staffMode + " vanish=" + vanish + " freeze=" + frozen +
                            " server=" + state.getLastServer());
                }
            }

            return subChannel;
        } catch (IOException e) {
            return "";
        }
    }

    /**
     * Builds a STAFF_MODE_RESPONSE message to send to a backend server
     * so it can apply the player's staff state on server switch.
     */
    public byte[] buildStateResponse(UUID uuid, String targetServer) {
        StaffState state = staffStates.get(uuid);
        if (state == null) return null;

        try (ByteArrayOutputStream byteOut = new ByteArrayOutputStream();
             DataOutputStream out = new DataOutputStream(byteOut)) {
            out.writeUTF(STAFF_MODE_RESPONSE);
            out.writeUTF(targetServer);
            out.writeUTF(uuid.toString());
            out.writeBoolean(syncStaffMode && state.isStaffMode());
            out.writeBoolean(syncVanish && state.isVanished());
            out.writeBoolean(syncFreeze && state.isFrozen());
            out.writeUTF(state.getLastServer());
            return byteOut.toByteArray();
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * Builds a web data request message to send to backend servers
     */
    public byte[] buildWebDataRequest(String requestId, String serverName) {
        try (ByteArrayOutputStream byteOut = new ByteArrayOutputStream();
             DataOutputStream out = new DataOutputStream(byteOut)) {
            out.writeUTF(WEB_DATA_REQUEST);
            out.writeUTF(requestId);
            out.writeUTF(serverName);
            return byteOut.toByteArray();
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * Builds a console command message to send to backend servers
     */
    public byte[] buildConsoleCommand(String command, String sender) {
        try (ByteArrayOutputStream byteOut = new ByteArrayOutputStream();
             DataOutputStream out = new DataOutputStream(byteOut)) {
            out.writeUTF(CONSOLE_COMMAND);
            out.writeUTF(command);
            out.writeUTF(sender);
            return byteOut.toByteArray();
        } catch (IOException e) {
            return null;
        }
    }

    public boolean isDebug() { return debug; }
    public boolean isSyncEnabled() { return syncEnabled; }
    public Map<UUID, StaffState> getAllStates() { return staffStates; }

    // Channel constants
    public static String getStaffModeUpdate() { return STAFF_MODE_UPDATE; }
    public static String getStaffModeResponse() { return STAFF_MODE_RESPONSE; }
    public static String getStaffChat() { return STAFF_CHAT; }
    public static String getStaffBroadcast() { return STAFF_BROADCAST; }
    public static String getStaffCountRequest() { return STAFF_COUNT_REQUEST; }
    public static String getStaffCountResponse() { return STAFF_COUNT_RESPONSE; }
    public static String getWebDataRequest() { return WEB_DATA_REQUEST; }
    public static String getWebDataResponse() { return WEB_DATA_RESPONSE; }
    public static String getConsoleCommand() { return CONSOLE_COMMAND; }
    public static String getConsoleResponse() { return CONSOLE_RESPONSE; }
}

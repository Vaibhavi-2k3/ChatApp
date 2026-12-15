package com.chatapp.server.net;

import com.chatapp.common.protocol.JsonCodec;
import com.chatapp.common.protocol.Packet;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe registry mapping authenticated user IDs to active socket sessions.
 */
public class SessionRegistry {
    private final ConcurrentHashMap<Long, Set<ClientHandler>> sessionsByUser = new ConcurrentHashMap<>();

    public boolean registerSession(long userId, ClientHandler handler) {
        boolean[] becameOnline = {false};
        sessionsByUser.compute(userId, (id, existing) -> {
            Set<ClientHandler> set = existing != null ? existing : ConcurrentHashMap.newKeySet();
            if (set.isEmpty()) {
                becameOnline[0] = true;
            }
            set.add(handler);
            return set;
        });
        return becameOnline[0];
    }

    public boolean unregisterSession(long userId, ClientHandler handler) {
        boolean[] becameOffline = {false};
        sessionsByUser.computeIfPresent(userId, (id, set) -> {
            set.remove(handler);
            if (set.isEmpty()) {
                becameOffline[0] = true;
                return null;
            }
            return set;
        });
        return becameOffline[0];
    }

    public Set<Long> getOnlineUserIds() {
        return new HashSet<>(sessionsByUser.keySet());
    }

    public void sendToUser(long userId, Packet packet) {
        Set<ClientHandler> handlers = sessionsByUser.get(userId);
        if (handlers == null || handlers.isEmpty()) {
            return;
        }
        String json = JsonCodec.encode(packet);
        for (ClientHandler handler : handlers) {
            handler.sendRaw(json);
        }
    }

    public void sendToUsers(Collection<Long> userIds, Packet packet) {
        String json = JsonCodec.encode(packet);
        for (Long userId : userIds) {
            Set<ClientHandler> handlers = sessionsByUser.get(userId);
            if (handlers != null) {
                for (ClientHandler handler : handlers) {
                    handler.sendRaw(json);
                }
            }
        }
    }

    public void broadcastToAll(Packet packet, long excludeUserId) {
        String json = JsonCodec.encode(packet);
        sessionsByUser.forEach((userId, handlers) -> {
            if (userId != excludeUserId && handlers != null) {
                for (ClientHandler handler : handlers) {
                    handler.sendRaw(json);
                }
            }
        });
    }
}

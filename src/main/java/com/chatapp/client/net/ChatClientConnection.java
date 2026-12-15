package com.chatapp.client.net;

import com.chatapp.common.protocol.JsonCodec;
import com.chatapp.common.protocol.MessageType;
import com.chatapp.common.protocol.Packet;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Thread-safe TCP socket client managing connection lifecycle, packet sending, and async reads.
 */
public class ChatClientConnection implements Closeable {
    private final Object writeLock = new Object();

    private Socket socket;
    private BufferedWriter writer;
    private Thread readerThread;
    private volatile boolean connected;

    private volatile Consumer<Packet> packetListener = p -> {};
    private volatile Consumer<String> disconnectListener = reason -> {};

    public void setPacketListener(Consumer<Packet> packetListener) {
        this.packetListener = packetListener != null ? packetListener : p -> {};
    }

    public void setDisconnectListener(Consumer<String> disconnectListener) {
        this.disconnectListener = disconnectListener != null ? disconnectListener : r -> {};
    }

    public synchronized void connect(String host, int port) throws IOException {
        if (connected && socket != null && !socket.isClosed()) {
            return;
        }
        Socket s = new Socket();
        s.connect(new InetSocketAddress(host, port), 5000);
        s.setTcpNoDelay(true);
        s.setKeepAlive(true);

        this.socket = s;
        this.writer = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8));
        this.connected = true;

        BufferedReader reader = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
        this.readerThread = new Thread(() -> readLoop(reader), "pulse-socket-reader");
        this.readerThread.setDaemon(true);
        this.readerThread.start();
    }

    private void readLoop(BufferedReader reader) {
        String disconnectReason = null;
        try {
            String line;
            while (connected && (line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                try {
                    Packet packet = JsonCodec.decode(line);
                    packetListener.accept(packet);
                } catch (Exception ignored) {
                }
            }
            if (connected) {
                disconnectReason = "Server closed the connection.";
            }
        } catch (IOException e) {
            if (connected) {
                disconnectReason = "Connection lost: " + e.getMessage();
            }
        } finally {
            boolean wasConnected = connected;
            connected = false;
            closeQuietly();
            if (wasConnected && disconnectReason != null) {
                disconnectListener.accept(disconnectReason);
            }
        }
    }

    public boolean isConnected() {
        return connected && socket != null && !socket.isClosed();
    }

    public String send(Packet packet) throws IOException {
        if (!isConnected()) {
            throw new IOException("Not connected to server.");
        }
        if (packet.getRequestId() == null) {
            packet.setRequestId(UUID.randomUUID().toString());
        }
        String json = JsonCodec.encode(packet);
        synchronized (writeLock) {
            if (!isConnected() || writer == null) {
                throw new IOException("Not connected to server.");
            }
            writer.write(json);
            writer.write('\n');
            writer.flush();
        }
        return packet.getRequestId();
    }

    public String register(String username, String displayName, String password) throws IOException {
        Packet p = new Packet(MessageType.REGISTER);
        p.setUsername(username);
        p.setDisplayName(displayName);
        p.setPassword(password);
        return send(p);
    }

    public String login(String username, String password) throws IOException {
        Packet p = new Packet(MessageType.LOGIN);
        p.setUsername(username);
        p.setPassword(password);
        return send(p);
    }

    public void logout() throws IOException {
        send(new Packet(MessageType.LOGOUT));
    }

    public void listUsers() throws IOException {
        send(new Packet(MessageType.LIST_USERS));
    }

    public void listConversations() throws IOException {
        send(new Packet(MessageType.LIST_CONVERSATIONS));
    }

    public void startDirectChat(long targetUserId) throws IOException {
        Packet p = new Packet(MessageType.START_DIRECT_CHAT);
        p.setTargetUserId(targetUserId);
        send(p);
    }

    public void createGroup(String groupName, List<Long> memberIds) throws IOException {
        Packet p = new Packet(MessageType.CREATE_GROUP);
        p.setGroupName(groupName);
        p.setMemberIds(memberIds);
        send(p);
    }

    public void addGroupMember(long conversationId, long userId) throws IOException {
        Packet p = new Packet(MessageType.ADD_GROUP_MEMBER);
        p.setConversationId(conversationId);
        p.setTargetUserId(userId);
        send(p);
    }

    public void leaveGroup(long conversationId) throws IOException {
        Packet p = new Packet(MessageType.LEAVE_GROUP);
        p.setConversationId(conversationId);
        send(p);
    }

    public void listGroupMembers(long conversationId) throws IOException {
        Packet p = new Packet(MessageType.LIST_GROUP_MEMBERS);
        p.setConversationId(conversationId);
        send(p);
    }

    public void sendMessage(long conversationId, String content) throws IOException {
        Packet p = new Packet(MessageType.SEND_MESSAGE);
        p.setConversationId(conversationId);
        p.setContent(content);
        send(p);
    }

    public void getHistory(long conversationId, Long beforeMessageId, int limit) throws IOException {
        Packet p = new Packet(MessageType.GET_HISTORY);
        p.setConversationId(conversationId);
        p.setBeforeMessageId(beforeMessageId);
        p.setLimit(limit);
        send(p);
    }

    public void markRead(long conversationId, long messageId) throws IOException {
        Packet p = new Packet(MessageType.MARK_READ);
        p.setConversationId(conversationId);
        p.setBeforeMessageId(messageId);
        send(p);
    }

    public void sendTyping(long conversationId, boolean typing) throws IOException {
        Packet p = new Packet(MessageType.TYPING);
        p.setConversationId(conversationId);
        p.setTyping(typing);
        send(p);
    }

    @Override
    public void close() {
        connected = false;
        closeQuietly();
    }

    private void closeQuietly() {
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }
}

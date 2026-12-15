package com.chatapp;

import com.chatapp.client.net.ChatClientConnection;
import com.chatapp.common.model.ConversationSummary;
import com.chatapp.common.protocol.MessageType;
import com.chatapp.common.protocol.Packet;
import com.chatapp.server.db.SchemaInitializer;
import com.chatapp.server.net.ChatServer;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

class ChatServerIntegrationTest {
    private HikariDataSource dataSource;
    private ChatServer server;

    @BeforeEach
    void setUp() throws Exception {
        HikariConfig cfg = new HikariConfig();
        cfg.setJdbcUrl("jdbc:h2:mem:chat_e2e_" + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        cfg.setUsername("sa");
        cfg.setPassword("");
        dataSource = new HikariDataSource(cfg);
        SchemaInitializer.initialize(dataSource);

        server = new ChatServer(0, dataSource);
        server.start();
    }

    @AfterEach
    void tearDown() {
        server.close();
        dataSource.close();
    }

    @Test
    void endToEndAuthPrivateGroupChatAndHistoryOverSockets() throws Exception {
        BlockingQueue<Packet> aliceInbox = new LinkedBlockingQueue<>();
        BlockingQueue<Packet> bobInbox = new LinkedBlockingQueue<>();
        BlockingQueue<Packet> charlieInbox = new LinkedBlockingQueue<>();

        try (ChatClientConnection alice = new ChatClientConnection();
             ChatClientConnection bob = new ChatClientConnection();
             ChatClientConnection charlie = new ChatClientConnection()) {

            alice.setPacketListener(aliceInbox::add);
            bob.setPacketListener(bobInbox::add);
            charlie.setPacketListener(charlieInbox::add);

            alice.connect("127.0.0.1", server.getPort());
            bob.connect("127.0.0.1", server.getPort());
            charlie.connect("127.0.0.1", server.getPort());

            // 1. Register users
            alice.register("alice", "Alice", "password1");
            Packet aliceAuth = awaitPacket(aliceInbox, p -> p.getType() == MessageType.AUTH_SUCCESS);
            long aliceId = aliceAuth.getCurrentUser().getId();

            bob.register("bob", "Bob", "password2");
            Packet bobAuth = awaitPacket(bobInbox, p -> p.getType() == MessageType.AUTH_SUCCESS);
            long bobId = bobAuth.getCurrentUser().getId();

            charlie.register("charlie", "Charlie", "password3");
            Packet charlieAuth = awaitPacket(charlieInbox, p -> p.getType() == MessageType.AUTH_SUCCESS);
            long charlieId = charlieAuth.getCurrentUser().getId();

            // 2. Private chat: Alice -> Bob
            alice.startDirectChat(bobId);
            Packet opened = awaitPacket(aliceInbox, p -> p.getType() == MessageType.CONVERSATION_OPENED);
            long directConvId = opened.getConversation().getId();

            alice.sendMessage(directConvId, "Hello Bob via socket!");
            Packet bobMsg = awaitPacket(bobInbox,
                    p -> p.getType() == MessageType.NEW_MESSAGE && p.getConversationId() == directConvId);
            assertEquals("Hello Bob via socket!", bobMsg.getMessage().getContent());
            assertEquals("Alice", bobMsg.getMessage().getSenderDisplayName());

            // 3. Group chat: Alice creates group with Bob & Charlie
            alice.createGroup("Project Alpha", List.of(bobId, charlieId));
            Packet groupOpened = awaitPacket(aliceInbox,
                    p -> p.getType() == MessageType.CONVERSATION_OPENED
                            && "Project Alpha".equals(p.getConversation().getName()));
            long groupConvId = groupOpened.getConversation().getId();

            awaitPacket(bobInbox, p -> p.getType() == MessageType.CONVERSATION_UPDATED
                    && p.getConversation().getId() == groupConvId);
            awaitPacket(charlieInbox, p -> p.getType() == MessageType.CONVERSATION_UPDATED
                    && p.getConversation().getId() == groupConvId);

            bob.sendMessage(groupConvId, "Hey team!");
            Packet aliceGroupMsg = awaitPacket(aliceInbox,
                    p -> p.getType() == MessageType.NEW_MESSAGE && p.getConversationId() == groupConvId);
            Packet charlieGroupMsg = awaitPacket(charlieInbox,
                    p -> p.getType() == MessageType.NEW_MESSAGE && p.getConversationId() == groupConvId);
            assertEquals("Hey team!", aliceGroupMsg.getMessage().getContent());
            assertEquals("Hey team!", charlieGroupMsg.getMessage().getContent());

            // 4. Logout & Re-login & verify persistent history
            bob.logout();
            awaitPacket(bobInbox, p -> p.getType() == MessageType.LOGGED_OUT);
            awaitPacket(aliceInbox, p -> p.getType() == MessageType.USER_STATUS
                    && Long.valueOf(bobId).equals(p.getUserId()) && Boolean.FALSE.equals(p.getOnline()));

            // Wrong password check
            bob.login("bob", "wrongpass");
            Packet authErr = awaitPacket(bobInbox, p -> p.getType() == MessageType.AUTH_ERROR);
            assertFalse(authErr.isSuccess());

            // Valid re-login
            bob.login("bob", "password2");
            awaitPacket(bobInbox, p -> p.getType() == MessageType.AUTH_SUCCESS);
            Packet bobConvs = awaitPacket(bobInbox, p -> p.getType() == MessageType.CONVERSATIONS_LIST);
            List<ConversationSummary> summaries = bobConvs.getConversations();
            assertEquals(2, summaries.size());

            bob.getHistory(directConvId, null, 20);
            Packet history = awaitPacket(bobInbox,
                    p -> p.getType() == MessageType.HISTORY_PAGE && p.getConversationId() == directConvId);
            assertEquals(1, history.getMessages().size());
            assertEquals("Hello Bob via socket!", history.getMessages().get(0).getContent());
        }
    }

    private Packet awaitPacket(BlockingQueue<Packet> queue, Predicate<Packet> predicate) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            long remainingMs = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
            Packet next = queue.poll(Math.max(10, remainingMs), TimeUnit.MILLISECONDS);
            if (next != null && predicate.test(next)) {
                return next;
            }
        }
        fail("Timed out waiting for expected packet");
        return null;
    }
}

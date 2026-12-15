package com.chatapp;

import com.chatapp.common.model.ChatMessage;
import com.chatapp.common.model.ConversationSummary;
import com.chatapp.common.model.ConversationType;
import com.chatapp.server.auth.AuthService;
import com.chatapp.server.auth.AuthService.AuthException;
import com.chatapp.server.auth.PasswordHasher;
import com.chatapp.server.db.ConversationRepository;
import com.chatapp.server.db.MessageRepository;
import com.chatapp.server.db.MessageRepository.HistorySlice;
import com.chatapp.server.db.SchemaInitializer;
import com.chatapp.server.db.UserRepository;
import com.chatapp.server.db.UserRepository.UserRecord;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AuthAndRepositoryTest {
    private HikariDataSource dataSource;
    private UserRepository userRepo;
    private AuthService authService;
    private ConversationRepository convRepo;
    private MessageRepository msgRepo;

    @BeforeEach
    void setUp() throws Exception {
        HikariConfig cfg = new HikariConfig();
        cfg.setJdbcUrl("jdbc:h2:mem:chat_repo_" + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        cfg.setUsername("sa");
        cfg.setPassword("");
        dataSource = new HikariDataSource(cfg);
        SchemaInitializer.initialize(dataSource);

        userRepo = new UserRepository(dataSource);
        authService = new AuthService(userRepo);
        convRepo = new ConversationRepository(dataSource);
        msgRepo = new MessageRepository(dataSource);
    }

    @AfterEach
    void tearDown() {
        dataSource.close();
    }

    @Test
    void passwordHashingAndAuthServiceEnforceRules() throws Exception {
        PasswordHasher.HashedPassword hashed = PasswordHasher.hash("secret123");
        assertTrue(PasswordHasher.verify("secret123", hashed.hash(), hashed.salt()));
        assertFalse(PasswordHasher.verify("wrong", hashed.hash(), hashed.salt()));

        UserRecord alice = authService.register("Alice_01", "Alice", "secret123");
        assertEquals("alice_01", alice.username());

        assertThrows(AuthException.class, () -> authService.register("alice_01", "Alice 2", "secret123"));
        assertThrows(AuthException.class, () -> authService.register("ab", "Short", "secret123"));
        assertThrows(AuthException.class, () -> authService.register("validuser", "Valid", "123"));

        UserRecord loggedIn = authService.login("ALICE_01", "secret123");
        assertEquals(alice.id(), loggedIn.id());
        assertThrows(AuthException.class, () -> authService.login("alice_01", "badpass"));
    }

    @Test
    void directAndGroupChatsPersistMessagesAndPaginateHistory() throws Exception {
        UserRecord alice = authService.register("alice", "Alice", "pass123");
        UserRecord bob = authService.register("bob", "Bob", "pass123");
        UserRecord charlie = authService.register("charlie", "Charlie", "pass123");

        long directId1 = convRepo.getOrCreateDirectConversation(alice.id(), bob.id());
        long directId2 = convRepo.getOrCreateDirectConversation(bob.id(), alice.id());
        assertEquals(directId1, directId2, "Direct chat between same pair must be canonical");

        for (int i = 1; i <= 5; i++) {
            msgRepo.saveMessage(directId1, alice.id(), "Msg " + i);
        }

        // Bob has 5 unread messages
        List<ConversationSummary> bobConvs = convRepo.listConversationsForUser(bob.id(), Set.of(alice.id()));
        assertEquals(1, bobConvs.size());
        assertEquals(ConversationType.DIRECT, bobConvs.get(0).getType());
        assertEquals("Alice", bobConvs.get(0).getName());
        assertTrue(bobConvs.get(0).isPeerOnline());
        assertEquals(5, bobConvs.get(0).getUnreadCount());
        assertEquals("Msg 5", bobConvs.get(0).getLastMessagePreview());

        // Paginate latest 2 messages, then older 2, then oldest 1
        HistorySlice page1 = msgRepo.getHistory(directId1, null, 2);
        assertTrue(page1.hasMore());
        assertEquals(List.of("Msg 4", "Msg 5"), page1.messages().stream().map(ChatMessage::getContent).toList());

        long beforeId = page1.messages().get(0).getId();
        HistorySlice page2 = msgRepo.getHistory(directId1, beforeId, 2);
        assertTrue(page2.hasMore());
        assertEquals(List.of("Msg 2", "Msg 3"), page2.messages().stream().map(ChatMessage::getContent).toList());

        HistorySlice page3 = msgRepo.getHistory(directId1, page2.messages().get(0).getId(), 2);
        assertFalse(page3.hasMore());
        assertEquals(List.of("Msg 1"), page3.messages().stream().map(ChatMessage::getContent).toList());

        // Group chat creation and membership updates
        long groupId = convRepo.createGroupConversation(alice.id(), "Core Team", List.of(bob.id()));
        assertTrue(convRepo.isMember(groupId, alice.id()));
        assertTrue(convRepo.isMember(groupId, bob.id()));
        assertFalse(convRepo.isMember(groupId, charlie.id()));

        assertTrue(convRepo.addMemberToGroup(groupId, charlie.id()));
        assertTrue(convRepo.isMember(groupId, charlie.id()));
        assertTrue(convRepo.removeMemberFromGroup(groupId, charlie.id()));
        assertFalse(convRepo.isMember(groupId, charlie.id()));
    }
}

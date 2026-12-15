package com.chatapp.server.auth;

import com.chatapp.server.db.UserRepository;
import com.chatapp.server.db.UserRepository.DuplicateUsernameException;
import com.chatapp.server.db.UserRepository.UserRecord;

import java.sql.SQLException;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Handles user registration and credential verification.
 */
public class AuthService {
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_]{3,32}$");
    private final UserRepository userRepository;

    public static class AuthException extends Exception {
        public AuthException(String message) {
            super(message);
        }
    }

    public AuthService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public UserRecord register(String rawUsername, String rawDisplayName, String rawPassword)
            throws AuthException, SQLException {
        String username = rawUsername == null ? "" : rawUsername.trim().toLowerCase();
        String displayName = rawDisplayName == null ? "" : rawDisplayName.trim();

        if (!USERNAME_PATTERN.matcher(username).matches()) {
            throw new AuthException("Username must be 3-32 characters (letters, numbers, underscore).");
        }
        if (displayName.isEmpty()) {
            displayName = username;
        }
        if (displayName.length() < 2 || displayName.length() > 64) {
            throw new AuthException("Display name must be between 2 and 64 characters.");
        }
        if (rawPassword == null || rawPassword.length() < 6) {
            throw new AuthException("Password must be at least 6 characters.");
        }

        PasswordHasher.HashedPassword hashed = PasswordHasher.hash(rawPassword);
        try {
            return userRepository.createUser(username, displayName, hashed.hash(), hashed.salt());
        } catch (DuplicateUsernameException e) {
            throw new AuthException(e.getMessage());
        }
    }

    public UserRecord login(String rawUsername, String rawPassword) throws AuthException, SQLException {
        String username = rawUsername == null ? "" : rawUsername.trim().toLowerCase();
        if (username.isEmpty() || rawPassword == null || rawPassword.isEmpty()) {
            throw new AuthException("Username and password are required.");
        }
        Optional<UserRecord> userOpt = userRepository.findByUsername(username);
        if (userOpt.isEmpty()) {
            throw new AuthException("Invalid username or password.");
        }
        UserRecord user = userOpt.get();
        if (!PasswordHasher.verify(rawPassword, user.passwordHash(), user.passwordSalt())) {
            throw new AuthException("Invalid username or password.");
        }
        return user;
    }
}

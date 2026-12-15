# PulseChat

A real-time desktop chat application built with **Java 21 (TCP Sockets + Virtual Threads)**, **JavaFX**, and **MySQL**.

## Features
- **User Authentication**: Account registration and sign-in with salted PBKDF2-HMAC-SHA256 password hashing.
- **Private (1-on-1) Chats**: Canonical direct rooms between any two registered users with live online/offline presence indicators.
- **Group Chats**: Create named groups with multiple members, view member lists, add new members, or leave groups.
- **Real-Time Messaging & Typing Indicators**: Instant socket push delivery across connected clients, unread badges, and live typing status.
- **Persistent Message History**: All users, conversations, memberships, and messages are stored in MySQL with paginated history (`Load older messages`).

## Project Structure
- `src/main/java/com/chatapp/common`: Shared DTOs (`UserSummary`, `ConversationSummary`, `ChatMessage`) and newline-delimited JSON socket protocol (`Packet`, `MessageType`, `JsonCodec`).
- `src/main/java/com/chatapp/server`: Socket server (`ChatServer`, `ClientHandler`, `SessionRegistry`), authentication (`AuthService`, `PasswordHasher`), and MySQL/HikariCP repositories (`UserRepository`, `ConversationRepository`, `MessageRepository`, `SchemaInitializer`).
- `src/main/java/com/chatapp/client`: JavaFX client (`ChatClientApp`, `AuthView`, `ChatView`, `ChatDialogs`) and `ChatClientConnection`.
- `src/main/resources/db/schema.sql`: MySQL schema DDL (also applied automatically on server startup).
- `src/main/resources/config.properties`: Server port and MySQL connection settings.

## Prerequisites
- **Java 21+**
- **Apache Maven 3.9+**
- **MySQL 8.0+** running locally (or accessible via JDBC URL)

## Setup & Running

### 1. Configure MySQL
Ensure MySQL is running, then either edit `src/main/resources/config.properties` or set environment variables:
```powershell
$env:CHAT_DB_URL="jdbc:mysql://localhost:3306/pulse_chat?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
$env:CHAT_DB_USER="root"
$env:CHAT_DB_PASSWORD="your_mysql_password"
$env:CHAT_SERVER_PORT="5555"
```
*(Optional)* You can also run `src/main/resources/db/schema.sql` directly in MySQL; otherwise the server creates the tables automatically on startup.

### 2. Start the Socket Server
With MySQL running:
```powershell
mvn compile exec:java
```

Or run without a local MySQL installation using the optional embedded MySQL-compatible database (`./data/pulse_chat`):
```powershell
mvn compile exec:java "-Dexec.args=--embedded"
```

### 3. Launch JavaFX Client(s)
Open one or more terminals and run:
```powershell
mvn javafx:run
```
Register two accounts (e.g., `alice` and `bob`) in separate client windows to test real-time private chats, group chats, online status, and persistent message history.

## Running Tests
Tests use JUnit 5 and an embedded H2 database in MySQL compatibility mode (`MODE=MySQL`):
```powershell
mvn test
```

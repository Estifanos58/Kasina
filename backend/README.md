# Kasina Backend

The Kasina backend is a Spring Boot 3.4 (Java 17) service responsible for authentication, user profiles, contact discovery, real-time STOMP messaging, channel management, unread state tracking, and access-controlled file attachments backed by MongoDB.

For monorepo overview, Docker Compose deployment, and frontend documentation, see the [root README](../README.md) and [frontend README](../frontend/README.md).

---

## Technology Stack & Dependencies

| Category | Technology / Library | Purpose |
| :--- | :--- | :--- |
| Runtime & Framework | Java 17, Spring Boot 3.4.0 (`spring-boot-starter-web`) | REST API, dependency injection, embedded Tomcat |
| Database | Spring Data MongoDB (`spring-boot-starter-data-mongodb`) | Document persistence, indexing, aggregation pipelines |
| Security | Spring Security (`spring-boot-starter-security`), BCrypt | Stateless filter chain, CSRF protection, password hashing |
| JWT | `io.jsonwebtoken:jjwt-*` `0.11.2` | HMAC-SHA256 JWT signing and verification |
| Real-Time Messaging | Spring WebSocket (`spring-boot-starter-websocket`) | STOMP over SockJS / native WebSocket broker |
| Validation | Jakarta Validation (`spring-boot-starter-validation`) | Request DTO validation (`@Valid`, `@NotBlank`, etc.) |
| Cloud Storage (Optional) | `java.net.http.HttpClient` + Jackson | Signed multipart uploads to Cloudinary REST API |
| Testing | JUnit 5, Spring Boot Test, Spring Security Test | Unit, WebMvc, WebSocket security, and integration tests |

---

## Package & Directory Structure

Base package: `com.schoolproject.ChatAPP`

```text
backend/
├── Dockerfile
├── pom.xml
├── mvnw / mvnw.cmd
└── src/
    ├── main/
    │   ├── java/com/schoolproject/ChatAPP/
    │   │   ├── ChatAppApplication.java          # Application entry point
    │   │   ├── config/                          # Security, JWT, CORS, WebSocket, and exception handling
    │   │   ├── controllers/                     # REST and STOMP @MessageMapping controllers
    │   │   ├── model/                           # MongoDB @Document entities and index definitions
    │   │   ├── repository/                      # Spring Data repositories + custom MongoTemplate queries
    │   │   ├── requests/                        # Validated inbound request DTOs
    │   │   ├── responses/                       # Outbound response DTOs and error envelopes
    │   │   ├── service/                         # Messaging, file validation, rate limiting, Cloudinary
    │   │   └── util/                            # JwtUtil and keyset MessageCursor
    │   └── resources/
    │       └── application.properties           # Externalized configuration properties
    └── test/
        └── java/com/schoolproject/ChatAPP/      # Controller, security, WebSocket, and service tests
```

### Component Responsibilities

| Layer | Key Classes | Responsibility |
| :--- | :--- | :--- |
| **Security & HTTP** | `SecurityConfig`, `JwtAuthenticationFilter`, `CorsConfig`, `WebMvcConfig`, `GlobalExceptionHandler` | Stateless filter chain, double-submit CSRF, CORS origins, `UserPrincipal` population, uniform JSON errors |
| **WebSocket / STOMP** | `WebSocketConfig`, `JwtHandshakeInterceptor`, `StompAuthChannelInterceptor`, `WebSocketSessionManager`, `WebSocketEventListener` | SockJS/WS endpoints, handshake & frame JWT auth, subscription ACLs, multi-session tracking, heartbeats |
| **Controllers** | `AuthController`, `UserController`, `ContactController`, `MessageController`, `ChannelController`, `FileController`, `WebSocketController`, `HealthController` | HTTP REST endpoints, STOMP `@MessageMapping` handlers, liveness/readiness probes |
| **Services** | `WebSocketService`, `FileValidationService`, `CloudinaryStorageService`, `LoginRateLimiter` | Idempotent DM/channel delivery & ACKs, magic-byte file inspection, Cloudinary REST upload, sliding-window rate limits |
| **Repositories** | `UserRepository`, `MessageRepository`, `MessageRepositoryImpl`, `ChannelRepository`, `AttachmentRepository`, `ConversationReadStateRepository` | Derived queries, cursor-based keyset pagination, MongoDB aggregations (`findRecentDmContacts`, `findLatestChannelMessages`) |

---

## Backend Architecture & Request Lifecycle

1. **HTTP REST Requests**:
   - Requests pass through Spring Security's `CorsFilter` and `CsrfFilter` (`CookieCsrfTokenRepository`).
   - `JwtAuthenticationFilter` extracts the JWT from `Authorization: Bearer <token>` (checked first) or the HttpOnly `jwt` cookie, validates the signature via `JwtUtil`, and sets `UserPrincipal(userId, email)` in `SecurityContextHolder`.
   - Controllers receive `@AuthenticationPrincipal UserPrincipal`, validate inputs, delegate to repositories/services, and return DTOs or `ErrorResponse`.
2. **STOMP / WebSocket Frames**:
   - Handshake passes through `JwtHandshakeInterceptor`, which validates any `jwt` cookie or `Authorization` header and stores a verified `UserPrincipal` in session attributes.
   - `StompAuthChannelInterceptor` enforces authentication on `CONNECT`, membership/ownership authorization on `SUBSCRIBE`, and authenticated principal presence on `SEND`.
   - `WebSocketController` overrides any client-supplied sender with `Principal.getName()` and delegates to `WebSocketService`.

---

## Backend UML Class Diagram

The following diagram models the five MongoDB domain entities and their relationships with key backend services.

```mermaid
classDiagram
    class User {
        +String id
        +String email
        -String password
        +String firstname
        +String lastname
        +int color
        +String image
        +boolean profileSetup
        +Set~String~ blockedUsers
        +Set~String~ mutedConversations
    }

    class Channel {
        +String id
        +String name
        +List~User~ members
        +User admin
        +List~Message~ messages
        +Date createdAt
        +Date updatedAt
    }

    class Message {
        +String id
        +String sender
        +String recipient
        +String messageType
        +String content
        +String fileUrl
        +Instant timestamps
        +String channelId
        +String senderName
        +int color
        +String image
        +String clientMessageId
        +List~String~ targetUserIds
    }

    class Attachment {
        +String id
        +String filePath
        +String originalFileName
        +String storedFileName
        +String contentType
        +long size
        +String uploaderId
        +String recipientId
        +String channelId
        +Instant createdAt
    }

    class ConversationReadState {
        +String id
        +String userId
        +String conversationKey
        +Instant lastReadAt
    }

    class WebSocketService {
        +sendMessage(DirectMessageRequest)
        +sendMessage(Message)
        +sendChannelMessage(ChannelMessage)
    }

    class FileValidationService {
        +validate(MultipartFile) ValidatedFile
        +isInlineSafe(String mimeType) boolean
    }

    class CloudinaryStorageService {
        +isCloudinaryEnabled() boolean
        +upload(MultipartFile, String, String) UploadResult
    }

    Channel "0..*" --> "1..*" User : members (@DBRef)
    Channel "0..*" --> "0..1" User : admin (@DBRef)
    Channel "1" ..> "0..*" Message : transient / queried by channelId
    Message "0..*" --> "1" User : sender (logical ID)
    Message "0..*" --> "0..1" User : recipient (logical ID)
    Message "0..*" --> "0..1" Channel : channelId (logical ID)
    Attachment "0..*" --> "1" User : uploaderId (logical ID)
    Attachment "0..*" --> "0..1" User : recipientId (logical ID)
    Attachment "0..*" --> "0..1" Channel : channelId (logical ID)
    ConversationReadState "0..*" --> "1" User : userId (logical ID)
    WebSocketService ..> Message : persists & broadcasts
    WebSocketService ..> Channel : verifies membership
    WebSocketService ..> Attachment : binds ownership
```

---

## MongoDB Collections, Relationships & Indexes

Kasina uses **MongoDB** (document-oriented storage). Relationships are modeled using **MongoDB `@DBRef`**, **string-based logical references** (storing `User.id` or `Channel.id` as strings), and **embedded collections** — not SQL foreign-key constraints.

```mermaid
erDiagram
    USERS {
        string id PK "_id"
        string email UK "unique index"
        string password "BCrypt hash (write-only)"
        string firstname "indexed"
        string lastname "indexed"
        int color
        string image
        boolean profileSetup
        set_string blockedUsers "embedded Set<String> of User IDs"
        set_string mutedConversations "embedded Set<String> of conversationKeys"
    }

    CHANNELS {
        string id PK "_id"
        string name
        dbref_list members "DBRef -> users"
        dbref admin "DBRef -> users"
        date createdAt
        date updatedAt
    }

    MESSAGES {
        string id PK "_id"
        string sender "logical ref -> users.id"
        string recipient "logical ref -> users.id (null for channel)"
        string channelId "logical ref -> channels.id (null for DM)"
        string messageType "text | file | system"
        string content
        string fileUrl "sparse index"
        instant timestamps
        string senderName
        int color
        string image
        string clientMessageId "unique per sender when string"
        list_string targetUserIds "logical refs -> users.id (system msgs)"
    }

    ATTACHMENTS {
        string id PK "_id"
        string filePath UK "unique index"
        string originalFileName
        string storedFileName
        string contentType
        long size
        string uploaderId "indexed logical ref -> users.id"
        string recipientId "logical ref -> users.id"
        string channelId "logical ref -> channels.id"
        instant createdAt
    }

    CONVERSATION_READ_STATES {
        string id PK "_id"
        string userId "logical ref -> users.id"
        string conversationKey "contact:{id} | channel:{id}"
        instant lastReadAt
    }

    USERS ||--o{ CHANNELS : "DBRef members / admin"
    USERS ||--o{ MESSAGES : "logical ref (sender / recipient)"
    CHANNELS ||--o{ MESSAGES : "logical ref (channelId)"
    USERS ||--o{ ATTACHMENTS : "logical ref (uploaderId / recipientId)"
    CHANNELS ||--o{ ATTACHMENTS : "logical ref (channelId)"
    USERS ||--o{ CONVERSATION_READ_STATES : "logical ref (userId)"
```

### Collection Index Reference

Auto-index creation is enabled (`spring.data.mongodb.auto-index-creation=true`).

| Collection | Index Name / Field | Definition | Options |
| :--- | :--- | :--- | :--- |
| `users` | `email` | `{'email': 1}` | Unique |
| `users` | `firstname`, `lastname` | Single-field indexes | Standard |
| `messages` | `dm_sender_recipient_ts_idx` | `{'sender': 1, 'recipient': 1, 'timestamps': -1, '_id': -1}` | Compound |
| `messages` | `dm_recipient_sender_ts_idx` | `{'recipient': 1, 'sender': 1, 'timestamps': -1, '_id': -1}` | Compound |
| `messages` | `channel_msg_ts_idx` | `{'channelId': 1, 'timestamps': -1, '_id': -1}` | Compound |
| `messages` | `sender_client_msg_unique_idx` | `{'sender': 1, 'clientMessageId': 1}` | Unique, `partialFilter: {'clientMessageId': {'$type': 'string'}}` |
| `messages` | `fileUrl` | `{'fileUrl': 1}` | Sparse |
| `channels` | `channel_admin_idx` | `{'admin.$id': 1, 'updatedAt': -1}` | Compound |
| `channels` | `channel_members_idx` | `{'members.$id': 1, 'updatedAt': -1}` | Compound |
| `attachments` | `filePath` | `{'filePath': 1}` | Unique |
| `attachments` | `uploaderId` | `{'uploaderId': 1}` | Standard |
| `conversation_read_states` | `user_conversation_unique_idx` | `{'userId': 1, 'conversationKey': 1}` | Unique Compound |

---

## REST API Reference

All endpoints except health probes, `/api/auth/*`, and `/ws/**` require authentication. State-changing requests authenticated via the `jwt` cookie require a matching `X-XSRF-TOKEN` header.

### Health & Readiness (`HealthController`)

| Method | Endpoint | Auth | Description |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/health/live` | Public | Liveness probe; returns `200 OK` with `status: "UP"` and UTC timestamp. |
| `GET` | `/api/health/ready`, `/api/health` | Public | Readiness probe; runs MongoDB `ping` and checks writable `FILE_UPLOAD_DIR`. Returns `503` if degraded. |

### Authentication (`AuthController` — `/api/auth`)

| Method | Endpoint | Auth | Description |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/auth/csrf` | Public | Issues/refreshes `XSRF-TOKEN` cookie and returns `{ "token": "..." }` with `Cache-Control: no-store`. |
| `POST` | `/api/auth/signup` | Public | Registers a user (`email`, `password`). Rate-limited by IP (`429`). Returns `201 Created` + HttpOnly `jwt` cookie, or `409 Conflict` on duplicate email. |
| `POST` | `/api/auth/login` | Public | Authenticates credentials with sliding-window IP & IP+email rate limiting (`429`) and constant-time dummy BCrypt check on unknown email (`401`). Sets HttpOnly `jwt` cookie. |
| `POST` | `/api/auth/logout` | Public | Clears the `jwt` cookie (`maxAge=0`). |

### User Profile & Preferences (`UserController` — `/api/user`)

| Method | Endpoint | Auth | Description |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/user/info` | Authenticated | Returns current `UserInfoResponse` including `blockedUsers` and `mutedConversations`. |
| `POST` | `/api/user/update-profile` | Authenticated | Updates `firstname`, `lastname`, `color`, sets `profileSetup=true`, and validates `image` (base64 data URL `<= 2MB`, `uploads/files/...`, or `https://res.cloudinary.com/...`). |
| `DELETE` | `/api/user/remove-profileImage` | Authenticated | Clears the user's profile image. |
| `POST` | `/api/user/block/{targetUserId}` | Authenticated | Adds `targetUserId` to `blockedUsers`. |
| `POST` | `/api/user/unblock/{targetUserId}` | Authenticated | Removes `targetUserId` from `blockedUsers`. |
| `POST` | `/api/user/mute` | Authenticated | Toggles mute state for `{ conversationKey, muted }`. |

### Contacts (`ContactController` — `/api/contacts`)

| Method | Endpoint | Auth | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/contacts/search?limit=50` | Authenticated | Case-insensitive regex search (escaped with `Pattern.quote`) across `firstname`, `lastname`, `email` excluding current user (`limit` clamped `1..100`). |
| `GET` | `/api/contacts/get-all-contacts?page=0&limit=50` | Authenticated | Paginated user directory excluding current user. |
| `GET` | `/api/contacts/dm-list?limit=100` | Authenticated | MongoDB aggregation pipeline returning recent DM contacts sorted by latest message, with `lastMessage` preview and `unreadCount`. |
| `POST` | `/api/contacts/find-user` | Authenticated | Looks up a `UserDTO` by `{ userId }` or `{ id }`. |

### Messages & Read State (`MessageController` — `/api/messages`)

| Method | Endpoint | Auth | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/messages/get-messages` | Authenticated | Direct message history for `{ id, cursor, limit, paginated }`. Returns `{ messages, nextCursor, hasMore }` when paginated (or raw list for legacy callers). |
| `POST` | `/api/messages/mark-read` | Authenticated | Upserts `ConversationReadState` for `{ chatType, targetId }` (`contact` or `channel`) with current `Instant`. |
| `GET` | `/api/messages/shared-files?chatType=...&targetId=...` | Authenticated | Returns up to 100 `file` messages shared in the DM or channel (verifies channel membership). |

### Channels (`ChannelController` — `/api/channels`)

| Method | Endpoint | Auth | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/channels/create-channel` | Authenticated | Creates a channel with validated member IDs (auto-includes creator as admin/member), persists a `system` message, and notifies members via `/queue/channels` & `/queue/channel-messages`. |
| `POST` | `/api/channels/{channelId}/add-members` | Authenticated | Adds new members (caller must be a member), persists a `system` message, and pushes updates over STOMP. |
| `POST` | `/api/channels/{channelId}/leave` | Authenticated | Removes caller from channel; transfers admin if needed or deletes channel if empty; broadcasts `system` message to remaining members. |
| `GET` | `/api/channels/user-channels` | Authenticated | Indexed query (`channel_admin_idx`, `channel_members_idx`) enriched with latest message summary and `unreadCount`. |
| `GET` | `/api/channels/get-channel-messages/{channelId}?cursor=...&limit=50&paginated=true` | Authenticated | Cursor-paginated channel history after verifying membership (`403` otherwise). |

### Attachments & Downloads (`FileController`)

| Method | Endpoint | Auth | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/messages/upload-file` | Authenticated | Multipart upload (`file`, optional `recipientId` or `channelId`, max 20MB). Validates extension + magic bytes, stores locally or on Cloudinary, saves `Attachment` metadata. |
| `GET` | `/uploads/files/{dateDir}/{fileName}`<br>`/api/messages/file/{dateDir}/{fileName}`<br>`/api/messages/download-file?path=...` | Authenticated | Verifies sender/recipient/channel membership against `Message` and `Attachment` records. Streams local files with `nosniff` + safe `Content-Disposition`, or returns `302 Found` for authorized Cloudinary URLs. |

---

## WebSocket / STOMP Architecture

- **Endpoints**: `/ws` (SockJS fallback enabled) and raw `/ws` WebSocket (`WebSocketConfig`).
- **Transport Limits**: `messageSizeLimit = 64 KB`, `sendBufferSizeLimit = 512 KB`, `sendTimeLimit = 15,000 ms`, configurable heartbeats (`WEBSOCKET_HEARTBEAT_MS`, default `10000 ms`).
- **Session Tracking**: `WebSocketEventListener` updates `WebSocketSessionManager` on `SessionConnectedEvent` and `SessionDisconnectEvent` to support multi-tab/multi-session presence.

| Direction | Destination | Payload / Purpose |
| :--- | :--- | :--- |
| Client -> Server | `/app/chat.sendMessage` | `DirectMessageRequest` (`recipient`, `messageType`, `content`/`fileUrl`, `clientMessageId`). |
| Client -> Server | `/app/chat.sendChannelMessage` | `ChannelMessage` (`channelId`, `messageType`, `content`/`fileUrl`, `clientMessageId`). |
| Client -> Server | `/app/chat.addUser` | Optional presence/join notification frame. |
| Server -> User | `/user/queue/messages` | Delivered `MessageResponseDTO` for direct messages (sent to recipient and sender). |
| Server -> User | `/user/queue/channel-messages` | Delivered `MessageResponseDTO` for channel messages & system events. |
| Server -> User | `/user/queue/channels` | `ChannelResponseDTO` updates when a channel is created or membership changes. |
| Server -> User | `/user/queue/ack` | `MessageAckDTO` (`DELIVERED` or `FAILED` keyed by `clientMessageId`). |
| Server -> User | `/user/queue/errors` | `ErrorResponse` from `@MessageExceptionHandler`. |
| Server -> Topic | `/topic/channel/{channelId}` | Channel broadcast topic (membership verified on `SUBSCRIBE`). |

---

## Security Mechanisms

### JWT & Startup Secret Validation (`JwtUtil`)

- `JWT_SECRET` is mandatory at startup (`@PostConstruct`). The application refuses to start if it is blank, shorter than 32 bytes, or contains known placeholder strings.
- A 256-bit HMAC key is derived from `JWT_SECRET` using SHA-256.
- Tokens carry `subject=email`, `userId`, and `email` claims and expire after `JWT_EXPIRATION_MS` (default `86400000` ms / 24 hours).

### Cookie Auth & CSRF (`SecurityConfig`)

- `AuthController` issues the JWT in an `HttpOnly` cookie (`jwt`) with configurable `COOKIE_SECURE` and `COOKIE_SAME_SITE`.
- CSRF uses `CookieCsrfTokenRepository.withHttpOnlyFalse()` (`XSRF-TOKEN` cookie) and `CsrfTokenRequestAttributeHandler` (raw token matching for SPAs).
- `csrfProtectionMatcher` enforces CSRF on all non-safe HTTP methods except `/ws/**` and stateless API calls using `Authorization: Bearer <token>` without a `jwt` cookie.

### WebSocket Authentication & Subscription Authorization

- `JwtHandshakeInterceptor` extracts and validates JWT credentials during the HTTP upgrade handshake.
- `StompAuthChannelInterceptor` rejects unauthenticated `CONNECT` frames (with no insecure username-header fallback), blocks `/topic/public*`, blocks cross-user `/user/{otherId}/queue/*` subscriptions, and verifies MongoDB channel membership before allowing `/topic/channel/{channelId}` subscriptions.

### File Upload Validation & Storage (`FileValidationService`, `CloudinaryStorageService`, `FileController`)

- **Validation**: Sanitizes filenames, enforces a 23-extension allowlist (images: `png`, `jpg`, `jpeg`, `gif`, `webp`; documents: `pdf`, `txt`, `csv`, `md`, `json`, `doc`, `docx`, `xls`, `xlsx`, `ppt`, `pptx`, `zip`; media: `mp3`, `wav`, `ogg`, `mp4`, `m4a`, `webm`), excludes SVG/HTML/JS/executables, and inspects the first 4096 bytes for binary magic-byte signatures or executable headers (`MZ`, `ELF`, `Mach-O`, `#!`).
- **Storage**:
  - `STORAGE_PROVIDER=local` (default): Writes files to `${FILE_UPLOAD_DIR}/{epochMillis}/{uuid}_{sanitizedName}`.
  - `STORAGE_PROVIDER=cloudinary`: Uploads via `CloudinaryStorageService` using SHA-1 signed multipart POSTs to `https://api.cloudinary.com/v1_1/{cloudName}/auto/upload`.
- **Access Control**: `WebMvcConfig` intentionally does **not** expose `/uploads/files/**` as static resources. All downloads pass through `FileController.serveFile`, which checks `Message` and `Attachment` authorization before streaming local files or issuing an authorized `302 Found` redirect to Cloudinary.

---

## Configuration & Environment Variables

See `src/main/resources/application.properties` and the root [`.env.example`](../.env.example).

| Variable | Property | Default | Description |
| :--- | :--- | :--- | :--- |
| `PORT` | `server.port` | `8080` | HTTP server port |
| `MONGODB_CONNECTION_STRING` | `spring.data.mongodb.uri` | `mongodb://localhost:27017/chat_app` | MongoDB connection URI |
| `MONGODB_NAME` | `spring.data.mongodb.database` | `chat_app` | Target MongoDB database name |
| `JWT_SECRET` | `jwt.secret` | *(Required)* | Signing secret (min 32 bytes, no placeholders) |
| `JWT_EXPIRATION_MS` | `jwt.expiration-ms` | `86400000` | Token lifetime in milliseconds |
| `COOKIE_SECURE` | `jwt.cookie-secure` | `false` | Set `true` in HTTPS production |
| `COOKIE_SAME_SITE` | `jwt.cookie-same-site` | `Lax` | `SameSite` policy for `jwt` and `XSRF-TOKEN` cookies |
| `FRONTEND_URL` | `cors.allowed-origins` | `http://localhost:5173` | Comma-separated allowed CORS and WebSocket origins |
| `TRUST_FORWARDED_HEADERS` | `security.trust-forwarded-headers` | `true` | Honor `X-Forwarded-For` / `X-Real-IP` behind Nginx |
| `LOGIN_RATE_LIMIT_MAX_ATTEMPTS` | `security.rate-limit.login.max-attempts` | `5` | Max failed logins per IP+email per window |
| `LOGIN_RATE_LIMIT_MAX_IP_ATTEMPTS` | `security.rate-limit.login.max-ip-attempts` | `20` | Max failed logins per IP per window |
| `SIGNUP_RATE_LIMIT_MAX_IP_ATTEMPTS` | `security.rate-limit.signup.max-ip-attempts` | `10` | Max signups per IP per window |
| `RATE_LIMIT_WINDOW_MS` | `security.rate-limit.window-ms` | `900000` | Rate-limit sliding window (15 min) |
| `WEBSOCKET_HEARTBEAT_MS` | `websocket.heartbeat-ms` | `10000` | STOMP broker heartbeat interval |
| `STORAGE_PROVIDER` | `storage.provider` | `local` | `local` (disk) or `cloudinary` |
| `FILE_UPLOAD_DIR` | `file.upload-dir` | `uploads/files` | Local attachment storage directory |
| `CLOUDINARY_CLOUD_NAME` | `cloudinary.cloud-name` | `""` | Cloudinary cloud name (when `STORAGE_PROVIDER=cloudinary`) |
| `CLOUDINARY_API_KEY` | `cloudinary.api-key` | `""` | Cloudinary API key |
| `CLOUDINARY_API_SECRET` | `cloudinary.api-secret` | `""` | Cloudinary API secret |
| `CLOUDINARY_FOLDER` | `cloudinary.folder` | `kasina` | Target folder in Cloudinary |

---

## Local Development & Testing

### Prerequisites
- Java 17+ JDK
- MongoDB 7 running on `localhost:27017`

### Run Locally

Linux / macOS:
```bash
cd backend
export JWT_SECRET="local-development-secret-key-at-least-32-characters"
export FRONTEND_URL="http://localhost:5173"
./mvnw spring-boot:run
```

Windows PowerShell:
```powershell
cd backend
$env:JWT_SECRET="local-development-secret-key-at-least-32-characters"
$env:FRONTEND_URL="http://localhost:5173"
.\mvnw.cmd spring-boot:run
```

### Run Tests

```bash
cd backend
./mvnw test -B
```

On Windows PowerShell, set `JWT_SECRET` if running outside an environment that provides it, and run `.\mvnw.cmd test -B`.

---

## Docker & Deployment Considerations

`backend/Dockerfile` uses a multi-stage build (`maven:3.9.9-eclipse-temurin-17-alpine` -> `eclipse-temurin:17-jre-alpine`):
- Runs as a non-root user (`appuser:appgroup`).
- Pre-creates `/app/uploads/files` (mounted as `upload_data` in `docker-compose.yml`).
- Configures a Docker `HEALTHCHECK` against `http://127.0.0.1:8080/api/health/ready`.
- When running behind Nginx or a TLS-terminating reverse proxy, keep `TRUST_FORWARDED_HEADERS=true` and set `COOKIE_SECURE=true` over HTTPS. If deploying multiple backend replicas, configure `STORAGE_PROVIDER=cloudinary` (since `local` disk storage is per-container) and note that `WebSocketSessionManager` and `LoginRateLimiter` are in-memory per instance.

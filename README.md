# Kasina — Real-Time Messaging Platform

Kasina is a full-stack, real-time messaging platform built with **Spring Boot 3.4 (Java 17)**, **React 18 + Vite**, **Zustand**, and **MongoDB**. It provides authenticated 1-to-1 direct messaging, group channels, unread state tracking, user blocking and conversation muting, and access-controlled file sharing behind an **Nginx** reverse proxy.

---

## Key Features

- **Real-Time Direct & Channel Messaging**: Low-latency messaging over STOMP/SockJS with heartbeats, optimistic UI updates, server-side idempotency (`clientMessageId`), delivery acknowledgements (`DELIVERED` / `FAILED`), and automatic retry with offline outbox queueing.
- **Channel Management**: Create group channels, add members, leave channels (with automatic admin transfer or cleanup), and receive real-time system notifications and channel list updates.
- **Unread Counts & Read State**: Server-persisted per-conversation read timestamps (`conversation_read_states`) with real-time unread badge synchronization and desktop notifications (`Notification` API).
- **Privacy & Moderation Controls**: User blocking (enforced on direct message delivery) and per-conversation notification muting.
- **Access-Controlled File Sharing**: Up to 20 MB attachments validated via extension allowlist and 4 KB binary magic-byte inspection; served only to authorized conversation/channel participants via local disk storage (default) or optional Cloudinary storage.
- **Cursor-Based Pagination**: Keyset pagination (`(timestamps, _id)`) for both direct and channel histories with scroll-position preservation and `AbortController` race-condition guards.
- **Defense-in-Depth Security**: HttpOnly JWT cookies, SPA double-submit CSRF protection, sliding-window auth rate limiting (`429` + `Retry-After`), constant-time login fallback, mandatory `JWT_SECRET` validation, and strict STOMP subscription authorization.

---

## Technology Stack

| Layer | Technologies |
| :--- | :--- |
| **Frontend** | React 18.3, Vite 5.4, React Router 6, Zustand 5, Tailwind CSS 3.4, Radix UI, Axios, `sockjs-client`, `stompjs`, Sonner, Lucide React |
| **Backend** | Java 17, Spring Boot 3.4.0, Spring Security, Spring Data MongoDB, Spring WebSocket (STOMP), JJWT 0.11.2, Jakarta Validation |
| **Database** | MongoDB 7.0 (indexed collections, `@DBRef`, aggregation pipelines) |
| **Storage** | Local filesystem (`uploads/files`, default) or Cloudinary REST API (`STORAGE_PROVIDER=cloudinary`) |
| **Infrastructure** | Docker, Docker Compose, Nginx 1.27 (reverse proxy, gzip, security headers), Vercel SPA rewrite config, GitHub Actions CI |

---

## System Architecture

In Docker Compose, all client traffic enters through the **Nginx** reverse proxy on `kasina-edge`, while **MongoDB** is isolated on an internal-only `kasina-internal` network with no host port exposure. During local development, Vite's dev server proxies `/api`, `/uploads`, and `/ws` directly to Spring Boot on port `8080`.

```mermaid
flowchart LR
    Client["Browser<br/>React 18 SPA · Zustand · STOMP/SockJS"]

    subgraph Edge["Docker Network: kasina-edge (or Vite Dev Proxy)"]
        Nginx["Nginx Reverse Proxy<br/>Static SPA · Gzip · CSP<br/>/api/* · /uploads/* · /ws"]
    end

    subgraph App["Application Tier"]
        Backend["Spring Boot 3.4 Backend<br/>Security · CSRF · Rate Limiter<br/>STOMP Broker · File Validation"]
    end

    subgraph Internal["Docker Network: kasina-internal"]
        Mongo["MongoDB 7.0<br/>users · messages · channels<br/>attachments · conversation_read_states"]
    end

    subgraph Storage["Attachment Storage"]
        LocalDisk["Local Disk Volume<br/>(STORAGE_PROVIDER=local)"]
        Cloudinary["Cloudinary API<br/>(STORAGE_PROVIDER=cloudinary)"]
    end

    Client -- "HTTP/HTTPS & WebSocket (/ws)" --> Nginx
    Nginx -- "Proxy /api/*, /uploads/*, /ws" --> Backend
    Backend -- "Spring Data MongoDB" --> Mongo
    Backend -- "Default" --> LocalDisk
    Backend -. "Optional HTTPS Upload / 302 Download" .-> Cloudinary
```

### Component Communication

- **REST API (`/api/*`)**: Handled by `apiClient` (Axios with `withCredentials: true`). Mutating requests automatically fetch and attach a single `X-XSRF-TOKEN` header from `GET /api/auth/csrf` and retry once on `403`.
- **WebSocket / STOMP (`/ws`)**: `createReliableSocketManager` connects over SockJS using the HttpOnly `jwt` cookie, subscribes to `/user/queue/*` destinations, and reconciles optimistic messages with server broadcasts and `/user/queue/ack` frames.
- **Attachments (`/api/messages/upload-file`, `/uploads/files/*`, `/api/messages/download-file`)**: Multipart uploads are validated by `FileValidationService` and persisted via local disk or `CloudinaryStorageService`, with every download authorized by `FileController`.

---

## Real-Time Messaging & WebSocket Flows

### 1. WebSocket Connection & Authentication

```mermaid
sequenceDiagram
    autonumber
    participant C as Browser (SocketProvider)
    participant N as Nginx / Vite Proxy
    participant H as JwtHandshakeInterceptor
    participant S as StompAuthChannelInterceptor
    participant M as WebSocketSessionManager

    C->>N: GET /ws/info & WebSocket Upgrade (HttpOnly jwt cookie)
    N->>H: Forward handshake request
    H->>H: Extract & validate JWT signature
    alt Invalid or expired JWT
        H-->>C: 401 Unauthorized (reject handshake)
    else Valid JWT (or deferred to STOMP CONNECT)
        H->>H: Store verified UserPrincipal in session attributes
        H-->>C: 101 Switching Protocols
    end

    C->>S: STOMP CONNECT
    S->>S: Resolve UserPrincipal from STOMP token or handshake
    S-->>C: STOMP CONNECTED (or AccessDeniedException)
    S->>M: SessionConnectedEvent -> addSession(userId, sessionId)

    C->>S: STOMP SUBSCRIBE (/user/queue/messages, /user/queue/channel-messages, /user/queue/channels, /user/queue/ack, /user/queue/errors)
    S->>S: Verify user owns queue (and channel membership for /topic/channel/*)
```

### 2. Sending & Acknowledging a Message

```mermaid
sequenceDiagram
    autonumber
    participant C as Sender Browser (Zustand + Outbox)
    participant S as StompAuthChannelInterceptor
    participant WC as WebSocketController
    participant WS as WebSocketService
    participant DB as MongoDB
    participant R as Recipient Browser

    C->>C: Generate clientMessageId, enqueue optimistic message (status: pending)
    C->>S: STOMP SEND /app/chat.sendMessage or /app/chat.sendChannelMessage
    S->>WC: Verify authenticated Principal
    WC->>WC: Override sender with Principal.getName()
    WC->>WS: sendMessage(...) / sendChannelMessage(...)
    WS->>DB: Check idempotency (sender + clientMessageId), block rules / channel membership
    WS->>DB: Save Message (+ update Channel.updatedAt if channel)
    WS->>R: Push MessageResponseDTO to /user/queue/messages (or /user/queue/channel-messages)
    WS->>C: Push MessageResponseDTO to sender queue
    WS->>C: Push MessageAckDTO (DELIVERED) to /user/queue/ack
    C->>C: Remove from pendingOutbox, mark status: sent
```

---

## Project Structure

```text
Kasina/
├── .env.example                 # Environment variable template (runtime & build-time)
├── .github/workflows/ci.yml     # GitHub Actions CI (backend Maven tests, frontend lint/test/build)
├── docker-compose.yml           # Multi-container stack (mongodb, backend, frontend/nginx)
├── README.md                    # Project overview and architecture (this file)
├── backend/                     # Spring Boot 3.4 API & STOMP WebSocket server
│   ├── Dockerfile
│   ├── pom.xml
│   ├── README.md                # Detailed backend, UML, MongoDB, and API documentation
│   └── src/
└── frontend/                    # React 18 + Vite SPA & Nginx reverse proxy config
    ├── Dockerfile
    ├── nginx.conf
    ├── vercel.json
    ├── README.md                # Detailed frontend, Zustand, CSRF, and socket documentation
    └── src/
```

For deep-dive implementation details, see:
- [Backend Documentation](backend/README.md) — UML class diagram, MongoDB ER diagram & indexes, full REST & STOMP reference, security internals.
- [Frontend Documentation](frontend/README.md) — Zustand slices, CSRF interceptor, reliable socket outbox, pagination, and deployment configs.

---

## Prerequisites

- **Docker Deployment**: Docker Engine and Docker Compose v2
- **Local Development**:
  - Java 17+ JDK
  - Node.js 20+ and npm
  - MongoDB 7.0 running on `localhost:27017`

---

## Quick Start: Docker Compose

1. Create `.env` from the template and replace all placeholder secrets:

   ```bash
   cp .env.example .env
   ```

   At minimum, set `MONGO_ROOT_USERNAME`, `MONGO_ROOT_PASSWORD`, `JWT_SECRET` (at least 32 random characters), and `FRONTEND_URL` (e.g., `http://localhost:3000`).

2. Build and start all services:

   ```bash
   docker compose up -d --build
   ```

3. Verify service health and access Kasina at `http://localhost:${APP_PORT:-3000}`:

   ```bash
   docker compose ps
   docker compose logs -f
   ```

   To stop the stack while preserving `mongo_data` and `upload_data` volumes:

   ```bash
   docker compose down
   ```

> **HTTPS Production Note**: Terminate TLS at an edge load balancer or reverse proxy, set `COOKIE_SECURE=true`, and set `FRONTEND_URL` to your `https://` origin.

---

## Local Development Setup

### 1. Start the Backend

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

### 2. Start the Frontend

```bash
cd frontend
npm ci
npm run dev
```

Vite starts on `http://localhost:5173` and proxies `/api`, `/uploads`, and `/ws` to `http://localhost:8080`.

---

## Environment Configuration Reference

Variables are split between **backend/Docker runtime** configuration and **frontend build-time** Vite variables. See [`.env.example`](.env.example) for the complete template.

### Backend & Infrastructure (Runtime)

| Variable | Description | Default |
| :--- | :--- | :--- |
| `APP_PORT` | Host port exposed by Nginx in Docker Compose | `3000` |
| `MONGO_ROOT_USERNAME` | MongoDB root username (Docker Compose) | *(Required in Docker)* |
| `MONGO_ROOT_PASSWORD` | MongoDB root password (Docker Compose) | *(Required in Docker)* |
| `MONGODB_NAME` | MongoDB database name | `chat_app` |
| `MONGODB_CONNECTION_STRING` | MongoDB URI for local non-Docker backend runs | `mongodb://localhost:27017/chat_app` |
| `PORT` | Spring Boot HTTP port | `8080` |
| `JWT_SECRET` | HMAC signing secret (min 32 bytes; no default fallback) | *(Required)* |
| `JWT_EXPIRATION_MS` | JWT validity duration in milliseconds | `86400000` (24h) |
| `FRONTEND_URL` | Comma-separated allowed CORS & WebSocket origins | `http://localhost:5173` |
| `COOKIE_SECURE` | Set `true` over HTTPS in production | `false` |
| `COOKIE_SAME_SITE` | `SameSite` attribute for `jwt` and `XSRF-TOKEN` cookies | `Lax` |
| `TRUST_FORWARDED_HEADERS` | Honor `X-Forwarded-For` / `X-Real-IP` behind Nginx | `true` |
| `LOGIN_RATE_LIMIT_MAX_ATTEMPTS` | Max failed logins per IP+email per window | `5` |
| `LOGIN_RATE_LIMIT_MAX_IP_ATTEMPTS` | Max failed logins per IP per window | `20` |
| `SIGNUP_RATE_LIMIT_MAX_IP_ATTEMPTS` | Max signups per IP per window | `10` |
| `RATE_LIMIT_WINDOW_MS` | Sliding rate-limit window in milliseconds | `900000` (15m) |
| `WEBSOCKET_HEARTBEAT_MS` | STOMP broker heartbeat interval in milliseconds | `10000` |
| `STORAGE_PROVIDER` | Attachment storage backend: `local` (default) or `cloudinary` | `local` |
| `FILE_UPLOAD_DIR` | Local directory for private attachments (`local` mode) | `uploads/files` |
| `CLOUDINARY_CLOUD_NAME` | Cloudinary cloud name (when `STORAGE_PROVIDER=cloudinary`) | `""` |
| `CLOUDINARY_API_KEY` | Cloudinary API key (when `STORAGE_PROVIDER=cloudinary`) | `""` |
| `CLOUDINARY_API_SECRET` | Cloudinary API secret (when `STORAGE_PROVIDER=cloudinary`) | `""` |
| `CLOUDINARY_FOLDER` | Target Cloudinary folder | `kasina` |

### Frontend (Build-Time / Dev Proxy)

| Variable | Description | Default |
| :--- | :--- | :--- |
| `VITE_SERVER_URL` | API base URL baked into the bundle (empty for same-origin proxy) | `""` |
| `VITE_SOCKET_URL` | STOMP/SockJS endpoint baked into the bundle | `/ws` |
| `VITE_DEV_PROXY_TARGET` | Backend target for Vite dev server proxy only | `http://localhost:8080` |

---

## Security Architecture

- **Stateless JWT + HttpOnly Cookie**: `AuthController` issues signed JWTs in an `HttpOnly` cookie (`jwt`); `JwtUtil` enforces a >= 32-byte non-placeholder `JWT_SECRET` at startup.
- **Double-Submit Cookie CSRF**: `SecurityConfig` pairs an `XSRF-TOKEN` cookie with `X-XSRF-TOKEN` header validation on cookie-authenticated mutations.
- **Abuse & Enumeration Protections**: `LoginRateLimiter` enforces sliding-window limits on login and signup (`429 Too Many Requests`), while unknown emails execute a dummy BCrypt check to minimize timing discrepancies.
- **WebSocket & Attachment ACLs**: `StompAuthChannelInterceptor` verifies JWT identity on `CONNECT` and channel membership on `SUBSCRIBE`; `FileValidationService` + `FileController` validate magic bytes and enforce per-conversation/channel authorization on every download.

---

## Testing & CI

The [CI workflow](.github/workflows/ci.yml) runs backend and frontend verification on every push and pull request to `main` / `master`.

```bash
# Backend unit, security, and WebSocket tests
cd backend
./mvnw test -B        # On Windows PowerShell: .\mvnw.cmd test -B

# Frontend lint, unit tests, and production build
cd frontend
npm ci
npm run lint
npm test
npm run build
```

---

## Contributing & License

- **Contributing**: Fork the repository, create a feature branch from `main`, ensure all backend (`./mvnw test -B`) and frontend (`npm run lint && npm test && npm run build`) checks pass, and open a pull request.
- **License**: No license file is currently present in this repository.

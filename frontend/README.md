# Kasina Frontend

The Kasina frontend is a React 18 single-page application (SPA) built with Vite, Zustand, Tailwind CSS, Axios, and STOMP over SockJS. It delivers real-time 1-to-1 direct messaging, group channels, unread tracking, desktop notifications, profile management, and access-controlled file transfers.

For monorepo overview, Docker Compose deployment, and backend API details, see the [root README](../README.md) and [backend README](../backend/README.md).

---

## Technology Stack

| Category | Technology / Library | Purpose |
| :--- | :--- | :--- |
| UI Framework | React 18.3.1, React Router DOM 6.28.0 | Component UI, client-side routing (`/auth`, `/chat`, `/profile`) |
| Build Tool | Vite 5.4.10 | Fast HMR dev server with `/api`, `/uploads`, `/ws` proxy and production bundling |
| State Management | Zustand 5.0.1 | Global store (`auth-slice`, `chat-slice`) with optimistic outbox and race-condition guards |
| Networking | Axios 1.7.7 | Credentialed REST client with automatic CSRF token fetch & 403 retry |
| Real-Time | `sockjs-client` 1.6.1, `stompjs` 2.3.3 | STOMP over SockJS WebSocket client wrapped by `createReliableSocketManager` |
| Styling & UI | Tailwind CSS 3.4.15, Radix UI, Lucide React, Sonner | Dark-mode responsive layout, accessible primitives, icons, toast notifications |
| Media & Formatting | `browser-image-compression`, `emoji-picker-react`, `moment` | Client-side avatar compression, emoji picker, relative & divider timestamps |
| Testing & Linting | Node.js built-in test runner (`node --test`), ESLint 9 | Unit tests for Zustand slice, CSRF client, and socket reliability |

---

## Folder Structure

```text
frontend/
├── Dockerfile                  # Multi-stage Node 20 -> Nginx 1.27 Alpine image
├── nginx.conf                  # Production SPA serving, gzip, CSP headers, and backend proxy
├── vercel.json                 # SPA rewrite rule for Vercel deployments
├── vite.config.js              # Dev proxy (/api, /uploads, /ws) and Node globals polyfill
├── package.json
├── test/
│   ├── api-client-csrf.test.mjs
│   ├── chat-slice.test.mjs
│   ├── conversation-switching.test.mjs
│   └── socket-manager.test.mjs
└── src/
    ├── App.jsx                 # Session bootstrap (/api/user/info) and route guards
    ├── main.jsx                # React root + SocketProvider + Toaster
    ├── context/
    │   └── SocketContext.jsx   # Bridges createReliableSocketManager with Zustand & UI
    ├── lib/
    │   ├── api-client.js       # Axios instance, CSRF double-submit interceptor, error extraction
    │   ├── socket-manager.js   # Framework-agnostic STOMP reliability & outbox controller
    │   ├── notifications.js    # Browser Notification API integration with mute & focus checks
    │   └── utils.js            # Display name, date divider, and Tailwind class helpers
    ├── store/
    │   ├── index.js            # Combined Zustand store (useAppStore)
    │   └── slices/
    │       ├── auth-slice.js   # userInfo state
    │       └── chat-slice.js   # Conversations, pagination, outbox, unread counts, UI flags
    ├── utils/
    │   └── constants.js        # Env-resolved HOST, SOCKET_URL, and API route constants
    ├── components/
    │   ├── contact-list.jsx    # DM and channel sidebar list items with unread badges
    │   ├── kasina-logo.jsx
    │   ├── user-avatar.jsx
    │   └── ui/                 # Radix-based UI primitives (dialog, tabs, tooltip, etc.)
    └── pages/
        ├── auth/index.jsx      # Login & signup tabs
        ├── profile/index.jsx   # Profile setup & avatar upload/compression
        └── chat/
            ├── index.jsx       # Responsive two-pane workspace + transfer progress toast
            └── component/
                ├── contact-container/      # Sidebar, profile footer, New DM, Create Channel
                ├── empty-chat-container/   # Empty state when no conversation is selected
                └── chat-container/         # Header, MessageContainer, MessageBar, ChatInfoPanel
```

---

## Application Architecture & Routing

### Authentication & Protected Routing (`src/App.jsx`)

- On mount, when `userInfo === undefined`, `App.jsx` calls `GET /api/user/info` using `apiClient`.
- **`PrivateRoute`**: Renders `/chat` and `/profile` only when `userInfo != null`; otherwise redirects to `/auth`.
- **`AuthRoute`**: Redirects authenticated users away from `/auth` to `/chat`.
- **Profile Gate**: `pages/chat/index.jsx` checks `userInfo.profileSetup` and redirects incomplete profiles to `/profile`.
- **Session Expiry**: `setUnauthorizedHandler` registers a callback on `apiClient` that clears chat state (`resetChatState()`) and sets `userInfo` to `null` upon `401` responses from non-auth endpoints.

### Responsive Interface (`src/pages/chat/index.jsx`)

- Uses a full-viewport (`h-dvh w-screen`) flex layout.
- On mobile (`< md`), the sidebar (`ContactContainer`) is shown when `selectedChatType` is unset and hidden once a conversation is active; `ChatContainer` fills the viewport.
- On desktop (`md+`), the sidebar (`300px`–`340px`), main conversation pane, and optional `ChatInfoPanel` render side by side.

---

## State Management (`src/store/`)

`useAppStore` (`src/store/index.js`) merges two Zustand slices:

- **`auth-slice.js`**: Holds `userInfo` (`undefined` while loading, `null` when unauthenticated, or the user object) and `setUserInfo`.
- **`chat-slice.js`**:
  - **Active conversation**: `selectedChatType`, `selectedChatData`, `activeConversationKey` (`contact:{id}` or `channel:{id}`), `selectedChatMessages`, `messagesLoading`, `messagesError`.
  - **Pagination**: `loadingOlderMessages`, `hasMoreMessages`, `nextCursor`.
  - **Reliability & Outbox**: `pendingOutbox` (map keyed by `clientMessageId`), `connectionStatus` (`disconnected` | `connecting` | `connected` | `reconnecting`).
  - **Sidebar & Unreads**: `directMessagesContacts`, `channels`, `markConversationAsRead` (optimistically zeroes `unreadCount` and posts to `/api/messages/mark-read`).
  - **Race-Condition Guards**: `setConversationMessages`, `prependOlderMessages`, `setMessagesLoading`, and `setMessagesError` verify `conversationKey === get().activeConversationKey` before committing state, preventing stale responses from overwriting newly selected chats.
  - **Deduplication**: `mergeUniqueMessages` reconciles optimistic messages with server responses by `id` and `clientMessageId`, keeping messages sorted chronologically.

---

## API Client & CSRF Handling (`src/lib/api-client.js`)

- Configured with `withCredentials: true` and `timeout: 30000` so the HttpOnly `jwt` cookie is sent automatically.
- **CSRF Double-Submit Flow**:
  - Axios's built-in `xsrfCookieName`/`xsrfHeaderName` are disabled (`null`) to avoid duplicate headers across cross-origin deployments.
  - Before any mutating request (`POST`, `PUT`, `PATCH`, `DELETE`), the request interceptor calls `fetchCsrfToken()` (single-flight deduplicated `GET /api/auth/csrf`), caches the returned `token`, and sets a single `X-XSRF-TOKEN` header.
  - On `403` for a mutating request, the response interceptor clears the cached token, fetches a fresh CSRF token once (`_csrfRetried = true`), and retries the request.

---

## WebSocket / STOMP & Offline Outbox (`src/lib/socket-manager.js`, `src/context/SocketContext.jsx`)

`SocketProvider` initializes `createReliableSocketManager` whenever `userInfo?.id` is present and tears it down on logout/unmount:

- **Authentication**: Connects to `SOCKET_URL` via SockJS without passing insecure username headers; authentication relies on the HttpOnly `jwt` cookie validated during the handshake.
- **Subscriptions** (re-established cleanly on every connect):
  - `/user/queue/messages` (direct messages)
  - `/user/queue/channel-messages` (channel & system messages)
  - `/user/queue/channels` (new channels & membership updates)
  - `/user/queue/ack` (`DELIVERED` / `FAILED` acknowledgements)
  - `/user/queue/errors` (server validation/processing errors)
- **Optimistic Outbox & Retries**:
  - `send()` generates a `clientMessageId` (`crypto.randomUUID()`), invokes `onOptimisticMessage` (`status: "pending"`), and stores the frame in an in-memory `queue` `Map`.
  - If disconnected, `connect()` is triggered and `flushQueue()` transmits pending messages once connected.
  - Each in-flight message starts a `10000 ms` ACK timer; on timeout, it auto-retries up to `maxAutoRetries = 2` times before marking the message `failed` in the UI with a manual `retryMessage(clientMessageId)` action.
- **Reconnection & Recovery**:
  - Uses exponential backoff with jitter (`1000 ms` base up to `15000 ms` max), plus a `window` `"online"` listener.
  - Auth failures (`401` / `"authentication required"`) stop reconnection loops.
  - On reconnect, `onReconnected` increments `reconnectEpoch`, prompting `MessageContainer` to re-fetch the active conversation history and close any missed-message gap.

---

## Conversation History, Pagination & File Transfers

- **Cursor Pagination (`message-container/index.jsx`)**:
  - Fetches up to `50` messages per page via `POST /api/messages/get-messages` or `GET /api/channels/get-channel-messages/{channelId}` with `paginated: true` and an `AbortController` tied to the active conversation.
  - Scrolling near the top (`scrollTop < 120`) loads older pages via `nextCursor`; `useLayoutEffect` preserves the exact scroll offset after prepending.
- **File Uploads (`message-bar/index.jsx`)**:
  - Enforces a `20 MB` client-side limit and uploads via `POST /api/messages/upload-file` with `recipientId` or `channelId` and live `onUploadProgress` tracking, then sends a `messageType: "file"` STOMP message with the returned `filePath`.
- **File Downloads (`message-container/index.jsx`, `chat-info-panel/index.jsx`)**:
  - Inline image previews open in a lightbox modal; attachments download as `Blob`s via `apiClient.get(url, { responseType: "blob", withCredentials: !isExternalUrl })` with progress feedback.

---

## Environment Variables (Build-Time & Dev)

Vite embeds `VITE_*` variables into the static bundle at **build time** (`npm run build`).

| Variable | Default | Purpose |
| :--- | :--- | :--- |
| `VITE_SERVER_URL` | `""` (empty) | Backend API base URL. Leave empty for same-origin Nginx/Vite proxy; set to `https://api.example.com` for cross-origin deployments. |
| `VITE_SOCKET_URL` | `/ws` (or `${VITE_SERVER_URL}/ws`) | SockJS/STOMP endpoint URL. |
| `VITE_DEV_PROXY_TARGET` | `http://localhost:8080` | Dev-only target used by `vite.config.js` to proxy `/api`, `/uploads`, and `/ws`. |

---

## Local Development, Testing & Build

### Prerequisites
- Node.js 20+ and npm

### Commands

```bash
cd frontend
npm ci
npm run dev      # Starts Vite dev server on http://localhost:5173
npm run lint     # Runs ESLint
npm test         # Runs unit tests via Node's test runner (test/**/*.test.mjs)
npm run build    # Produces production bundle in dist/
```

---

## Deployment Configurations

- **Docker + Nginx (`frontend/Dockerfile`, `frontend/nginx.conf`)**: Builds the static bundle with `VITE_SERVER_URL=""` and `VITE_SOCKET_URL=/ws`, then serves it via `nginx:1.27-alpine` with gzip, immutable `/assets/` caching, security headers (`CSP`, `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`), and reverse proxies for `/api/`, `/uploads/`, and `/ws`.
- **Vercel (`frontend/vercel.json`)**: Configures a catch-all SPA rewrite (`/(.*) -> /index.html`) so client-side routes (`/chat`, `/profile`, `/auth`) resolve correctly on page reload. When deploying the frontend separately on Vercel, set `VITE_SERVER_URL` and `VITE_SOCKET_URL` to your backend origin and include the Vercel domain in the backend's `FRONTEND_URL` CORS list.

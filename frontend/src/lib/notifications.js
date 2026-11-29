import { getDisplayName } from "@/lib/utils";
import { formatMessagePreview } from "@/store/slices/chat-slice";

let permissionListenerAttached = false;

export function ensureNotificationPermission() {
  if (typeof window === "undefined" || !("Notification" in window)) {
    return;
  }
  if (Notification.permission !== "default") {
    return;
  }

  try {
    Notification.requestPermission().catch(() => {});
  } catch {
    // Ignore synchronous errors in older browsers
  }

  if (!permissionListenerAttached) {
    permissionListenerAttached = true;
    const requestOnGesture = () => {
      permissionListenerAttached = false;
      window.removeEventListener("pointerdown", requestOnGesture);
      window.removeEventListener("keydown", requestOnGesture);
      if ("Notification" in window && Notification.permission === "default") {
        Notification.requestPermission().catch(() => {});
      }
    };
    window.addEventListener("pointerdown", requestOnGesture, { once: true });
    window.addEventListener("keydown", requestOnGesture, { once: true });
  }
}

function truncatePreview(text, maxLength = 120) {
  if (!text) return "";
  const trimmed = String(text).trim();
  if (trimmed.length <= maxLength) return trimmed;
  return `${trimmed.slice(0, maxLength - 1)}…`;
}

export function showIncomingMessageNotification({
  message,
  store,
  onSelectConversation,
}) {
  if (!message || !store) return;

  const currentUserId = store.userInfo?.id;
  if (!currentUserId || message.sender === currentUserId) {
    return;
  }

  const isChannel = Boolean(message.channelId);
  const targetId = isChannel ? message.channelId : message.sender;
  const msgKey = targetId
    ? `${isChannel ? "channel" : "contact"}:${targetId}`
    : null;

  const mutedList = store.userInfo?.mutedConversations || [];
  if (msgKey && mutedList.includes(msgKey)) {
    return;
  }

  const isTabFocused =
    typeof document !== "undefined" &&
    document.visibilityState === "visible" &&
    typeof document.hasFocus === "function" &&
    document.hasFocus();

  if (msgKey && msgKey === store.activeConversationKey && isTabFocused) {
    return;
  }

  const body =
    truncatePreview(formatMessagePreview(message, currentUserId)) ||
    "Sent a new message";

  let title = message.senderName || "New message";
  let targetData = null;

  if (isChannel) {
    const channel = (store.channels || []).find(
      (c) => c && c.id === message.channelId
    );
    targetData = channel || { id: message.channelId };
    const channelName = channel?.name || "Channel";
    const senderLabel = message.senderName || "Someone";
    title = `#${channelName} · ${senderLabel}`;
  } else {
    const contact = (store.directMessagesContacts || []).find(
      (c) => c && c.id === message.sender
    );
    targetData = contact || {
      id: message.sender,
      firstname: message.senderName,
      color: message.color,
      image: message.image,
    };
    title = contact ? getDisplayName(contact, false) : message.senderName || "New message";
  }

  if (
    typeof window !== "undefined" &&
    "Notification" in window &&
    Notification.permission === "granted"
  ) {
    try {
      const notification = new Notification(title, {
        body,
        tag: msgKey || message.id || undefined,
        renotify: true,
      });

      notification.onclick = () => {
        try {
          window.focus();
          if (targetData && onSelectConversation) {
            onSelectConversation(isChannel ? "channel" : "contact", targetData);
          }
          notification.close();
        } catch {
          // Ignore focus/close errors
        }
      };
    } catch {
      // Ignore Notification constructor errors in restricted environments
    }
  }
}

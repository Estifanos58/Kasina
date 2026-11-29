import { Hash } from "lucide-react";
import { useAppStore } from "@/store";
import { cn, formatSidebarTime, getDisplayName } from "@/lib/utils";
import UserAvatar from "@/components/user-avatar";

function ContactList({ contacts, isChannel = false }) {
  const { selectedChatType, selectedChatData, selectConversation, userInfo } =
    useAppStore();
  const currentUserId = userInfo?.id;

  const handleClick = (contact) => {
    const nextType = isChannel ? "channel" : "contact";
    selectConversation(nextType, contact);
  };

  if (!contacts || contacts.length === 0) {
    return (
      <div className="px-4 py-3">
        <p className="text-xs text-zinc-500">
          {isChannel
            ? "No channels yet. Create one to start a group thread."
            : "No direct messages yet. Search above to start chatting."}
        </p>
      </div>
    );
  }

  return (
    <div className="space-y-0.5 px-2">
      {contacts.map((contact, index) => {
        const expectedType = isChannel ? "channel" : "contact";
        const isActive =
          selectedChatType === expectedType &&
          selectedChatData?.id === contact?.id;
        const displayName = getDisplayName(contact, isChannel);
        const timeLabel = formatSidebarTime(
          contact?.lastMessageTime || (isChannel ? contact?.updatedAt : null)
        );
        const memberCount =
          isChannel && Array.isArray(contact?.members)
            ? contact.members.length
            : null;
        const unreadCount = Number(contact?.unreadCount || 0);
        const hasUnread = unreadCount > 0 && !isActive;

        let subtitleText = "";
        if (contact?.lastMessage) {
          if (contact?.lastMessageType === "system") {
            subtitleText = contact.lastMessage;
          } else if (currentUserId && contact?.lastMessageSender === currentUserId) {
            subtitleText = `You: ${contact.lastMessage}`;
          } else if (isChannel && contact?.lastMessageSenderName) {
            subtitleText = `${contact.lastMessageSenderName}: ${contact.lastMessage}`;
          } else {
            subtitleText = contact.lastMessage;
          }
        } else if (!isChannel && contact?.email && displayName !== contact.email) {
          subtitleText = contact.email;
        } else if (isChannel && memberCount !== null) {
          subtitleText = `${memberCount} ${memberCount === 1 ? "member" : "members"}`;
        }

        return (
          <button
            type="button"
            key={contact?.id || index}
            onClick={() => handleClick(contact)}
            aria-current={isActive ? "page" : undefined}
            className={cn(
              "group relative w-full flex items-center gap-3 px-2.5 py-2 rounded-xl text-left transition-colors focus:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500/60",
              isActive
                ? "bg-white/[0.08] text-zinc-50"
                : "text-zinc-300 hover:bg-white/[0.04] hover:text-zinc-100"
            )}
          >
            {isActive && (
              <span className="absolute left-0 top-1/2 -translate-y-1/2 h-5 w-[3px] rounded-r-full bg-emerald-500" />
            )}

            {isChannel ? (
              <div
                className={cn(
                  "h-9 w-9 rounded-xl flex items-center justify-center shrink-0 border transition-colors",
                  isActive
                    ? "bg-emerald-500/15 border-emerald-500/30 text-emerald-300"
                    : "bg-white/[0.04] border-white/[0.07] text-zinc-400 group-hover:text-zinc-200"
                )}
              >
                <Hash className="h-4 w-4" />
              </div>
            ) : (
              <UserAvatar user={contact} size="sm" />
            )}

            <div className="flex-1 min-w-0">
              <div className="flex items-center justify-between gap-2">
                <span
                  className={cn(
                    "text-[13.5px] truncate leading-tight",
                    isActive || hasUnread
                      ? "font-semibold text-zinc-50"
                      : "font-medium"
                  )}
                >
                  {displayName}
                </span>
                {timeLabel && (
                  <span
                    className={cn(
                      "text-[11px] font-mono tabular-nums shrink-0",
                      hasUnread ? "text-emerald-400 font-medium" : "text-zinc-500"
                    )}
                  >
                    {timeLabel}
                  </span>
                )}
              </div>
              {(subtitleText || hasUnread) && (
                <div className="flex items-center justify-between gap-2 mt-0.5">
                  <p
                    className={cn(
                      "text-[11.5px] truncate leading-tight",
                      hasUnread ? "text-zinc-200 font-medium" : "text-zinc-500"
                    )}
                  >
                    {subtitleText}
                  </p>
                  {hasUnread && (
                    <span
                      aria-label={`${unreadCount} unread messages`}
                      className="inline-flex items-center justify-center min-w-[18px] h-[18px] px-1.5 rounded-full bg-emerald-500 text-[10.5px] font-semibold text-zinc-950 tabular-nums shrink-0"
                    >
                      {unreadCount > 99 ? "99+" : unreadCount}
                    </span>
                  )}
                </div>
              )}
            </div>
          </button>
        );
      })}
    </div>
  );
}

export default ContactList;

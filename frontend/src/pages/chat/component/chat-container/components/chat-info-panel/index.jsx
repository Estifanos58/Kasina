import { useEffect, useState } from "react";
import moment from "moment";
import {
  ArrowLeft,
  Ban,
  Bell,
  BellOff,
  Download,
  FileText,
  Hash,
  Loader2,
  LogOut,
  Shield,
  ShieldCheck,
  Users,
  X,
} from "lucide-react";
import { toast } from "sonner";
import { useAppStore } from "@/store";
import { apiClient, extractApiErrorMessage } from "@/lib/api-client";
import {
  BLOCK_USER_ROUTE,
  GET_SHARED_FILES_ROUTE,
  HOST,
  LEAVE_CHANNEL_ROUTE,
  MUTE_CONVERSATION_ROUTE,
  UNBLOCK_USER_ROUTE,
} from "@/utils/constants";
import { cn, getDisplayName } from "@/lib/utils";
import UserAvatar from "@/components/user-avatar";

const getFileName = (filePath) => {
  if (!filePath) return "Attachment";
  const raw = filePath.split("/").pop() || "Attachment";
  const stripped = raw.replace(
    /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}_/i,
    ""
  );
  try {
    return decodeURIComponent(stripped || raw);
  } catch {
    return stripped || raw;
  }
};

const getFileUrl = (url) => {
  if (!url) return "";
  if (url.startsWith("http://") || url.startsWith("https://")) return url;
  const cleanPath = url.startsWith("/") ? url : `/${url}`;
  if (!HOST) return cleanPath;
  const cleanHost = HOST.endsWith("/") ? HOST.slice(0, -1) : HOST;
  return `${cleanHost}${cleanPath}`;
};

const ChatInfoPanel = () => {
  const {
    selectedChatType,
    selectedChatData,
    activeConversationKey,
    userInfo,
    setShowChatInfo,
    removeChannel,
    updateUserBlockedList,
    updateUserMutedList,
  } = useAppStore();

  const [sharedFiles, setSharedFiles] = useState([]);
  const [loadingFiles, setLoadingFiles] = useState(false);
  const [muting, setMuting] = useState(false);
  const [blocking, setBlocking] = useState(false);
  const [leaving, setLeaving] = useState(false);

  const isChannel = selectedChatType === "channel";
  const title = getDisplayName(selectedChatData, isChannel);

  const mutedConversations = userInfo?.mutedConversations || [];
  const blockedUsers = userInfo?.blockedUsers || [];

  const isMuted = Boolean(
    activeConversationKey && mutedConversations.includes(activeConversationKey)
  );
  const isBlocked = Boolean(
    !isChannel &&
      selectedChatData?.id &&
      blockedUsers.includes(selectedChatData.id)
  );

  useEffect(() => {
    if (!selectedChatType || !selectedChatData?.id) return;

    const controller = new AbortController();
    const fetchFiles = async () => {
      setLoadingFiles(true);
      try {
        const response = await apiClient.get(GET_SHARED_FILES_ROUTE, {
          params: {
            chatType: selectedChatType,
            targetId: selectedChatData.id,
          },
          signal: controller.signal,
        });
        if (!controller.signal.aborted && Array.isArray(response.data)) {
          setSharedFiles(response.data);
        }
      } catch (err) {
        if (!controller.signal.aborted && err?.code !== "ERR_CANCELED") {
          setSharedFiles([]);
        }
      } finally {
        if (!controller.signal.aborted) {
          setLoadingFiles(false);
        }
      }
    };

    fetchFiles();
    return () => controller.abort();
  }, [selectedChatType, selectedChatData?.id]);

  const handleToggleMute = async () => {
    if (!activeConversationKey || muting) return;
    try {
      setMuting(true);
      const nextMuted = !isMuted;
      const response = await apiClient.post(MUTE_CONVERSATION_ROUTE, {
        conversationKey: activeConversationKey,
        muted: nextMuted,
      });
      if (response.data?.mutedConversations) {
        updateUserMutedList(response.data.mutedConversations);
      }
      toast.success(
        nextMuted ? "Notifications muted for this chat." : "Notifications enabled."
      );
    } catch (err) {
      toast.error(
        extractApiErrorMessage(err, "Failed to update notification settings.")
      );
    } finally {
      setMuting(false);
    }
  };

  const handleToggleBlock = async () => {
    if (isChannel || !selectedChatData?.id || blocking) return;
    try {
      setBlocking(true);
      const endpoint = isBlocked
        ? `${UNBLOCK_USER_ROUTE}/${selectedChatData.id}`
        : `${BLOCK_USER_ROUTE}/${selectedChatData.id}`;
      const response = await apiClient.post(endpoint);
      if (response.data?.blockedUsers) {
        updateUserBlockedList(response.data.blockedUsers);
      }
      toast.success(
        isBlocked ? `Unblocked ${title}.` : `Blocked ${title}.`
      );
    } catch (err) {
      toast.error(extractApiErrorMessage(err, "Failed to update block status."));
    } finally {
      setBlocking(false);
    }
  };

  const handleLeaveChannel = async () => {
    if (!isChannel || !selectedChatData?.id || leaving) return;
    try {
      setLeaving(true);
      await apiClient.post(
        `${LEAVE_CHANNEL_ROUTE}/${selectedChatData.id}/leave`
      );
      removeChannel(selectedChatData.id);
      toast.success(`You left #${title}.`);
    } catch (err) {
      toast.error(extractApiErrorMessage(err, "Failed to leave channel."));
    } finally {
      setLeaving(false);
    }
  };

  const handleDownloadFile = async (fileUrl) => {
    try {
      const resolvedUrl = getFileUrl(fileUrl);
      const isExternalUrl = /^https?:\/\//i.test(fileUrl) && (!HOST || !resolvedUrl.startsWith(HOST));
      const response = await apiClient.get(resolvedUrl, {
        responseType: "blob",
        withCredentials: !isExternalUrl,
      });
      const urlBlob = window.URL.createObjectURL(new Blob([response.data]));
      const link = document.createElement("a");
      link.href = urlBlob;
      link.setAttribute("download", getFileName(fileUrl));
      document.body.appendChild(link);
      link.click();
      link.remove();
      window.URL.revokeObjectURL(urlBlob);
    } catch (err) {
      toast.error(extractApiErrorMessage(err, "Failed to download file."));
    }
  };

  if (!selectedChatData) return null;

  const members = isChannel ? selectedChatData.members || [] : [];
  const adminId = isChannel ? selectedChatData.admin?.id : null;
  const adminUser = isChannel ? selectedChatData.admin : null;

  return (
    <aside
      aria-label={isChannel ? "Channel information" : "Contact information"}
      className="fixed inset-0 z-40 md:static md:z-auto w-full md:w-[300px] lg:w-[340px] shrink-0 h-full bg-[#111317] md:border-l border-white/[0.07] flex flex-col"
    >
      {/* Top bar */}
      <div className="h-16 px-4 border-b border-white/[0.06] flex items-center justify-between gap-2 shrink-0">
        <div className="flex items-center gap-2.5">
          <button
            type="button"
            onClick={() => setShowChatInfo(false)}
            aria-label="Back to chat"
            className="md:hidden h-8 w-8 -ml-1 rounded-lg flex items-center justify-center text-zinc-400 hover:text-zinc-100 hover:bg-white/[0.06] transition-colors"
          >
            <ArrowLeft className="h-4 w-4" />
          </button>
          <h3 className="text-sm font-semibold text-zinc-100">
            {isChannel ? "Channel info" : "Contact info"}
          </h3>
        </div>
        <button
          type="button"
          onClick={() => setShowChatInfo(false)}
          aria-label="Close info panel"
          className="hidden md:flex h-8 w-8 rounded-lg items-center justify-center text-zinc-400 hover:text-zinc-100 hover:bg-white/[0.06] transition-colors"
        >
          <X className="h-4 w-4" />
        </button>
      </div>

      {/* Scrollable body */}
      <div className="flex-1 overflow-y-auto p-4 space-y-6">
        {/* Identity summary */}
        <div className="flex flex-col items-center text-center pt-2 pb-4 border-b border-white/[0.06]">
          {isChannel ? (
            <div className="h-16 w-16 rounded-2xl bg-emerald-500/12 border border-emerald-500/25 text-emerald-300 flex items-center justify-center mb-3">
              <Hash className="h-7 w-7" />
            </div>
          ) : (
            <div className="mb-3">
              <UserAvatar user={selectedChatData} size="lg" />
            </div>
          )}

          <h4 className="text-base font-semibold text-zinc-100">
            {isChannel ? `#${title}` : title}
          </h4>

          {isChannel ? (
            <div className="mt-1 space-y-1">
              <p className="text-xs text-zinc-400">
                {members.length} {members.length === 1 ? "member" : "members"}
              </p>
              {selectedChatData.createdAt && (
                <p className="text-[11px] text-zinc-500">
                  Created {moment(selectedChatData.createdAt).format("MMM D, YYYY")}
                </p>
              )}
            </div>
          ) : (
            selectedChatData.email && (
              <p className="text-xs text-zinc-400 mt-1">
                {selectedChatData.email}
              </p>
            )
          )}
        </div>

        {/* Actions */}
        <div className="space-y-2">
          <p className="text-[11px] font-semibold uppercase tracking-[0.06em] text-zinc-500 px-1">
            Preferences & Actions
          </p>

          <button
            type="button"
            onClick={handleToggleMute}
            disabled={muting}
            className="w-full flex items-center justify-between px-3 py-2.5 rounded-xl bg-white/[0.03] hover:bg-white/[0.06] border border-white/[0.06] text-left transition-colors disabled:opacity-60"
          >
            <div className="flex items-center gap-2.5">
              {isMuted ? (
                <BellOff className="h-4 w-4 text-amber-400" />
              ) : (
                <Bell className="h-4 w-4 text-zinc-400" />
              )}
              <div>
                <p className="text-[13px] font-medium text-zinc-100">
                  {isMuted ? "Unmute notifications" : "Mute notifications"}
                </p>
                <p className="text-[11px] text-zinc-500">
                  {isMuted
                    ? "Desktop pop-ups are paused for this chat"
                    : "Receive desktop pop-ups for new messages"}
                </p>
              </div>
            </div>
          </button>

          {isChannel ? (
            <button
              type="button"
              onClick={handleLeaveChannel}
              disabled={leaving}
              className="w-full flex items-center gap-2.5 px-3 py-2.5 rounded-xl bg-red-500/10 hover:bg-red-500/15 border border-red-500/20 text-left text-red-300 transition-colors disabled:opacity-60"
            >
              {leaving ? (
                <Loader2 className="h-4 w-4 animate-spin shrink-0" />
              ) : (
                <LogOut className="h-4 w-4 shrink-0" />
              )}
              <span className="text-[13px] font-medium">Leave channel</span>
            </button>
          ) : (
            <button
              type="button"
              onClick={handleToggleBlock}
              disabled={blocking}
              className={cn(
                "w-full flex items-center gap-2.5 px-3 py-2.5 rounded-xl border text-left transition-colors disabled:opacity-60",
                isBlocked
                  ? "bg-emerald-500/10 hover:bg-emerald-500/15 border-emerald-500/25 text-emerald-300"
                  : "bg-red-500/10 hover:bg-red-500/15 border-red-500/20 text-red-300"
              )}
            >
              {blocking ? (
                <Loader2 className="h-4 w-4 animate-spin shrink-0" />
              ) : isBlocked ? (
                <ShieldCheck className="h-4 w-4 shrink-0" />
              ) : (
                <Ban className="h-4 w-4 shrink-0" />
              )}
              <span className="text-[13px] font-medium">
                {isBlocked ? "Unblock user" : "Block user"}
              </span>
            </button>
          )}
        </div>

        {/* Channel Admin & Members */}
        {isChannel && (
          <div className="space-y-2.5">
            {adminUser && (
              <div className="space-y-1.5">
                <p className="text-[11px] font-semibold uppercase tracking-[0.06em] text-zinc-500 px-1 flex items-center gap-1.5">
                  <Shield className="h-3 w-3 text-emerald-400" />
                  <span>Channel Admin</span>
                </p>
                <div className="flex items-center gap-2.5 px-2.5 py-2 rounded-xl bg-white/[0.03] border border-white/[0.05]">
                  <UserAvatar user={adminUser} size="sm" />
                  <div className="min-w-0 flex-1">
                    <p className="text-[13px] font-medium text-zinc-100 truncate">
                      {getDisplayName(adminUser)}
                      {adminUser.id === userInfo?.id ? " (You)" : ""}
                    </p>
                    {adminUser.email && (
                      <p className="text-[11px] text-zinc-500 truncate">
                        {adminUser.email}
                      </p>
                    )}
                  </div>
                </div>
              </div>
            )}

            <div className="space-y-1.5">
              <p className="text-[11px] font-semibold uppercase tracking-[0.06em] text-zinc-500 px-1 flex items-center gap-1.5">
                <Users className="h-3 w-3" />
                <span>Members ({members.length})</span>
              </p>
              <div className="space-y-1 max-h-60 overflow-y-auto pr-0.5">
                {members.map((member) => {
                  const isMemberAdmin = adminId && member?.id === adminId;
                  const isMe = member?.id === userInfo?.id;
                  return (
                    <div
                      key={member.id}
                      className="flex items-center gap-2.5 px-2.5 py-1.5 rounded-xl hover:bg-white/[0.03] transition-colors"
                    >
                      <UserAvatar user={member} size="xs" />
                      <div className="min-w-0 flex-1">
                        <p className="text-[12.5px] font-medium text-zinc-200 truncate">
                          {getDisplayName(member)}
                          {isMe ? " (You)" : ""}
                        </p>
                        {member.email && (
                          <p className="text-[11px] text-zinc-500 truncate">
                            {member.email}
                          </p>
                        )}
                      </div>
                      {isMemberAdmin && (
                        <span className="text-[10px] font-medium px-1.5 py-0.5 rounded-md bg-emerald-500/15 text-emerald-300 border border-emerald-500/25 shrink-0">
                          Admin
                        </span>
                      )}
                    </div>
                  );
                })}
              </div>
            </div>
          </div>
        )}

        {/* Shared Files */}
        <div className="space-y-2">
          <p className="text-[11px] font-semibold uppercase tracking-[0.06em] text-zinc-500 px-1">
            Shared Files ({sharedFiles.length})
          </p>

          {loadingFiles ? (
            <div className="flex items-center justify-center py-4 text-xs text-zinc-500 gap-2">
              <Loader2 className="h-3.5 w-3.5 animate-spin" />
              <span>Loading files...</span>
            </div>
          ) : sharedFiles.length === 0 ? (
            <p className="text-xs text-zinc-500 px-1 py-2">
              No files shared in this conversation yet.
            </p>
          ) : (
            <div className="space-y-1.5 max-h-64 overflow-y-auto pr-0.5">
              {sharedFiles.map((fileMsg) => {
                const name = getFileName(fileMsg.fileUrl);
                return (
                  <div
                    key={fileMsg.id || fileMsg.fileUrl}
                    className="flex items-center gap-2.5 px-2.5 py-2 rounded-xl bg-white/[0.03] border border-white/[0.06]"
                  >
                    <div className="h-8 w-8 rounded-lg bg-white/[0.05] text-zinc-300 flex items-center justify-center shrink-0">
                      <FileText className="h-4 w-4" />
                    </div>
                    <div className="min-w-0 flex-1">
                      <p className="text-[12.5px] font-medium text-zinc-200 truncate">
                        {name}
                      </p>
                      {fileMsg.timestamps && (
                        <p className="text-[10.5px] text-zinc-500">
                          {moment(fileMsg.timestamps).format("MMM D, HH:mm")}
                        </p>
                      )}
                    </div>
                    <button
                      type="button"
                      onClick={() => handleDownloadFile(fileMsg.fileUrl)}
                      aria-label={`Download ${name}`}
                      className="h-7 w-7 rounded-lg flex items-center justify-center text-zinc-400 hover:text-zinc-100 hover:bg-white/[0.08] transition-colors shrink-0"
                    >
                      <Download className="h-3.5 w-3.5" />
                    </button>
                  </div>
                );
              })}
            </div>
          )}
        </div>
      </div>
    </aside>
  );
};

export default ChatInfoPanel;

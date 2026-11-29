import { useEffect, useState } from "react";
import { ArrowLeft, BellOff, Hash, Info, Loader2, UserPlus, X } from "lucide-react";
import { toast } from "sonner";
import { useAppStore } from "@/store";
import { getDisplayName } from "@/lib/utils";
import { apiClient, extractApiErrorMessage } from "@/lib/api-client";
import { ADD_CHANNEL_MEMBERS_ROUTE, GET_ALL_CONTACTS } from "@/utils/constants";
import UserAvatar from "@/components/user-avatar";
import MultipleSelector from "@/components/ui/multipleselect";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import {
  Tooltip,
  TooltipContent,
  TooltipProvider,
  TooltipTrigger,
} from "@/components/ui/tooltip";

const ChatHeader = () => {
  const {
    closedChat,
    selectedChatData,
    selectedChatType,
    activeConversationKey,
    userInfo,
    addChannel,
    toggleChatInfo,
    showChatInfo,
  } = useAppStore();
  const isChannel = selectedChatType === "channel";
  const title = getDisplayName(selectedChatData, isChannel);
  const isMuted = Boolean(
    activeConversationKey &&
      (userInfo?.mutedConversations || []).includes(activeConversationKey)
  );

  const [addMemberModal, setAddMemberModal] = useState(false);
  const [availableContacts, setAvailableContacts] = useState([]);
  const [selectedMembers, setSelectedMembers] = useState([]);
  const [loadingContacts, setLoadingContacts] = useState(false);
  const [isAddingMembers, setIsAddingMembers] = useState(false);

  useEffect(() => {
    if (!addMemberModal || !isChannel || !selectedChatData?.id) return;

    const loadContacts = async () => {
      setLoadingContacts(true);
      try {
        const response = await apiClient.get(GET_ALL_CONTACTS, {
          withCredentials: true,
        });
        const existingIds = new Set(
          (selectedChatData?.members || []).map((m) => m?.id).filter(Boolean)
        );
        if (selectedChatData?.admin?.id) {
          existingIds.add(selectedChatData.admin.id);
        }

        const options = (response.data || [])
          .filter((contact) => contact?.id && !existingIds.has(contact.id))
          .map((contact) => {
            const name = getDisplayName(contact);
            const label =
              name && name !== contact.email
                ? `${name} (${contact.email})`
                : contact.email;
            return { label, value: contact.id };
          });

        setAvailableContacts(options);
      } catch (err) {
        toast.error(
          extractApiErrorMessage(err, "Failed to load contacts.")
        );
      } finally {
        setLoadingContacts(false);
      }
    };

    loadContacts();
  }, [
    addMemberModal,
    isChannel,
    selectedChatData?.id,
    selectedChatData?.members,
    selectedChatData?.admin?.id,
  ]);

  const handleAddMembers = async (e) => {
    e.preventDefault();
    if (!selectedChatData?.id || selectedMembers.length === 0) {
      toast.error("Select at least one member to add.");
      return;
    }

    try {
      setIsAddingMembers(true);
      const response = await apiClient.post(
        `${ADD_CHANNEL_MEMBERS_ROUTE}/${selectedChatData.id}/add-members`,
        { members: selectedMembers.map((m) => m.value) },
        { withCredentials: true }
      );
      if (response.data) {
        addChannel(response.data);
        setSelectedMembers([]);
        setAddMemberModal(false);
        toast.success("Members added to channel.");
      }
    } catch (err) {
      toast.error(extractApiErrorMessage(err, "Failed to add members."));
    } finally {
      setIsAddingMembers(false);
    }
  };

  const memberCount =
    isChannel && Array.isArray(selectedChatData?.members)
      ? selectedChatData.members.length
      : null;

  const subtitle = isChannel
    ? memberCount !== null
      ? `${memberCount} ${memberCount === 1 ? "member" : "members"}`
      : "Channel"
    : selectedChatData?.email || "";

  return (
    <header className="h-16 px-4 sm:px-6 border-b border-white/[0.06] bg-[#0D0F13]/90 backdrop-blur-md flex items-center justify-between gap-4 shrink-0">
      <div className="flex items-center gap-3 min-w-0">
        {/* Mobile back button */}
        <button
          type="button"
          onClick={closedChat}
          aria-label="Back to conversations"
          className="md:hidden h-8 w-8 -ml-1 rounded-lg flex items-center justify-center text-zinc-400 hover:text-zinc-100 hover:bg-white/[0.06] transition-colors shrink-0"
        >
          <ArrowLeft className="h-4 w-4" />
        </button>

        <button
          type="button"
          onClick={toggleChatInfo}
          aria-label="Toggle chatroom information"
          aria-expanded={showChatInfo}
          className="flex items-center gap-3 min-w-0 text-left rounded-xl px-1.5 py-1 -mx-1.5 hover:bg-white/[0.05] transition-colors focus:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500/60"
        >
          {isChannel ? (
            <div className="h-9 w-9 rounded-xl bg-emerald-500/12 border border-emerald-500/25 text-emerald-300 flex items-center justify-center shrink-0">
              <Hash className="h-4 w-4" />
            </div>
          ) : (
            <UserAvatar user={selectedChatData} size="sm" />
          )}

          <div className="min-w-0">
            <div className="flex items-center gap-1.5">
              <h2 className="text-[14.5px] font-semibold text-zinc-100 truncate leading-tight">
                {title}
              </h2>
              {isMuted && (
                <BellOff
                  className="h-3.5 w-3.5 text-amber-400 shrink-0"
                  aria-label="Muted"
                />
              )}
              <Info className="h-3.5 w-3.5 text-zinc-500 shrink-0" />
            </div>
            {subtitle && subtitle !== title && (
              <p className="text-xs text-zinc-500 truncate mt-0.5 leading-tight">
                {subtitle}
              </p>
            )}
          </div>
        </button>
      </div>

      <div className="flex items-center gap-1 shrink-0">
        {isChannel && (
          <TooltipProvider delayDuration={200}>
            <Tooltip>
              <TooltipTrigger asChild>
                <button
                  type="button"
                  onClick={() => setAddMemberModal(true)}
                  aria-label="Add members to channel"
                  className="flex h-8 w-8 rounded-lg items-center justify-center text-zinc-400 hover:text-zinc-100 hover:bg-white/[0.06] transition-colors"
                >
                  <UserPlus className="h-4 w-4" />
                </button>
              </TooltipTrigger>
              <TooltipContent>Add members</TooltipContent>
            </Tooltip>
          </TooltipProvider>
        )}

        <TooltipProvider delayDuration={200}>
          <Tooltip>
            <TooltipTrigger asChild>
              <button
                type="button"
                onClick={closedChat}
                aria-label="Close conversation"
                className="hidden md:flex h-8 w-8 rounded-lg items-center justify-center text-zinc-500 hover:text-zinc-100 hover:bg-white/[0.06] transition-colors"
              >
                <X className="h-4 w-4" />
              </button>
            </TooltipTrigger>
            <TooltipContent>Close conversation</TooltipContent>
          </Tooltip>
        </TooltipProvider>
      </div>

      {isChannel && (
        <Dialog
          open={addMemberModal}
          onOpenChange={(open) => {
            setAddMemberModal(open);
            if (!open) setSelectedMembers([]);
          }}
        >
          <DialogContent className="bg-[#12141A] border border-white/[0.09] text-zinc-100 sm:max-w-[440px]">
            <DialogHeader>
              <DialogTitle className="text-base font-semibold">
                Add members to #{title}
              </DialogTitle>
              <DialogDescription className="text-xs text-zinc-400">
                Select people to add to this channel. They will see the channel immediately.
              </DialogDescription>
            </DialogHeader>

            <form onSubmit={handleAddMembers} className="space-y-4 mt-2">
              {loadingContacts ? (
                <div className="flex items-center justify-center py-6 text-xs text-zinc-400 gap-2">
                  <Loader2 className="h-4 w-4 animate-spin" />
                  <span>Loading contacts...</span>
                </div>
              ) : availableContacts.length === 0 ? (
                <p className="text-xs text-zinc-400 py-4 text-center">
                  All available contacts are already in this channel.
                </p>
              ) : (
                <MultipleSelector
                  className="rounded-xl bg-[#181B22] border border-white/[0.08] text-zinc-100"
                  defaultOptions={availableContacts}
                  placeholder="Select members..."
                  value={selectedMembers}
                  onChange={setSelectedMembers}
                  emptyIndicator={
                    <p className="text-center text-xs text-zinc-500 py-2">
                      No matching contacts found.
                    </p>
                  }
                />
              )}

              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setAddMemberModal(false)}
                  className="h-9 px-3.5 rounded-xl border border-white/[0.08] text-xs font-medium text-zinc-300 hover:bg-white/[0.05] transition-colors"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={isAddingMembers || selectedMembers.length === 0}
                  className="h-9 px-4 rounded-xl bg-emerald-600 hover:bg-emerald-500 text-xs font-semibold text-white transition-colors disabled:opacity-50 inline-flex items-center gap-1.5"
                >
                  {isAddingMembers && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
                  <span>Add Members</span>
                </button>
              </div>
            </form>
          </DialogContent>
        </Dialog>
      )}
    </header>
  );
};

export default ChatHeader;

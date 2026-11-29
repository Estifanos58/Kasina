import {
  Bell,
  Hash,
  MessageSquare,
  Paperclip,
  Search,
  Sparkles,
} from "lucide-react";
import { useAppStore } from "@/store";
import { useSocket } from "@/context/SocketContext";
import { getFirstName } from "@/lib/utils";
import KasinaLogo from "@/components/kasina-logo";

const EmptyChatContainer = () => {
  const { userInfo, directMessagesContacts, channels } = useAppStore();
  const socket = useSocket();
  const firstName = getFirstName(userInfo);
  const dmCount = directMessagesContacts?.length || 0;
  const channelCount = channels?.length || 0;
  const isConnected = socket?.connectionStatus === "connected";

  return (
    <div className="relative flex-1 h-full bg-[#0B0C0E] flex flex-col items-center justify-center p-6 sm:p-10 overflow-hidden select-none">
      {/* Subtle ambient glow & dot grid */}
      <div
        className="pointer-events-none absolute inset-0 bg-dot-grid opacity-45"
        style={{
          maskImage:
            "radial-gradient(ellipse 65% 55% at 50% 45%, black 20%, transparent 100%)",
          WebkitMaskImage:
            "radial-gradient(ellipse 65% 55% at 50% 45%, black 20%, transparent 100%)",
        }}
      />
      <div className="pointer-events-none absolute top-1/3 left-1/2 -translate-x-1/2 -translate-y-1/2 h-72 w-72 rounded-full bg-emerald-500/[0.07] blur-[110px]" />

      <div className="relative z-10 max-w-lg w-full text-center space-y-8">
        {/* Brand & live status */}
        <div className="flex flex-col items-center gap-4">
          <div className="relative">
            <div className="absolute -inset-3 rounded-3xl bg-emerald-500/10 blur-xl" />
            <div className="relative h-16 w-16 rounded-2xl bg-[#12151B] border border-white/[0.09] shadow-2xl flex items-center justify-center">
              <KasinaLogo size="md" showWordmark={false} />
            </div>
          </div>

          <div className="inline-flex items-center gap-2 px-3 py-1 rounded-full bg-white/[0.04] border border-white/[0.07] text-[11.5px] font-medium text-zinc-400">
            <span
              className={`h-1.5 w-1.5 rounded-full ${
                isConnected ? "bg-emerald-500" : "bg-amber-500 animate-pulse"
              }`}
            />
            <span>
              {isConnected ? "Connected · Ready for messages" : "Syncing workspace..."}
            </span>
          </div>
        </div>

        {/* Greeting */}
        <div className="space-y-2.5">
          <h2 className="text-2xl sm:text-[26px] font-semibold tracking-[-0.03em] text-zinc-50">
            {firstName ? `Welcome back, ${firstName}` : "Welcome to Kasina"}
          </h2>
          <p className="text-sm text-zinc-400 leading-relaxed max-w-md mx-auto">
            Select a direct message or channel from the sidebar to jump back in,
            or start a new conversation anytime.
          </p>
        </div>

        {/* Modern feature cards */}
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 text-left">
          <div className="rounded-2xl border border-white/[0.07] bg-[#111318]/90 backdrop-blur-sm p-4 space-y-2.5 hover:border-emerald-500/25 transition-colors">
            <div className="h-8 w-8 rounded-xl bg-emerald-500/12 border border-emerald-500/20 text-emerald-400 flex items-center justify-center">
              <MessageSquare className="h-4 w-4" />
            </div>
            <div>
              <p className="text-[13px] font-semibold text-zinc-100">
                Direct Messages
              </p>
              <p className="text-[11.5px] text-zinc-500 mt-0.5">
                {dmCount} active {dmCount === 1 ? "thread" : "threads"}
              </p>
            </div>
          </div>

          <div className="rounded-2xl border border-white/[0.07] bg-[#111318]/90 backdrop-blur-sm p-4 space-y-2.5 hover:border-sky-500/25 transition-colors">
            <div className="h-8 w-8 rounded-xl bg-sky-500/12 border border-sky-500/20 text-sky-400 flex items-center justify-center">
              <Hash className="h-4 w-4" />
            </div>
            <div>
              <p className="text-[13px] font-semibold text-zinc-100">
                Team Channels
              </p>
              <p className="text-[11.5px] text-zinc-500 mt-0.5">
                {channelCount} joined {channelCount === 1 ? "channel" : "channels"}
              </p>
            </div>
          </div>

          <div className="rounded-2xl border border-white/[0.07] bg-[#111318]/90 backdrop-blur-sm p-4 space-y-2.5 hover:border-amber-500/25 transition-colors">
            <div className="h-8 w-8 rounded-xl bg-amber-500/12 border border-amber-500/20 text-amber-400 flex items-center justify-center">
              <Paperclip className="h-4 w-4" />
            </div>
            <div>
              <p className="text-[13px] font-semibold text-zinc-100">
                Media &amp; Alerts
              </p>
              <p className="text-[11.5px] text-zinc-500 mt-0.5">
                Instant files &amp; pop-ups
              </p>
            </div>
          </div>
        </div>

        {/* Quick tip footer */}
        <div className="inline-flex items-center gap-2 px-3.5 py-2 rounded-xl bg-white/[0.025] border border-white/[0.05] text-xs text-zinc-500">
          <Search className="h-3.5 w-3.5 text-zinc-400" />
          <span>Use the sidebar search to find people or</span>
          <Sparkles className="h-3.5 w-3.5 text-emerald-400" />
          <span>click a chatroom name for info &amp; settings</span>
        </div>
      </div>
    </div>
  );
};

export default EmptyChatContainer;

import React from 'react';
import { Bot, Keyboard, MousePointerClick, Square } from 'lucide-react';
import type { VisibleAgentStatus } from '../services/visibleAgentRunner';

interface VisibleAgentOverlayProps {
  status: VisibleAgentStatus;
  onStop: () => void;
}

export const VisibleAgentOverlay: React.FC<VisibleAgentOverlayProps> = ({
  status,
  onStop,
}) => {
  if (!status.isRunning) return null;

  const progressText =
    status.totalSteps > 0
      ? `${Math.min(status.stepIndex + 1, status.totalSteps)}/${status.totalSteps}`
      : '';

  return (
    <div className="fixed inset-0 z-[70] pointer-events-none select-none overflow-hidden">
      {/* Subtle autonomous screen border glow */}
      <div
        aria-hidden="true"
        className="absolute inset-0 border-2 border-[#38BDF8]/55 shadow-[inset_0_0_28px_rgba(56,189,248,0.18)]"
      />

      {/* Target highlight box around the element JARVIS is operating */}
      {status.targetRect && (
        <div
          aria-hidden="true"
          className="fixed rounded-xl border-2 border-[#38BDF8] bg-[#38BDF8]/10 transition-all duration-300 ease-out shadow-[0_0_20px_rgba(56,189,248,0.3)]"
          style={{
            left: `${status.targetRect.left - 4}px`,
            top: `${status.targetRect.top - 4}px`,
            width: `${status.targetRect.width + 8}px`,
            height: `${status.targetRect.height + 8}px`,
          }}
        />
      )}

      {/* Top compact step status bar with emergency stop */}
      <div className="fixed top-3 left-1/2 -translate-x-1/2 pointer-events-auto max-w-[calc(100vw-1.5rem)]">
        <div className="flex items-center gap-2.5 px-3.5 py-2 rounded-2xl bg-[#090B0F]/92 border border-[#38BDF8]/60 shadow-2xl backdrop-blur-md text-slate-100">
          <span className="w-2.5 h-2.5 rounded-full bg-[#38BDF8] animate-pulse shrink-0" />
          <Bot className="w-4 h-4 text-[#38BDF8] shrink-0" />
          <div className="min-w-0 flex flex-col">
            <div className="flex items-center gap-2 font-mono-hud text-[10px] tracking-[0.08em] text-[#38BDF8]">
              <span>JARVIS // EKRAN KONTROLÜ</span>
              {progressText && <span className="text-slate-400">{progressText}</span>}
            </div>
            <p className="text-xs font-medium text-slate-100 truncate max-w-[240px] sm:max-w-[340px]">
              {status.stepLabel || 'İşlem yürütülüyor…'}
            </p>
          </div>
          <button
            type="button"
            onClick={onStop}
            className="ml-1 inline-flex items-center gap-1 px-2.5 py-1.5 rounded-xl bg-rose-500/20 border border-rose-400/50 text-[11px] font-mono-hud text-rose-200 hover:bg-rose-500/30 cursor-pointer shrink-0"
          >
            <Square className="w-3 h-3" />
            <span>Durdur</span>
          </button>
        </div>
      </div>

      {/* Animated virtual cursor & tap shockwave */}
      <div
        aria-hidden="true"
        className="fixed -translate-x-1/2 -translate-y-1/2 transition-[left,top] duration-[400ms] ease-[cubic-bezier(0.22,1,0.36,1)]"
        style={{
          left: `${status.cursorX}px`,
          top: `${status.cursorY}px`,
        }}
      >
        {status.isTapping && (
          <span className="absolute -inset-4 rounded-full border-2 border-[#22D3EE] bg-[#22D3EE]/25 animate-ping" />
        )}

        <div
          className={`relative flex items-center justify-center w-9 h-9 rounded-full border-2 shadow-[0_0_18px_rgba(56,189,248,0.65)] transition-transform duration-150 ${
            status.isTapping
              ? 'scale-75 border-[#22D3EE] bg-[#22D3EE]/35'
              : status.isTyping
                ? 'scale-95 border-emerald-400 bg-emerald-400/20'
                : 'scale-100 border-[#38BDF8] bg-[#090B0F]/85'
          }`}
        >
          {status.isTyping ? (
            <Keyboard className="w-4 h-4 text-emerald-300" />
          ) : (
            <MousePointerClick className="w-4 h-4 text-[#38BDF8]" />
          )}
        </div>

        <div className="mt-1 px-2 py-0.5 rounded-md bg-[#090B0F]/90 border border-[#38BDF8]/50 font-mono-hud text-[9px] tracking-[0.08em] text-[#38BDF8] text-center whitespace-nowrap shadow">
          {status.isTyping ? 'YAZIYOR' : status.isTapping ? 'DOKUNDU' : 'JARVIS'}
        </div>
      </div>
    </div>
  );
};

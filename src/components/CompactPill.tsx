import React from 'react';
import { Maximize2, Pause, Play } from 'lucide-react';
import type { EngineSnapshot, ModeId } from '../gesture_ctrl/core/types';

interface CompactPillProps {
  mode: ModeId;
  snapshot: EngineSnapshot | null;
  volume: number;
  muted: boolean;
  onSelectMode: (mode: ModeId) => void;
  onToggleClutch: () => void;
  onExpand: () => void;
}

export const CompactPill: React.FC<CompactPillProps> = ({
  mode,
  snapshot,
  volume,
  muted,
  onSelectMode,
  onToggleClutch,
  onExpand,
}) => {
  const clutchState = snapshot?.clutchState ?? 'sleeping';
  const badgeStyle =
    clutchState === 'active'
      ? 'bg-[#16A34A]/20 border-[#16A34A]/50 text-[#4ADE80]'
      : clutchState === 'arming'
        ? 'bg-[#D97706]/20 border-[#D97706]/50 text-[#FBBF24]'
        : 'bg-[#6B7280]/20 border-[#6B7280]/45 text-[#D1D5DB]';

  const label =
    clutchState === 'active' ? 'Active' : clutchState === 'arming' ? 'Arming' : 'Sleeping';

  return (
    <div className="fixed bottom-5 right-5 z-50 bg-[#15181F]/95 backdrop-blur border border-[#2A2F3A] rounded-full px-3.5 py-2 shadow-2xl flex items-center gap-3">
      <button
        type="button"
        onClick={onToggleClutch}
        className={`px-2.5 py-0.5 text-xs font-semibold border rounded-full whitespace-nowrap ${badgeStyle}`}
      >
        {label}
      </button>

      <select
        value={mode}
        onChange={(e) => onSelectMode(e.target.value as ModeId)}
        aria-label="Active mode"
        className="bg-transparent text-xs text-[#F1F3F6] font-medium outline-none cursor-pointer"
      >
        <option value="music" className="bg-[#15181F]">Music</option>
        <option value="slides" className="bg-[#15181F]">Slides</option>
        <option value="game" className="bg-[#15181F]">Game</option>
      </select>

      <span className="text-xs font-mono tabular-nums text-[#949BA8] whitespace-nowrap">
        {mode === 'music' ? (muted ? 'MUTED' : `${volume}%`) : `${snapshot?.fps ?? 0} FPS`}
      </span>

      <button
        type="button"
        onClick={onToggleClutch}
        className="p-1 text-[#C9CFD9] hover:text-white transition-colors"
        title="Pause / Wake clutch"
      >
        {clutchState === 'active' ? <Pause className="w-3.5 h-3.5" /> : <Play className="w-3.5 h-3.5" />}
      </button>

      <button
        type="button"
        onClick={onExpand}
        className="p-1 text-[#C9CFD9] hover:text-white transition-colors"
        title="Expand full HUD"
      >
        <Maximize2 className="w-3.5 h-3.5" />
      </button>
    </div>
  );
};

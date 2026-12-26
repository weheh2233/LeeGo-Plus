'use client';

import { useEffect, useState, type ReactNode } from 'react';
import * as HoverCard from '@radix-ui/react-hover-card';
import styles from './hover-preview.module.css';

type HoverPreviewProps = {
  children: ReactNode;
  preview: ReactNode;
  className?: string;
  previewClassName?: string;
  variant?: 'compact' | 'detail' | 'reading';
  title?: string;
  tone?: 'indigo' | 'rose' | 'amber' | 'slate';
};

/** Anchored preview with viewport-aware placement for long analysis text. */
export function HoverPreview({
  children,
  preview,
  className = '',
  previewClassName = '',
  variant = 'compact',
  title = '完整内容',
  tone = 'indigo',
}: HoverPreviewProps) {
  const expanded = variant !== 'compact';
  const paragraphs = expanded && typeof preview === 'string'
    ? preview.split(/\n\s*\n/).map((part) => part.trim()).filter(Boolean)
    : null;
  const [narrow, setNarrow] = useState(false);
  const [open, setOpen] = useState(false);
  const accent = { indigo: 'bg-indigo-500', rose: 'bg-rose-500', amber: 'bg-amber-500', slate: 'bg-slate-500' }[tone];

  useEffect(() => {
    if (!expanded) return;
    const query = window.matchMedia('(max-width: 700px)');
    const update = () => setNarrow(query.matches);
    update();
    query.addEventListener('change', update);
    return () => query.removeEventListener('change', update);
  }, [expanded]);

  return (
    <HoverCard.Root open={open} onOpenChange={setOpen} openDelay={170} closeDelay={150}>
      <HoverCard.Trigger asChild>
        <div
          tabIndex={0}
          className={`block min-w-0 rounded-sm outline-none focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo-500 ${expanded ? 'cursor-help' : ''} ${className}`}
          aria-label={`查看${title}`}
          onPointerUp={(event) => {
            if (event.pointerType === 'touch') setOpen(true);
          }}
        >
          {children}
        </div>
      </HoverCard.Trigger>
      <HoverCard.Portal>
        <HoverCard.Content
          side={expanded && !narrow ? 'right' : 'bottom'}
          align="start"
          sideOffset={12}
          collisionPadding={16}
          className={`${styles.content} z-[100] max-w-[calc(100vw-32px)] overflow-y-auto overscroll-contain break-words rounded-[18px] border border-[#e6e9e7] bg-[#fffefa] text-left text-sm text-slate-700 shadow-[0_22px_60px_-16px_rgba(27,42,51,0.22),0_3px_12px_rgba(27,42,51,0.07)] outline-none ${variant === 'reading' ? 'w-[min(520px,calc(100vw-32px))]' : variant === 'detail' ? 'w-[min(390px,calc(100vw-32px))]' : 'w-max min-w-[180px]'} ${previewClassName}`}
          style={{ maxHeight: 'min(560px, var(--radix-hover-card-content-available-height, calc(100dvh - 32px)))' }}
        >
          {expanded ? (
            <>
              <div className="sticky top-0 z-10 flex items-center justify-between gap-4 border-b border-[#e9ece9] bg-[#fffefa]/95 px-6 py-4 backdrop-blur-md">
                <div className="flex items-center gap-3">
                  <span className={`h-7 w-[3px] rounded-full ${accent}`} aria-hidden="true" />
                  <div>
                    <p className="text-[10px] font-semibold tracking-[0.16em] text-slate-400">理购 · 内容详情</p>
                    <p className="mt-0.5 text-[15px] font-semibold tracking-tight text-slate-900">{title}</p>
                  </div>
                </div>
                {paragraphs && paragraphs.length > 1 && <span className="shrink-0 rounded-full border border-slate-200 px-2.5 py-1 text-[10px] font-medium text-slate-500">{paragraphs.length} 段</span>}
              </div>
              <div className="space-y-4 px-6 py-5 text-[14px] leading-[1.85] text-[#3d4b52]">
                {paragraphs
                  ? paragraphs.map((part, index) => <p key={index} className="whitespace-pre-line">{part}</p>)
                  : <div className="whitespace-pre-wrap">{preview}</div>}
              </div>
            </>
          ) : (
            <div className="whitespace-pre-wrap px-4 py-3.5 leading-6">{preview}</div>
          )}
        </HoverCard.Content>
      </HoverCard.Portal>
    </HoverCard.Root>
  );
}

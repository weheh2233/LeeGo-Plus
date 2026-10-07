import type { ReactNode } from "react";

type HoverPreviewProps = {
  children: ReactNode;
  preview: ReactNode;
  className?: string;
  previewClassName?: string;
};

/** A keyboard-accessible preview that expands from the hovered content's center. */
export function HoverPreview({
  children,
  preview,
  className = "",
  previewClassName = "",
}: HoverPreviewProps) {
  return (
    <div
      tabIndex={0}
      className={`group/preview relative block min-w-0 outline-none ${className}`}
      aria-label="查看完整内容"
    >
      <div className="transition-opacity duration-150 group-hover/preview:opacity-0 group-focus-within/preview:opacity-0">
        {children}
      </div>
      <div
        role="tooltip"
        className={`invisible pointer-events-none absolute left-1/2 top-1/2 z-[9999] min-w-[calc(100%+32px)] w-max max-w-[min(560px,calc(100vw-2rem))] -translate-x-1/2 -translate-y-1/2 scale-[0.72] origin-center whitespace-pre-wrap break-words rounded-2xl border border-slate-200 bg-white px-5 py-4 text-left text-sm leading-6 text-slate-700 opacity-0 shadow-[0_0_0_rgba(15,23,42,0)] ring-1 ring-slate-900/5 transition-[opacity,transform,box-shadow] duration-200 ease-out will-change-transform group-hover/preview:visible group-hover/preview:scale-100 group-hover/preview:opacity-100 group-hover/preview:shadow-[0_24px_70px_rgba(15,23,42,0.3)] group-focus-within/preview:visible group-focus-within/preview:scale-100 group-focus-within/preview:opacity-100 group-focus-within/preview:shadow-[0_24px_70px_rgba(15,23,42,0.3)] ${previewClassName}`}
      >
        {preview}
      </div>
    </div>
  );
}

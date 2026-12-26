'use client';

import { useCallback, useEffect, useRef, useState } from 'react';
import styles from './AnalysisScoreGauge.module.css';

type ScoreTone = 'caution' | 'consider' | 'good';

const SIZE = 240;
const CENTER = SIZE / 2;
const RADIUS = 89;
const CIRCUMFERENCE = 2 * Math.PI * RADIUS;
const coordinate = (value: number) => Number(value.toFixed(3));
const TICKS = Array.from({ length: 60 }, (_, index) => {
  const angle = (index / 60) * 2 * Math.PI - Math.PI / 2;
  const inner = index % 5 === 0 ? 105 : 108;
  return {
    x1: coordinate(CENTER + inner * Math.cos(angle)),
    y1: coordinate(CENTER + inner * Math.sin(angle)),
    x2: coordinate(CENTER + 112 * Math.cos(angle)),
    y2: coordinate(CENTER + 112 * Math.sin(angle)),
    major: index % 5 === 0,
  };
});

function clamp(value: number) {
  return Math.max(0, Math.min(100, value));
}

function toneFor(value: number): ScoreTone {
  return value < 60 ? 'caution' : value < 80 ? 'consider' : 'good';
}

function previewLabel(value: number) {
  return value < 60 ? '需要谨慎' : value < 80 ? '可以考虑' : '值得考虑';
}

interface AnalysisScoreGaugeProps {
  value: number;
  level?: string | null;
  budget?: number | null;
  minPrice?: number | null;
  marketScore?: number | null;
}

export function AnalysisScoreGauge({ value, level, budget, minPrice, marketScore }: AnalysisScoreGaugeProps) {
  const actual = clamp(value);
  const [shown, setShown] = useState(actual);
  const [previewing, setPreviewing] = useState(false);
  const shownRef = useRef(actual);
  const draggingRef = useRef(false);
  const frameRef = useRef<number | null>(null);
  const gaugeRef = useRef<SVGSVGElement>(null);
  const reducedMotionRef = useRef(false);

  const cancelRestore = useCallback(() => {
    if (frameRef.current !== null) cancelAnimationFrame(frameRef.current);
    frameRef.current = null;
  }, []);

  const show = useCallback((next: number) => {
    shownRef.current = clamp(next);
    setShown(shownRef.current);
  }, []);

  const restore = useCallback(() => {
    cancelRestore();
    if (reducedMotionRef.current || Math.abs(shownRef.current - actual) < 0.05) {
      show(actual);
      setPreviewing(false);
      return;
    }
    const from = shownRef.current;
    const start = performance.now();
    const step = (now: number) => {
      const progress = Math.min(1, (now - start) / 430);
      show(from + (actual - from) * (1 - Math.pow(1 - progress, 3)));
      if (progress < 1) frameRef.current = requestAnimationFrame(step);
      else {
        frameRef.current = null;
        setPreviewing(false);
      }
    };
    frameRef.current = requestAnimationFrame(step);
  }, [actual, cancelRestore, show]);

  useEffect(() => {
    reducedMotionRef.current = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    return cancelRestore;
  }, [cancelRestore]);

  useEffect(() => {
    if (!draggingRef.current) {
      cancelRestore();
      show(actual);
      setPreviewing(false);
    }
  }, [actual, cancelRestore, show]);

  const valueAt = (event: React.PointerEvent<SVGSVGElement>) => {
    const svg = gaugeRef.current;
    const matrix = svg?.getScreenCTM();
    if (!svg || !matrix) return null;
    const point = svg.createSVGPoint();
    point.x = event.clientX;
    point.y = event.clientY;
    const local = point.matrixTransform(matrix.inverse());
    const dx = local.x - CENTER;
    const dy = local.y - CENTER;
    const angle = (Math.atan2(dy, dx) + Math.PI / 2 + 2 * Math.PI) % (2 * Math.PI);
    return { distance: Math.hypot(dx, dy), value: angle / (2 * Math.PI) * 100 };
  };

  const onPointerDown = (event: React.PointerEvent<SVGSVGElement>) => {
    const point = valueAt(event);
    if (!point || point.distance < 65 || point.distance > 116) return;
    cancelRestore();
    draggingRef.current = true;
    event.currentTarget.setPointerCapture(event.pointerId);
    show(point.value);
    setPreviewing(true);
  };

  const onPointerMove = (event: React.PointerEvent<SVGSVGElement>) => {
    if (!draggingRef.current) return;
    const point = valueAt(event);
    if (point) show(point.value);
  };

  const onPointerEnd = (event: React.PointerEvent<SVGSVGElement>) => {
    if (!draggingRef.current) return;
    draggingRef.current = false;
    if (event.currentTarget.hasPointerCapture(event.pointerId)) {
      event.currentTarget.releasePointerCapture(event.pointerId);
    }
    restore();
  };

  const onKeyDown = (event: React.KeyboardEvent<SVGSVGElement>) => {
    const delta = event.key === 'ArrowUp' || event.key === 'ArrowRight' ? 1
      : event.key === 'ArrowDown' || event.key === 'ArrowLeft' ? -1 : 0;
    if (!delta && event.key !== 'Home' && event.key !== 'End') return;
    event.preventDefault();
    cancelRestore();
    show(event.key === 'Home' ? 0 : event.key === 'End' ? 100 : shownRef.current + delta);
    setPreviewing(true);
  };

  const angle = shown / 100 * 2 * Math.PI - Math.PI / 2;
  const thumbX = CENTER + RADIUS * Math.cos(angle);
  const thumbY = CENTER + RADIUS * Math.sin(angle);
  const budgetLeft = budget != null && minPrice != null ? budget - minPrice : null;
  const tone = toneFor(shown);

  return (
    <div className={styles.root} data-tone={tone}>
      <div className={styles.body}>
        <div className={styles.dial}>
          <svg
            ref={gaugeRef}
            className={styles.gauge}
            viewBox="0 0 240 240"
            role="slider"
            tabIndex={0}
            aria-label="理购值预览"
            aria-description="沿圆环拖动或按方向键预览，松开后恢复真实分数"
            aria-valuemin={0}
            aria-valuemax={100}
            aria-valuenow={Number(shown.toFixed(1))}
            aria-valuetext={`${previewing ? '预览' : '当前'}理购值 ${shown.toFixed(1)}，实际分数 ${actual.toFixed(1)}`}
            onPointerDown={onPointerDown}
            onPointerMove={onPointerMove}
            onPointerUp={onPointerEnd}
            onPointerCancel={onPointerEnd}
            onKeyDown={onKeyDown}
            onKeyUp={(event) => {
              if (event.key.startsWith('Arrow') || event.key === 'Home' || event.key === 'End') restore();
            }}
            onBlur={restore}
          >
            <circle className={styles.track} cx={CENTER} cy={CENTER} r={RADIUS} />
            <circle
              className={styles.arc}
              cx={CENTER}
              cy={CENTER}
              r={RADIUS}
              strokeDasharray={CIRCUMFERENCE}
              strokeDashoffset={CIRCUMFERENCE * (1 - shown / 100)}
              transform={`rotate(-90 ${CENTER} ${CENTER})`}
            />
            {TICKS.map((tick, index) => (
              <line
                key={index}
                className={`${styles.tick} ${tick.major ? styles.major : ''} ${index / TICKS.length <= shown / 100 ? styles.active : ''}`}
                x1={tick.x1} y1={tick.y1} x2={tick.x2} y2={tick.y2}
              />
            ))}
            <circle className={styles.thumb} cx={thumbX} cy={thumbY} r="8" />
            <circle className={styles.thumbCore} cx={thumbX} cy={thumbY} r="2.5" />
          </svg>
          <div className={styles.center} aria-hidden="true">
            <span className={styles.caption}>{previewing ? '预览理购值' : '当前理购值'}</span>
            <span className={styles.number}>{shown.toFixed(1)}</span>
            <span className={styles.scale}>/ 100</span>
          </div>
        </div>
        <div className={styles.details}>
          <span className={styles.micro}>综合判断</span>
          <strong className={styles.grade}>{previewing ? previewLabel(shown) : level || previewLabel(actual)}</strong>
          <div className={styles.rule} />
          {budgetLeft !== null && (
            <div className={styles.detailRow}>
              <span>预算余量</span>
              <strong>{budgetLeft >= 0 ? `¥${budgetLeft.toFixed(0)}` : `超出 ¥${Math.abs(budgetLeft).toFixed(0)}`}</strong>
            </div>
          )}
          {marketScore != null && (
            <div className={styles.detailRow}>
              <span>市场表现</span>
              <strong>{marketScore.toFixed(1)}</strong>
            </div>
          )}
          <p className={styles.hint}>
            <span>{previewing ? '仅用于预览' : '沿圆环拖动预览'}</span>
            <br />松开后恢复真实分数
          </p>
        </div>
      </div>
    </div>
  );
}

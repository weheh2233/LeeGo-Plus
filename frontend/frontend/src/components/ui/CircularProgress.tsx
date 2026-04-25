import React, { useEffect, useRef } from 'react';
import { cn } from '@/lib/utils'; // 假设存在一个工具函数用于合并类名

interface CircularProgressProps {
  value: number;
  size: number;
  strokeWidth: number;
  label: string;
  className?: string;
  labelClassName?: string;
  animateFill?: boolean;
}

const CircularProgress: React.FC<CircularProgressProps> = ({
  value,
  size,
  strokeWidth,
  label,
  className,
  labelClassName,
  animateFill = false,
}) => {
  const circleRef = useRef<SVGCircleElement>(null);

  useEffect(() => {
    if (animateFill && circleRef.current) {
      circleRef.current.style.setProperty('--value', `${value}`);
    }
  }, [value, animateFill]);

  return (
    <div className={`relative w-full h-full ${className || ''}`}>
      <svg viewBox="0 0 100 100" style={{ width: size, height: size }}>
        <circle
          ref={circleRef}
          cx="50"
          cy="50"
          r="45"
          stroke="#ddd"
          strokeWidth={`${strokeWidth}px`}
          fill="none"
          className={animateFill ? 'animate-fill' : ''}
        />
        <circle
          cx="50"
          cy="50"
          r="45"
          stroke={`hsl(${((value / 100) * 120).toFixed(2)}, 100%, 50%)`}
          strokeWidth={`${strokeWidth}px`}
          fill="none"
          strokeLinecap="round"
          className={animateFill ? 'animate-fill' : ''}
          style={{
            strokeDasharray: '1000',
            strokeDashoffset: `calc(1000 - (1000 * ${value} / 100))`,
          }}
        />
      </svg>
      <div className={`absolute inset-0 flex items-center justify-center text-center ${labelClassName || ''}`}>
        <span>{label}</span>
      </div>
    </div>
  );
};

export default CircularProgress;
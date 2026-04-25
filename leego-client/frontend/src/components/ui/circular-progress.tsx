import React, { useEffect, useRef } from 'react';
import './circular-progress.module.css'; // 引入CSS模块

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

  const progressStyle = {
    '--value': value
  } as React.CSSProperties;

  return (
    <div className={`circular-progress-wrapper ${className || ''}`} style={progressStyle}>
      <svg viewBox="0 0 100 100" style={{ width: size, height: size }}>
        <circle
          ref={circleRef}
          className={`circle-bg ${animateFill ? 'animate-fill' : ''}`}
          cx="50"
          cy="50"
          r="45"
          stroke="#ddd"
          strokeWidth={`${strokeWidth}px`}
          fill="none"
        />
        <circle
          className={`circle-progress ${animateFill ? 'animate-fill' : ''}`}
          cx="50"
          cy="50"
          r="45"
          stroke={`hsl(${((value / 100) * 120).toFixed(2)}, 100%, 50%)`}
          strokeWidth={`${strokeWidth}px`}
          fill="none"
          strokeLinecap="round"
          style={{
            strokeDasharray: '1000',
            strokeDashoffset: `calc(1000 - (1000 * ${value} / 100))`,
          }}
        />
      </svg>
      <div className={`progress-label ${labelClassName || ''}`}>{label}</div>
    </div>
  );
};

export default CircularProgress;
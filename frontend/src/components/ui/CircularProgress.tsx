'use client';

import React from 'react';

interface CircularProgressProps {
  value: number;
  size?: number;
  strokeWidth?: number;
  label?: string;
  className?: string;        // 外层容器类名
  labelClassName?: string;   // 标签类名
  valueClassName?: string;   // 数值类名
  animateFill?: boolean;     // 是否动画填充
}

const CircularProgress: React.FC<CircularProgressProps> = ({
  value,
  size = 120,
  strokeWidth = 16,
  label = '理购值',
  className = '',
  labelClassName = 'text-lg',
  valueClassName = 'text-2xl',
  animateFill = false
}) => {
  // 计算颜色 - 从红色(0)到绿色(100)
  const getColor = (val: number) => {
    const percent = val / 100;
    const red = percent < 0.5 ? 255 : Math.floor(255 - (percent - 0.5) * 2 * 255);
    const green = percent > 0.5 ? 255 : Math.floor(percent * 2 * 255);
    return `rgb(${red}, ${green}, 0)`;
  };

  const color = getColor(value);
  
  const radius = (size - strokeWidth) / 2;
  const circumference = radius * 2 * Math.PI;
  const offset = circumference - (value / 100) * circumference;

  const animationClass = animateFill ? 'transition-all duration-1000 ease-out' : '';

  return (
    <div className={`flex flex-col items-center ${className}`}>
      <div className="relative inline-flex items-center justify-center">
        <svg width={size} height={size} viewBox={`0 0 ${size} ${size}`}>
          {/* 背景圆环 */}
          <circle
            cx={size / 2}
            cy={size / 2}
            r={radius}
            stroke="currentColor"
            strokeWidth={strokeWidth}
            fill="none"
            className="text-gray-200"
          />
          {/* 彩色进度圆环 */}
          <circle
            cx={size / 2}
            cy={size / 2}
            r={radius}
            stroke={color}
            strokeWidth={strokeWidth}
            fill="none"
            strokeLinecap="round"
            strokeDasharray={circumference}
            strokeDashoffset={offset}
            transform={`rotate(-90 ${size / 2} ${size / 2})`}
            className={animationClass}
          />
        </svg>
        {/* 中心数值和标签 */}
        <div className="absolute inset-0 flex flex-col items-center justify-center">
          <span className={`${valueClassName} font-bold ${animationClass}`} style={{ color }}>
            {value}
          </span>
          <span className={`mt-[-8px] ${labelClassName}`} style={{ color: '#6b7280' }}>{label}</span>
        </div>
      </div>
    </div>
  );
};

export default CircularProgress;
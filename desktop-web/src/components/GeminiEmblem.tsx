import React, { useId } from 'react';

interface GeminiEmblemProps {
  size?: number;
  className?: string;
  analyzing?: boolean;
  active?: boolean;
}

export const GeminiEmblem: React.FC<GeminiEmblemProps> = ({
  size,
  className = 'w-4 h-4',
  analyzing = false,
  active = false,
}) => {
  const uid = useId().replace(/:/g, '');
  const gradId = `gvpl-gemini-grad-${uid}`;
  const sparkGradId = `gvpl-gemini-spark-${uid}`;

  return (
    <svg
      viewBox="0 0 28 28"
      fill="none"
      aria-hidden="true"
      style={size ? { width: size, height: size } : undefined}
      className={`${className} ${analyzing ? 'gvpl-gemini-emblem-analyzing' : 'gvpl-gemini-emblem'}`}
    >
      <defs>
        <linearGradient id={gradId} x1="3" y1="3" x2="25" y2="25" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor={active ? '#FFFFFF' : '#2563EB'} />
          <stop offset="52%" stopColor={active ? '#E0F2FE' : '#0EA5E9'} />
          <stop offset="100%" stopColor={active ? '#C7D2FE' : '#6366F1'} />
        </linearGradient>
        <linearGradient id={sparkGradId} x1="18" y1="2" x2="26" y2="10" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor={active ? '#FFFFFF' : '#38BDF8'} />
          <stop offset="100%" stopColor={active ? '#E0E7FF' : '#4F46E5'} />
        </linearGradient>
      </defs>
      {/* Primary four-point Gemini star */}
      <path
        d="M13 2.6C13.6 8.2 15.8 10.4 21.4 11C15.8 11.6 13.6 13.8 13 19.4C12.4 13.8 10.2 11.6 4.6 11C10.2 10.4 12.4 8.2 13 2.6Z"
        fill={`url(#${gradId})`}
      />
      {/* Secondary accent micro-star */}
      <path
        className="gvpl-gemini-spark-accent"
        d="M22.2 16.2C22.48 18.6 23.4 19.52 25.8 19.8C23.4 20.08 22.48 21 22.2 23.4C21.92 21 21 20.08 18.6 19.8C21 19.52 21.92 18.6 22.2 16.2Z"
        fill={`url(#${sparkGradId})`}
      />
    </svg>
  );
};

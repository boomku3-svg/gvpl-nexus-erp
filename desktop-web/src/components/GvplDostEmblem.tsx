import React, { useId } from 'react';

export type DostMascotMood = 'IDLE' | 'LISTENING' | 'THINKING' | 'EXPLAINING' | 'SUCCESS' | 'WITTY';
export type DostVisualState = DostMascotMood;

interface GvplDostEmblemProps {
  size?: number;
  className?: string;
  mood?: DostMascotMood;
  state?: DostMascotMood;
  analyzing?: boolean;
  active?: boolean;
  label?: string;
}

/**
 * Custom animated vector mascot for GVPL Dost (zero Unicode emojis).
 * Crisp geometric engineering face/core with 6 expressive motion states.
 */
export const GvplDostEmblem: React.FC<GvplDostEmblemProps> = ({
  size,
  className = 'w-6 h-6',
  mood,
  state,
  analyzing = false,
  active = false,
  label = 'GVPL Dost AI Companion',
}) => {
  const uid = useId().replace(/:/g, '');
  const shellGradId = `gvpl-dost-shell-${uid}`;
  const visorGradId = `gvpl-dost-visor-${uid}`;
  const sparkGradId = `gvpl-dost-spark-${uid}`;

  const effectiveMood: DostMascotMood = mood || state || (analyzing ? 'THINKING' : 'IDLE');

  const rootMotionClass =
    effectiveMood === 'THINKING'
      ? 'gvpl-dost-thinking'
      : effectiveMood === 'LISTENING'
        ? 'gvpl-dost-listening'
        : effectiveMood === 'EXPLAINING'
          ? 'gvpl-dost-explaining'
          : effectiveMood === 'SUCCESS'
            ? 'gvpl-dost-success'
            : effectiveMood === 'WITTY'
              ? 'gvpl-dost-witty'
              : 'gvpl-dost-idle';

  const eyeColor =
    effectiveMood === 'SUCCESS'
      ? '#34D399'
      : effectiveMood === 'LISTENING'
        ? '#F59E0B'
        : effectiveMood === 'EXPLAINING'
          ? '#38BDF8'
          : active
            ? '#FFFFFF'
            : '#E0F2FE';

  const accentColor =
    effectiveMood === 'SUCCESS'
      ? '#10B981'
      : effectiveMood === 'LISTENING'
        ? '#F59E0B'
        : effectiveMood === 'EXPLAINING'
          ? '#0EA5E9'
          : '#38BDF8';

  return (
    <svg
      viewBox="0 0 36 36"
      fill="none"
      role="img"
      aria-label={label}
      style={size ? { width: size, height: size } : undefined}
      className={`${className} ${rootMotionClass} shrink-0`}
    >
      <defs>
        <linearGradient id={shellGradId} x1="4" y1="4" x2="32" y2="32" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor={active ? '#1D4ED8' : '#2563EB'} />
          <stop offset="55%" stopColor={active ? '#0284C7' : '#0EA5E9'} />
          <stop offset="100%" stopColor={active ? '#4338CA' : '#4F46E5'} />
        </linearGradient>
        <linearGradient id={visorGradId} x1="8" y1="12" x2="28" y2="25" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor="#0F172A" />
          <stop offset="100%" stopColor="#1E293B" />
        </linearGradient>
        <linearGradient id={sparkGradId} x1="25" y1="2" x2="34" y2="11" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor="#FDE68A" />
          <stop offset="100%" stopColor={accentColor} />
        </linearGradient>
      </defs>

      {/* Listening acoustic halo */}
      {effectiveMood === 'LISTENING' && (
        <circle
          cx="18"
          cy="19"
          r="15.5"
          stroke="#F59E0B"
          strokeWidth="1.5"
          strokeDasharray="4 3"
          className="gvpl-dost-orbit"
        />
      )}

      {/* Antenna / Valve stem crest */}
      <path
        d="M18 4.2V8.2"
        stroke={accentColor}
        strokeWidth="2.1"
        strokeLinecap="round"
      />
      <circle cx="18" cy="3.8" r="2.1" fill={accentColor} className="gvpl-gemini-spark-accent" />

      {/* Outer precision rounded-hex bot head */}
      <rect
        x="5"
        y="8"
        width="26"
        height="22"
        rx="8.5"
        fill={`url(#${shellGradId})`}
        stroke={active ? '#FFFFFF' : '#93C5FD'}
        strokeOpacity={active ? 0.85 : 0.45}
        strokeWidth="1.2"
      />

      {/* Side ear bolts (industrial touch) */}
      <rect x="2.5" y="15.5" width="2.5" height="7" rx="1.2" fill={accentColor} />
      <rect x="31" y="15.5" width="2.5" height="7" rx="1.2" fill={accentColor} />

      {/* Dark glass visor */}
      <rect x="8.5" y="12.2" width="19" height="12.6" rx="5.2" fill={`url(#${visorGradId})`} />

      {/* Expressive eyes based on mood */}
      {effectiveMood === 'THINKING' ? (
        <>
          <circle cx="13.5" cy="17.5" r="1.7" fill={eyeColor} className="gvpl-dost-think-dot-1" />
          <circle cx="18" cy="17.5" r="1.7" fill={eyeColor} className="gvpl-dost-think-dot-2" />
          <circle cx="22.5" cy="17.5" r="1.7" fill={eyeColor} className="gvpl-dost-think-dot-3" />
        </>
      ) : effectiveMood === 'WITTY' ? (
        <>
          {/* Left playful wink arc */}
          <path d="M11.8 17.6C12.7 16.3 14.3 16.3 15.2 17.6" stroke={eyeColor} strokeWidth="1.9" strokeLinecap="round" />
          {/* Right bright eye */}
          <circle cx="22.4" cy="17.3" r="1.9" fill={eyeColor} />
          {/* Cheeky grin */}
          <path d="M14.2 21.1C16 22.7 20.1 22.7 22.1 20.8" stroke="#38BDF8" strokeWidth="1.6" strokeLinecap="round" />
        </>
      ) : effectiveMood === 'SUCCESS' ? (
        <>
          <path d="M11.8 17.7C12.6 16.1 14.4 16.1 15.2 17.7" stroke={eyeColor} strokeWidth="1.9" strokeLinecap="round" />
          <path d="M20.8 17.7C21.6 16.1 23.4 16.1 24.2 17.7" stroke={eyeColor} strokeWidth="1.9" strokeLinecap="round" />
          <path d="M14.3 20.9C16.1 22.8 19.9 22.8 21.7 20.9" stroke={eyeColor} strokeWidth="1.7" strokeLinecap="round" />
        </>
      ) : effectiveMood === 'EXPLAINING' ? (
        <>
          <circle cx="13.6" cy="17.1" r="1.9" fill={eyeColor} />
          <circle cx="22.4" cy="17.1" r="1.9" fill={eyeColor} />
          {/* Little curious/explaining mouth */}
          <rect x="15.8" y="20.6" width="4.4" height="2" rx="1" fill={eyeColor} />
        </>
      ) : (
        <>
          {/* Friendly idle / listening eyes + warm smile */}
          <ellipse cx="13.6" cy="17.2" rx="1.75" ry="2.1" fill={eyeColor} className="gvpl-dost-blink" />
          <ellipse cx="22.4" cy="17.2" rx="1.75" ry="2.1" fill={eyeColor} className="gvpl-dost-blink" />
          <path d="M14.8 21.1C16.4 22.4 19.6 22.4 21.2 21.1" stroke={eyeColor} strokeWidth="1.55" strokeLinecap="round" />
        </>
      )}

      {/* Corner four-point Gemini micro-sparkle */}
      <path
        className="gvpl-gemini-spark-accent"
        d="M30.2 3.2C30.5 5.4 31.3 6.2 33.5 6.5C31.3 6.8 30.5 7.6 30.2 9.8C29.9 7.6 29.1 6.8 26.9 6.5C29.1 6.2 29.9 5.4 30.2 3.2Z"
        fill={`url(#${sparkGradId})`}
      />
    </svg>
  );
};

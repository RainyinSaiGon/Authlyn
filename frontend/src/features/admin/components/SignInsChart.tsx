import { useState } from 'react';
import { formatUtcDay } from '@/features/admin/format';

const WIDTH = 500;
const HEIGHT = 140;

/** Sign-ins per UTC day as bars. Hovering names a day; screen readers get the same numbers as a table. */
export function SignInsChart({ days }: { days: { date: string; count: number }[] }) {
  const [hovered, setHovered] = useState<number | null>(null);
  const max = Math.max(...days.map((d) => d.count), 0);

  if (max === 0) {
    return (
      <p className="m-0 h-[176px] flex items-center justify-center text-fg-3 text-[13px]">
        No sign-ins in this period.
      </p>
    );
  }

  const slot = WIDTH / days.length;
  const gap = Math.min(2, slot * 0.25);
  const day = hovered === null ? undefined : days[hovered];

  return (
    <div>
      <div aria-hidden="true">
        <div className="flex justify-between font-mono text-[11.5px] text-fg-3 mb-[6px]">
          <span>{day ? `${formatUtcDay(day.date)}: ${day.count}` : `Most in a day: ${max}`}</span>
        </div>
        <svg
          viewBox={`0 0 ${WIDTH} ${HEIGHT}`}
          preserveAspectRatio="none"
          className="w-full h-[140px] block border-b border-border"
          onMouseLeave={() => setHovered(null)}
        >
          {days.map((d, i) => {
            const height = (d.count / max) * (HEIGHT - 4);
            return (
              <g key={d.date} onMouseEnter={() => setHovered(i)}>
                <rect x={i * slot} y={0} width={slot} height={HEIGHT} fill="transparent" />
                <rect
                  x={i * slot + gap / 2}
                  y={HEIGHT - height}
                  width={slot - gap}
                  height={height}
                  className="fill-accent"
                  opacity={hovered === null || hovered === i ? 1 : 0.55}
                />
              </g>
            );
          })}
        </svg>
        <div className="flex justify-between font-mono text-[11.5px] text-fg-3 mt-[6px]">
          <span>{formatUtcDay(days[0]!.date)}</span>
          <span>{formatUtcDay(days[days.length - 1]!.date)}</span>
        </div>
      </div>
      <table className="sr-only">
        <caption>Sign-ins per day (UTC)</caption>
        <thead><tr><th>Day</th><th>Sign-ins</th></tr></thead>
        <tbody>
          {days.map((d) => <tr key={d.date}><td>{formatUtcDay(d.date)}</td><td>{d.count}</td></tr>)}
        </tbody>
      </table>
    </div>
  );
}

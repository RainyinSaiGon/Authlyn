import { useId, useState } from 'react';
import { formatUtcDay } from '@/shared/format';

type Day = { date: string; count: number };

export function SignInsChart({ days }: { days: Day[] }) {
  const [index, setIndex] = useState<number | null>(null);
  const gradient = useId();
  const max = Math.max(...days.map(d => d.count), 0);
  if (!max) return <p className="empty-chart">No sign-ins in this period.</p>;

  const x = (i: number) => days.length === 1 ? 300 : i * 600 / (days.length - 1);
  const y = (d: Day) => 184 - 166 * d.count / max;
  const points = days.map((d, i) => `${x(i)},${y(d)}`).join(' ');
  const active = Math.min(index ?? days.length - 1, days.length - 1);
  const day = days[active]!;
  const label = `${formatUtcDay(day.date)} · ${day.count.toLocaleString('en')} sign-ins`;

  return (
    <div className="trend">
      <div className="chart-value">{label}</div>
      <div className="plot" onMouseLeave={() => setIndex(null)}
        onMouseMove={event => {
          const { left, width } = event.currentTarget.getBoundingClientRect();
          setIndex(Math.max(0, Math.round((event.clientX - left) / width * (days.length - 1))));
        }}>
        <svg aria-hidden="true" viewBox="0 0 600 190" preserveAspectRatio="none">
          <defs>
            <linearGradient id={gradient} x2="0" y2="1">
              <stop stopColor="#8975ff" stopOpacity=".42" /><stop offset="1" stopColor="#8975ff" stopOpacity=".01" />
            </linearGradient>
          </defs>
          {[18, 59, 100, 142, 184].map(pos => <path key={pos} d={`M0 ${pos}h600`} stroke="#383945" strokeDasharray="4 5" />)}
          {days.length > 1 && <>
            <polygon points={`0,184 ${points} 600,184`} fill={`url(#${gradient})`} />
            <polyline points={points} fill="none" stroke="#a69bff" strokeWidth="2.5" vectorEffect="non-scaling-stroke" strokeLinejoin="round" />
          </>}
          <path d={`M${x(active)} ${y(day)}V184`} stroke="#afa7ff" strokeDasharray="4 4" />
        </svg>
        <i style={{ left: x(active) / 6 + '%', top: y(day) / 1.9 + '%' }} />
        {days.length > 1 && <input type="range" aria-label="Inspect sign-ins by day" aria-valuetext={label}
          min={0} max={days.length-1} value={active} onChange={e => setIndex(e.currentTarget.valueAsNumber)} />}
      </div>
      <div className="flex justify-between text-xs text-fg-3">
        <span>{formatUtcDay(days[0]!.date)}</span>
        {days.length > 2 && <span>{formatUtcDay(days[Math.floor(days.length / 2)]!.date)}</span>}
        {days.length > 1 && <span>{formatUtcDay(days[days.length - 1]!.date)}</span>}
      </div>
      <table className="sr-only">
        <caption>Sign-ins per day (UTC)</caption>
        <thead><tr><th>Day</th><th>Sign-ins</th></tr></thead>
        <tbody>{days.map(d => <tr key={d.date}><td>{formatUtcDay(d.date)}</td><td>{d.count}</td></tr>)}</tbody>
      </table>
    </div>
  );
}

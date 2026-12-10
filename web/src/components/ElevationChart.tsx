import { useEffect, useRef } from 'react';
import {
  Chart,
  Filler,
  LinearScale,
  LineController,
  LineElement,
  PointElement,
  Tooltip,
} from 'chart.js';
import { useT } from '../i18n';

Chart.register(LineController, LineElement, PointElement, LinearScale, Filler, Tooltip);

interface Props {
  /** [distance from start in m, elevation in m] */
  profile: [number, number][];
}

/** Elevation along the route (Chart.js), distance in km on the x axis. */
export function ElevationChart({ profile }: Props) {
  const canvas = useRef<HTMLCanvasElement>(null);
  const t = useT();
  const xLabel = t('distanceAxis');
  const yLabel = t('elevationAxis');

  useEffect(() => {
    if (!canvas.current || profile.length < 2) return;
    const chart = new Chart(canvas.current, {
      type: 'line',
      data: {
        datasets: [
          {
            data: profile.map(([d, e]) => ({ x: d / 1000, y: e })),
            borderColor: '#0f766e',
            backgroundColor: 'rgba(15, 118, 110, 0.15)',
            fill: 'start',
            pointRadius: 0,
            borderWidth: 2,
            tension: 0.2,
          },
        ],
      },
      options: {
        animation: false,
        maintainAspectRatio: false,
        parsing: false,
        scales: {
          x: {
            type: 'linear',
            min: 0,
            max: profile[profile.length - 1][0] / 1000,
            title: { display: true, text: xLabel },
            ticks: { maxTicksLimit: 8 },
          },
          y: { type: 'linear', title: { display: true, text: yLabel }, grace: '10%' },
        },
        plugins: {
          tooltip: {
            intersect: false,
            mode: 'index',
            callbacks: {
              title: (items) => `${(items[0].parsed.x ?? 0).toFixed(2)} km`,
              label: (item) => `${Math.round(item.parsed.y ?? 0)} m`,
            },
          },
        },
      },
    });
    return () => chart.destroy();
  }, [profile, xLabel, yLabel]);

  if (profile.length < 2) return null;
  return (
    <div className="chart">
      <canvas ref={canvas} aria-label={t('elevation')} role="img" />
    </div>
  );
}

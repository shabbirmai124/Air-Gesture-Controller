export type StatusLevel = 'nominal' | 'stable' | 'optimal' | 'active' | 'warning';

export interface TelemetryCardConfig {
  id: string;
  eyebrow: string;
  label: string;
  unit: string;
  baseValue: number;
  variance: number;
  decimals: number;
  statusText: string;
  statusLevel: StatusLevel;
  accent: 'cyan' | 'amber';
  /** Local anchor on the hologram (meters, bottom-center origin) */
  anchor: [number, number, number];
  /** Offset of the floating card center relative to the portal root (meters) */
  cardOffset: [number, number, number];
  subsystem: string;
  description: string;
  minRange: number;
  maxRange: number;
  specs: Array<{ key: string; value: string }>;
}

/**
 * Single centralized configuration for Desk Hologram Portal.
 * Swap customModelUrl (.glb), quickLookUsdzUrl (.usdz), or telemetryEndpoint here.
 */
export const CONFIG = {
  projectName: 'Desk Hologram Portal',
  subtitle: 'Turbine Telemetry Core Mk. IV',

  /** Optional drop-in GLB model (supports Draco + KTX2 compression). Empty string uses procedural turbine. */
  customModelUrl: '',
  /** Optional Draco decoder base path when using custom Draco-compressed GLB files. */
  dracoDecoderPath: '',
  /** Optional KTX2 Basis transcoder base path when using custom KTX2-textured GLB files. */
  ktx2TranscoderPath: '',
  /** Optional Apple AR Quick Look .usdz file URL for native iOS Safari quick-view handoff. */
  quickLookUsdzUrl: '',
  /** Optional live JSON telemetry endpoint returning { values: Record<string, number> }. */
  telemetryEndpoint: '',

  /** Real-world spatial scale in meters */
  dimensions: {
    emitterDiameter: 0.28,
    hologramHeight: 0.28,
    hologramBoundRadius: 0.135,
    cameraNear: 0.05,
    cameraFar: 25,
    minScale: 0.6,
    maxScale: 1.6,
    revealDurationSec: 1.8,
  },

  theme: {
    cyan: 0x00f0ff,
    cyanHex: '#00F0FF',
    amber: 0xffb020,
    amberHex: '#FFB020',
    obsidianBg: 0x050a12,
    obsidianHex: '#050a12',
  },

  /** Live telemetry refresh ceiling (Hz) */
  telemetryUpdateHz: 1,

  cards: [
    {
      id: 'velocity',
      eyebrow: 'ROTOR STAGE 1',
      label: 'Core Velocity',
      unit: 'RPM',
      baseValue: 14106,
      variance: 185,
      decimals: 0,
      statusText: 'Nominal',
      statusLevel: 'nominal',
      accent: 'cyan',
      anchor: [-0.042, 0.168, 0.088],
      cardOffset: [-0.245, 0.258, 0.05],
      subsystem: 'Wide-Chord Fan Assembly',
      description:
        'Primary swept titanium fan rotor balanced to 0.02 g-mm residual eccentricity with active magnetic bearing damping.',
      minRange: 10000,
      maxRange: 18000,
      specs: [
        { key: 'Blade Count', value: '20 swept airfoil' },
        { key: 'Bearing Type', value: 'Active Magnetic' },
        { key: 'Harmonic Load', value: '0.14 IPS peak' },
      ],
    },
    {
      id: 'thermal',
      eyebrow: 'COMBUSTION CHAMBER',
      label: 'Thermal Output',
      unit: '°C',
      baseValue: 644,
      variance: 11,
      decimals: 0,
      statusText: 'Stable',
      statusLevel: 'stable',
      accent: 'amber',
      anchor: [0.04, 0.156, -0.038],
      cardOffset: [0.242, 0.256, -0.02],
      subsystem: 'Annular Core Liner',
      description:
        'Ceramic-matrix composite liner continuously monitored across 12 optical pyrometer channels for uniform flame distribution.',
      minRange: 420,
      maxRange: 880,
      specs: [
        { key: 'Margin to Limit', value: '+136 °C' },
        { key: 'Cooling Bleed', value: '8.4% mass flow' },
        { key: 'Liner Coating', value: 'Yttria-Zirconia' },
      ],
    },
    {
      id: 'efficiency',
      eyebrow: 'THERMODYNAMICS',
      label: 'Energy Efficiency',
      unit: '%',
      baseValue: 94.6,
      variance: 0.45,
      decimals: 1,
      statusText: 'Optimal',
      statusLevel: 'optimal',
      accent: 'cyan',
      anchor: [-0.072, 0.132, 0.036],
      cardOffset: [-0.255, 0.116, 0.02],
      subsystem: 'Bypass Flow Recovery',
      description:
        'Variable-geometry chevron exhaust maintains peak bypass pressure ratio under fluctuating desktop load profiles.',
      minRange: 80,
      maxRange: 100,
      specs: [
        { key: 'Pressure Ratio', value: '19.4 : 1' },
        { key: 'Exhaust Velocity', value: '412 m/s' },
        { key: 'Loss Factor', value: '0.054 Cp' },
      ],
    },
    {
      id: 'maintenance',
      eyebrow: 'DIAGNOSTICS',
      label: 'Maintenance Cycle',
      unit: 'd',
      baseValue: 14,
      variance: 0,
      decimals: 0,
      statusText: 'Active',
      statusLevel: 'active',
      accent: 'amber',
      anchor: [0.048, 0.136, -0.104],
      cardOffset: [0.248, 0.116, -0.05],
      subsystem: 'Chevron Exhaust Nozzle',
      description:
        'Scheduled borescope inspection and sensor zero-calibration remaining based on cumulative thermal cycle fatigue model.',
      minRange: 0,
      maxRange: 60,
      specs: [
        { key: 'Cycle Count', value: '1,284 hrs' },
        { key: 'Next Action', value: 'Borescope Check' },
        { key: 'Oil Pressure', value: '4.18 bar' },
      ],
    },
  ] as TelemetryCardConfig[],
} as const;

export type TrackingTier = 'webxr' | 'camera' | 'studio';

export interface DeviceCapabilities {
  recommendedTier: TrackingTier;
  webxrSupported: boolean;
  cameraSupported: boolean;
  isIOS: boolean;
  isAndroid: boolean;
  isMobile: boolean;
  isInAppBrowser: boolean;
  inAppBrowserName: string | null;
  reducedMotion: boolean;
  isSoftwareGl: boolean;
}

const IN_APP_PATTERNS: Array<{ name: string; regex: RegExp }> = [
  { name: 'Instagram', regex: /Instagram/i },
  { name: 'TikTok', regex: /TikTok|BytedanceWebview|musical_ly/i },
  { name: 'Facebook', regex: /FBAN|FBAV|FB_IAB/i },
  { name: 'Messenger', regex: /Messenger/i },
  { name: 'LinkedIn', regex: /LinkedInApp/i },
  { name: 'WeChat', regex: /MicroMessenger/i },
  { name: 'LINE', regex: /\bLine\//i },
];

export function detectSoftwareWebGL(): boolean {
  try {
    const canvas = document.createElement('canvas');
    const gl = canvas.getContext('webgl2') || canvas.getContext('webgl');
    if (!gl) return true;
    const ext = gl.getExtension('WEBGL_debug_renderer_info');
    const param = ext ? ext.UNMASKED_RENDERER_WEBGL : gl.RENDERER;
    const rendererStr = String(gl.getParameter(param) || '');
    gl.getExtension('WEBGL_lose_context')?.loseContext();
    return /SwiftShader|llvmpipe|softpipe|Software|Basic Render/i.test(rendererStr);
  } catch {
    return true;
  }
}

export function detectInAppBrowser(ua: string): { isInApp: boolean; name: string | null } {
  for (const entry of IN_APP_PATTERNS) {
    if (entry.regex.test(ua)) {
      return { isInApp: true, name: entry.name };
    }
  }
  return { isInApp: false, name: null };
}

export async function probeCapabilities(): Promise<DeviceCapabilities> {
  const ua = navigator.userAgent || '';
  const isIOS =
    /iPad|iPhone|iPod/.test(ua) ||
    (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1);
  const isAndroid = /Android/i.test(ua);
  const isMobile =
    isIOS ||
    isAndroid ||
    (window.matchMedia('(pointer: coarse)').matches && window.innerWidth < 1024);

  const { isInApp: isInAppBrowser, name: inAppBrowserName } = detectInAppBrowser(ua);
  const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  const isSoftwareGl = detectSoftwareWebGL();

  let webxrSupported = false;
  if ('xr' in navigator && navigator.xr) {
    try {
      webxrSupported = await navigator.xr.isSessionSupported('immersive-ar');
    } catch {
      webxrSupported = false;
    }
  }

  const cameraSupported = Boolean(
    window.isSecureContext &&
      navigator.mediaDevices &&
      typeof navigator.mediaDevices.getUserMedia === 'function',
  );

  let recommendedTier: TrackingTier = 'studio';
  if (webxrSupported) {
    recommendedTier = 'webxr';
  } else if (isMobile && cameraSupported) {
    recommendedTier = 'camera';
  } else {
    recommendedTier = 'studio';
  }

  return {
    recommendedTier,
    webxrSupported,
    cameraSupported,
    isIOS,
    isAndroid,
    isMobile,
    isInAppBrowser,
    inAppBrowserName,
    reducedMotion,
    isSoftwareGl,
  };
}

"use client";

import {
  type CSSProperties,
  type ReactNode,
  useEffect,
  useId,
  useState,
  useSyncExternalStore,
} from "react";

import {
  createDisplacementMap,
  type GlassEffect,
  glassGradientAngle,
  glassMaxShift,
  supportsGlassRefraction,
} from "@/lib/liquid-glass";

import styles from "./liquidGlass.module.css";

type GlassSize = { width: number; height: number; radius: number; map: string };

/** 채널 하나만 남기는 행렬(알파는 그대로) */
const CHANNEL = {
  red: "1 0 0 0 0  0 0 0 0 0  0 0 0 0 0  0 0 0 1 0",
  green: "0 0 0 0 0  0 1 0 0 0  0 0 0 0 0  0 0 0 1 0",
  blue: "0 0 0 0 0  0 0 0 0 0  0 0 1 0 0  0 0 0 1 0",
} as const;

const noopSubscribe = () => () => {};

type LiquidGlassOptions = {
  /** 굴절을 못 그리는 브라우저(사파리 등)의 흐림(px). 피그마 흐림이 더 크면 그 값을 쓴다 */
  fallbackBlur?: number;
  /**
   * false면 굴절 지도를 만들지 않고 흐림 유리로 둔다. 숨겨 둔 요소(닫힌 메뉴 등)는 보이기 직전에 true로 바꿔
   * 첫 로딩에 지도 계산(픽셀마다 도는 캔버스 작업)을 하지 않게 한다(#537). 기본 true
   */
  enabled?: boolean;
};

/**
 * 요소에 리퀴드 글라스(피그마 GLASS 이펙트)를 건다. 쓰는 법:
 *   const { ref, style, layers } = useLiquidGlass<HTMLButtonElement>(FIGMA_GLASS);
 *   <button ref={ref} style={style} className={…position과 border-radius가 있는 클래스}>{layers}…</button>
 * - 크로뮴: 요소 크기·모서리에 맞춘 변위 지도로 가장자리 굴절·분산(+피그마 흐림)을 backdrop-filter: url()로 그린다.
 *   크기가 바뀌면(글자 바뀜·폭 애니메이션) 지도를 다시 만든다.
 * - 그 밖의 브라우저: 흐림 유리(blur + saturate)로 대신한다.
 * - layers: 빛 반사 테두리·광택·투명도 줄이기 겹. 요소 첫 자식으로 넣는다(내용 아래에 깔린다).
 * 요소의 채우기 색·그림자는 쓰는 쪽 CSS에 둔다. 요소의 backdrop-filter는 이 훅이 정하므로 CSS에 두지 않는다.
 * 돌려준 값은 낱개로 받아 쓴다(ref가 든 묶음을 렌더 중에 읽으면 React 컴파일러 규칙에 걸린다).
 */
export function useLiquidGlass<T extends HTMLElement>(
  effect: GlassEffect,
  { fallbackBlur = 3, enabled = true }: LiquidGlassOptions = {},
) {
  // 콜백 ref: 요소가 다시 붙으면 그 요소에 다시 건다. element는 이벤트 처리에서도 쓸 수 있다
  const [element, setElement] = useState<T | null>(null);
  const filterId = `liquid-glass-${useId().replace(/[^a-zA-Z0-9_-]/g, "")}`;
  // 서버·첫 그림에서는 false(흐림 유리), 브라우저에서 크로뮴이면 true
  const canRefract = useSyncExternalStore(noopSubscribe, supportsGlassRefraction, () => false);
  const [size, setSize] = useState<GlassSize | null>(null);
  const { depth } = effect;

  useEffect(() => {
    if (!element || !canRefract || !enabled) return;
    let frame = 0;
    const update = () => {
      frame = 0;
      // 변형(scale·이동 애니메이션)과 상관없는 레이아웃 크기
      const width = element.offsetWidth;
      const height = element.offsetHeight;
      if (width === 0 || height === 0) return;
      const radius = Number.parseFloat(getComputedStyle(element).borderTopLeftRadius) || 0;
      setSize((prev) => {
        if (prev && prev.width === width && prev.height === height && prev.radius === radius) {
          return prev;
        }
        const map = createDisplacementMap(width, height, { radius, depth });
        return map ? { width, height, radius, map } : prev;
      });
    };
    const observer = new ResizeObserver(() => {
      if (!frame) frame = requestAnimationFrame(update);
    });
    observer.observe(element);
    return () => {
      observer.disconnect();
      cancelAnimationFrame(frame);
    };
  }, [element, canRefract, depth, enabled]);

  const refracting = canRefract && enabled && size !== null;
  const backdrop = refracting
    ? `url(#${filterId})`
    : `blur(${Math.max(effect.frost / 2, fallbackBlur)}px) saturate(160%)`;
  // 광택 중심: 빛이 오는 쪽 위 가장자리(빛 0°=가운데 위, -45°=왼쪽 18% 위)
  const lightRad = (effect.lightAngle * Math.PI) / 180;
  const style = {
    isolation: "isolate",
    backdropFilter: backdrop,
    WebkitBackdropFilter: backdrop,
    "--glass-angle": `${glassGradientAngle(effect)}deg`,
    "--glass-light": effect.lightIntensity,
    "--glass-sheen-x": `${(50 + 45 * Math.sin(lightRad)).toFixed(1)}%`,
    "--glass-sheen-y": `${Math.max(0, 50 - 70 * Math.cos(lightRad)).toFixed(1)}%`,
  } as CSSProperties;

  const layers: ReactNode = (
    <>
      {refracting && <GlassFilter id={filterId} effect={effect} size={size} />}
      <span className={`${styles.layer} ${styles.solid}`} aria-hidden="true" />
      <span className={`${styles.layer} ${styles.sheen}`} aria-hidden="true" />
      <span className={`${styles.layer} ${styles.rim}`} aria-hidden="true" />
    </>
  );

  return { ref: setElement, element, style, layers };
}

const HIDDEN_SVG: CSSProperties = { position: "absolute", width: 0, height: 0, overflow: "hidden" };

/**
 * 뒤 배경 → (피그마 흐림) → 변위 지도대로 옮기기를 빨강·초록·파랑마다 조금씩 다른 세기로 한 뒤 screen으로 합친다.
 * 세 채널을 합치면 원래 색이 되고, 가장자리에서만 채널이 어긋나 무지개 번짐(분산)이 생긴다.
 */
function GlassFilter({ id, effect, size }: { id: string; effect: GlassEffect; size: GlassSize }) {
  const scale = glassMaxShift(effect, size.width, size.height) * 2;
  const spread = effect.dispersion * 0.15;
  const source = effect.frost > 0 ? "frosted" : "SourceGraphic";
  return (
    <svg width="0" height="0" aria-hidden="true" focusable="false" style={HIDDEN_SVG}>
      <filter
        id={id}
        x="0"
        y="0"
        width={size.width}
        height={size.height}
        filterUnits="userSpaceOnUse"
        primitiveUnits="userSpaceOnUse"
        colorInterpolationFilters="sRGB"
      >
        {effect.frost > 0 && (
          <feGaussianBlur
            in="SourceGraphic"
            stdDeviation={effect.frost / 2}
            edgeMode="duplicate"
            result="frosted"
          />
        )}
        <feImage
          href={size.map}
          x="0"
          y="0"
          width={size.width}
          height={size.height}
          preserveAspectRatio="none"
          result="map"
        />
        <ShiftedChannel source={source} channel="red" scale={scale * (1 + spread)} />
        <ShiftedChannel source={source} channel="green" scale={scale} />
        <ShiftedChannel source={source} channel="blue" scale={scale * (1 - spread)} />
        <feBlend in="red" in2="green" mode="screen" result="redGreen" />
        <feBlend in="redGreen" in2="blue" mode="screen" />
      </filter>
    </svg>
  );
}

function ShiftedChannel({
  source,
  channel,
  scale,
}: {
  source: string;
  channel: keyof typeof CHANNEL;
  scale: number;
}) {
  return (
    <>
      <feDisplacementMap
        in={source}
        in2="map"
        scale={scale}
        xChannelSelector="R"
        yChannelSelector="G"
        result={`${channel}Shifted`}
      />
      <feColorMatrix
        in={`${channel}Shifted`}
        type="matrix"
        values={CHANNEL[channel]}
        result={channel}
      />
    </>
  );
}

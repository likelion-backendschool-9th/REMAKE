// 리퀴드 글라스(피그마 GLASS 이펙트)를 웹에서 그리기 위한 값과 변위 지도. 그리는 쪽은 app/_components/LiquidGlass.
// - 굴절·분산: 요소 크기·모서리에 맞춘 변위 지도(이 파일) + SVG 필터(feDisplacementMap)를 backdrop-filter: url()로 건다.
//   이 방식은 크로뮴 계열(안드로이드 앱 TWA·크롬·엣지·삼성 인터넷)만 그린다. 사파리·파이어폭스는 흐림 유리로 대신한다.
// - 빛(lightAngle·lightIntensity): 테두리 반사와 윗면 광택(CSS)으로 그린다.

/** 피그마 GLASS 이펙트 값. 노드마다 effects에서 그대로 옮긴다 */
export type GlassEffect = {
  /** 가장자리에서 배경을 끌어오는 세기(0~1) */
  refraction: number;
  /** 가장자리에서 이만큼(px) 안쪽까지 휜다 */
  depth: number;
  /** 빨강·파랑을 조금 다르게 휘어 가장자리에 색 번짐을 만든다(0~1) */
  dispersion: number;
  /** 빛이 오는 방향(도). 0=위, -45(=315)=왼쪽 위 */
  lightAngle: number;
  /** 반사 세기(0~1) */
  lightIntensity: number;
  /** 피그마 radius(흐림, px). 0이면 흐리지 않는다 */
  frost: number;
};

/**
 * 굴절 필터를 그릴 수 있는 브라우저인지. backdrop-filter: url()은 크로뮴만 실제로 그리고,
 * 사파리·파이어폭스는 문법만 받아들이고 아무것도 그리지 않아 CSS.supports로는 가를 수 없다.
 * navigator.userAgentData는 크로뮴 계열에만 있다(iOS 크롬은 웹킷이라 없음).
 */
export function supportsGlassRefraction(): boolean {
  if (typeof navigator === "undefined" || typeof CSS === "undefined") return false;
  return "userAgentData" in navigator && CSS.supports("backdrop-filter", "url(#glass)");
}

/**
 * 가장자리에서 가장 많이 끌어오는 거리(px). 깊이가 요소 반쪽보다 깊으면(작은 원 버튼) 반쪽까지만 센다.
 * feDisplacementMap의 scale은 이 값의 2배다(지도 값 0~1이 -scale/2~+scale/2px로 옮겨짐).
 */
export function glassMaxShift(effect: GlassEffect, width: number, height: number): number {
  return effect.refraction * Math.min(effect.depth, Math.min(width, height) / 2);
}

/** CSS linear-gradient 각도. 피그마 빛 0°(위)는 CSS 180deg(위에서 아래로), -45°(왼쪽 위)는 135deg */
export function glassGradientAngle(effect: GlassEffect): number {
  return (((180 + effect.lightAngle) % 360) + 360) % 360;
}

/**
 * 둥근 사각형(알약·원·카드) 변위 지도를 PNG 데이터 주소로 만든다.
 * R=가로, G=세로 변위(0.5=그대로). 가장자리에서 depth 안쪽까지 안쪽 배경을 끌어와, 볼록한 유리 가장자리처럼 휘어 보인다.
 * 가장자리에 가까울수록 많이 끌어온다(볼록 렌즈 단면 (1-t)²).
 */
export function createDisplacementMap(
  width: number,
  height: number,
  { radius, depth, pixelRatio = 2 }: { radius: number; depth: number; pixelRatio?: number },
): string | null {
  const w = Math.max(1, Math.round(width * pixelRatio));
  const h = Math.max(1, Math.round(height * pixelRatio));
  const canvas = document.createElement("canvas");
  canvas.width = w;
  canvas.height = h;
  const context = canvas.getContext("2d");
  if (!context) return null;

  const image = context.createImageData(w, h);
  const halfW = width / 2;
  const halfH = height / 2;
  const r = Math.max(0, Math.min(radius, halfW, halfH));

  for (let py = 0; py < h; py += 1) {
    for (let px = 0; px < w; px += 1) {
      // 픽셀 가운데의 위치(CSS px, 상자 가운데가 0)
      const x = (px + 0.5) / pixelRatio - halfW;
      const y = (py + 0.5) / pixelRatio - halfH;
      // 둥근 사각형까지의 거리(SDF). inset은 가장자리에서 안쪽으로 잰 거리
      const qx = Math.abs(x) - (halfW - r);
      const qy = Math.abs(y) - (halfH - r);
      const outsideX = Math.max(qx, 0);
      const outsideY = Math.max(qy, 0);
      const corner = Math.hypot(outsideX, outsideY);
      const inset = r - corner - Math.min(Math.max(qx, qy), 0);

      let shiftX = 0;
      let shiftY = 0;
      if (inset < depth) {
        // 가장 가까운 가장자리의 바깥 방향
        let normalX: number;
        let normalY: number;
        if (qx > 0 && qy > 0) {
          normalX = outsideX / (corner || 1);
          normalY = outsideY / (corner || 1);
        } else if (qx > qy) {
          normalX = 1;
          normalY = 0;
        } else {
          normalX = 0;
          normalY = 1;
        }
        normalX *= x < 0 ? -1 : 1;
        normalY *= y < 0 ? -1 : 1;
        const t = Math.min(Math.max(inset, 0) / depth, 1);
        const strength = (1 - t) ** 2;
        // 바깥 반대쪽(안쪽) 배경을 끌어온다
        shiftX = -normalX * strength;
        shiftY = -normalY * strength;
      }

      const index = (py * w + px) * 4;
      image.data[index] = Math.round((0.5 + shiftX / 2) * 255);
      image.data[index + 1] = Math.round((0.5 + shiftY / 2) * 255);
      image.data[index + 2] = 128;
      image.data[index + 3] = 255;
    }
  }

  context.putImageData(image, 0, 0);
  return canvas.toDataURL("image/png");
}

import type { AnimationEvent, CSSProperties } from "react";
import Image from "next/image";

import styles from "./SaveBurst.module.css";

/** 피그마 하트(분홍 → 빨강 그라데이션)와 같은 계열 색. 주황·파랑은 공통 색(text/warning, brand/primary) */
const COLORS = ["#FF00B3", "#DE381B", "var(--color-text-warning)", "var(--color-brand-primary)"];

/**
 * 하트 뒤로 퍼지는 조각. 각도를 고르게 나누고 거리·크기·모양을 섞어 손으로 뿌린 것처럼 보이게 한다.
 * 매번 같은 모양이라 서버·클라이언트 렌더 결과가 같다
 */
const PIECES = Array.from({ length: 14 }, (_, i) => {
  const isDot = i % 3 === 0;
  return {
    angle: i * (360 / 14) + (i % 2 === 0 ? 6 : -6),
    distance: 64 + ((i * 17) % 40),
    width: isDot ? 7 : 5,
    height: isDot ? 7 : 11,
    radius: isDot ? "50%" : "2px",
    spin: (i % 2 === 0 ? 1 : -1) * (180 + ((i * 47) % 180)),
    delay: 0.08 + (i % 4) * 0.02,
    color: COLORS[i % COLORS.length],
  };
});

type SaveBurstProps = {
  /** 하트 애니메이션이 끝나면 부른다. 부모가 이 컴포넌트를 지운다 */
  onDone: () => void;
};

/**
 * 공유 레시피를 저장했을 때 화면 가운데 하트 버스트(피그마 p4.1.4.1-공유 레시피 상세-좋아요 버스트 6534:7403).
 * 하트(60)가 튀어나오며 좌우로 흔들리고, 뒤로 고리와 조각이 퍼진 뒤 위로 살짝 떠오르며 사라진다.
 * 보여 주기만 해서 누를 수도 읽을 수도 없다(저장 결과는 아래 버튼 이름이 "저장 해제"로 바뀌어 알린다).
 */
export function SaveBurst({ onDone }: SaveBurstProps) {
  const handleAnimationEnd = (event: AnimationEvent<HTMLDivElement>) => {
    if (event.target === event.currentTarget) onDone();
  };

  return (
    <div className={styles.layer} aria-hidden="true">
      <div className={styles.burst}>
        <span className={styles.ring} />
        {PIECES.map((piece) => (
          <span
            key={piece.angle}
            className={styles.piece}
            style={
              {
                "--angle": `${piece.angle}deg`,
                "--distance": `${piece.distance}px`,
                "--width": `${piece.width}px`,
                "--height": `${piece.height}px`,
                "--radius": piece.radius,
                "--spin": `${piece.spin}deg`,
                "--delay": `${piece.delay}s`,
                "--color": piece.color,
              } as CSSProperties
            }
          />
        ))}
        <div className={styles.heart} onAnimationEnd={handleAnimationEnd}>
          <Image
            src="/images/recipe/save-heart.svg"
            alt=""
            width={60}
            height={60}
            loading="eager"
            draggable={false}
          />
        </div>
      </div>
    </div>
  );
}

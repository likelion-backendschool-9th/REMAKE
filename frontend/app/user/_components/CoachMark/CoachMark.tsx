"use client";

import { createPortal } from "react-dom";

import { CloseIcon } from "@solar-icons/react/linear";

import { IconButton } from "@/components/IconButton/IconButton";

import { CoachMarkScene } from "./CoachMarkScenes";
import { COACH_MARK_SLIDES } from "./CoachMarkSlides";
import { type CoachMarkOptions, useCoachMark, useCoachMarkCarousel } from "./hook";

import styles from "./coachMark.module.css";

/** 스텝 바 칸. 시작 화면은 안내라 빼고 냉장고·영수증·레시피 3칸이다. 칸 i는 화면 i + 1이라 시작 화면에서는 모두 비어 있다 */
const STEP_SLIDES = COACH_MARK_SLIDES.slice(1);

/**
 * 온보딩을 마친 직후 냉장고 위에 한 번 뜨는 사용 가이드(피그마 추가 화면 > 코치 마크: 시작 6472:8995 → 냉장고 6472:8908 →
 * 영수증 6472:9043 → 레시피 6472:9148). 좌우로 밀어 넘기고(마우스로 끌어도 됨, 키보드는 ← →), 시작 화면은 4초 뒤 냉장고로
 * 저절로 넘어간다. 오른쪽 위 X·뒤로 가기·Esc로 닫는다. 화면마다 번호 순서대로 안내가 아래에서 올라온다(CoachMarkSlides).
 * 맨 위 스텝 바는 시작을 뺀 화면 3장을 3칸으로 보여 주고, 넘길 때마다 칸이 왼쪽에서 오른쪽으로 차오른다.
 */
export function CoachMark(options: CoachMarkOptions) {
  // ref는 따로 꺼낸다. 한 객체로 받으면 react-hooks/refs가 렌더 중 ref 접근으로 본다
  const { layerRef, isShown } = useCoachMark(options);

  // 포털은 document가 있어야 하므로 서버 렌더링에서는 그리지 않는다
  if (!isShown) return null;

  return createPortal(
    <div ref={layerRef} className={styles.layer}>
      <CoachMarkCarousel onClose={options.onClose} />
    </div>,
    document.body,
  );
}

/** 열릴 때마다 새로 그려 시작 화면부터 보인다 */
function CoachMarkCarousel({ onClose }: { onClose: () => void }) {
  const {
    trackRef,
    index,
    leaving,
    handlePointerDown,
    handlePointerMove,
    handlePointerUp,
    handlePointerCancel,
    handleKeyDown,
  } = useCoachMarkCarousel();

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label="사용 가이드"
      tabIndex={-1}
      className={styles.dialog}
      onKeyDown={handleKeyDown}
    >
      <div
        className={styles.viewport}
        onPointerDown={handlePointerDown}
        onPointerMove={handlePointerMove}
        onPointerUp={handlePointerUp}
        onPointerCancel={handlePointerCancel}
      >
        <div ref={trackRef} className={styles.track}>
          {COACH_MARK_SLIDES.map((slide, slideIndex) => (
            // 보이지 않는 화면도 스크린 리더는 순서대로 읽는다(밀어 넘기기를 못 써도 안내를 모두 듣게)
            <section
              key={slide.id}
              className={styles.slide}
              data-phase={
                slideIndex === index ? "enter" : slideIndex === leaving ? "hold" : undefined
              }
              aria-roledescription="슬라이드"
              aria-label={`${slideIndex + 1} / ${COACH_MARK_SLIDES.length} ${slide.label}`}
            >
              <div className={styles.stage} data-coach-stage="">
                {/* 딤 아래 앱 화면은 보여 주기용 그림이라 누를 수도 읽을 수도 없게 한다 */}
                <div className={styles.scene} inert aria-hidden="true">
                  <CoachMarkScene scene={slide.scene} />
                </div>
                <div className={styles.dim} />
                {slide.content}
              </div>
            </section>
          ))}
        </div>
      </div>

      {/* 스텝 바와 닫기는 화면을 넘겨도 제자리에 있도록 트랙 밖, 같은 판 위에 둔다(피그마 코치 마크/닫기: 설정 아이콘 자리) */}
      <div className={styles.controls}>
        {/* 피그마 스탭 바(6532:6635): 지금 화면까지의 칸을 채운다. 순서는 슬라이드 이름("2 / 4 냉장고")이 읽어 주어 그림으로만 둔다 */}
        <div className={styles.steps} aria-hidden="true">
          {STEP_SLIDES.map((slide, stepIndex) => (
            <span
              key={slide.id}
              className={styles.step}
              data-filled={stepIndex < index ? "" : undefined}
            />
          ))}
        </div>
        <IconButton
          icon={<CloseIcon strokeWidth={2.25} />}
          iconSize={16}
          label="사용 가이드 닫기"
          onClick={onClose}
          className={styles.close}
        />
      </div>
    </div>
  );
}

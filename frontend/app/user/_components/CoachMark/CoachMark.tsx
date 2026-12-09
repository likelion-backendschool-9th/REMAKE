"use client";

import {
  type KeyboardEvent,
  type PointerEvent,
  type RefObject,
  useCallback,
  useEffect,
  useLayoutEffect,
  useRef,
  useState,
} from "react";
import { createPortal } from "react-dom";

import { CloseIcon } from "@solar-icons/react/linear";

import { IconButton } from "@/components/IconButton/IconButton";
import { useDialogLayer } from "@/hooks/useDialogLayer";
import { useIsClient } from "@/hooks/useIsClient";

import { CoachMarkScene } from "./CoachMarkScenes";
import { COACH_MARK_SLIDES } from "./CoachMarkSlides";

import styles from "./coachMark.module.css";

/**
 * 화면이 이보다 낮으면 화면 전체를 그만큼 줄인다. 안내가 가장 아래로 내려오는 곳(냉장고 "빠른 이동" 765)까지는 꼭 보이게 한다.
 * 그보다 높으면 실제 화면처럼 크기는 그대로 두고 폭에 맞춰 늘어난다(최대 480)
 */
const STAGE_FIT_HEIGHT = 770;
/** 시작 화면에서 냉장고 화면으로 저절로 넘어가는 시간. 처음 한 번만 넘긴다 */
const AUTO_ADVANCE_MS = 4000;
/** 넘김 시간(CSS .track transition과 같게). 떠난 화면의 안내는 이만큼 보인 채 밀려 나간 뒤 감춘다 */
const SLIDE_MS = 350;
/** 화면 폭의 이 비율만큼 끌면 넘긴다. 빨리 튕기면(FLICK_MS 안에 FLICK_PX 이상) 조금만 끌어도 넘긴다 */
const SWIPE_RATIO = 0.2;
const FLICK_PX = 40;
const FLICK_MS = 250;
/** 이만큼 움직여야 끌기로 본다(가로가 세로보다 클 때만) */
const DRAG_START_PX = 8;

const LAST_INDEX = COACH_MARK_SLIDES.length - 1;
/** 스텝 바 칸. 시작 화면은 안내라 빼고 냉장고·영수증·레시피 3칸이다. 칸 i는 화면 i + 1이라 시작 화면에서는 모두 비어 있다 */
const STEP_SLIDES = COACH_MARK_SLIDES.slice(1);

type CoachMarkProps = {
  isOpen: boolean;
  onClose: () => void;
};

/**
 * 온보딩을 마친 직후 냉장고 위에 한 번 뜨는 사용 가이드(피그마 추가 화면 > 코치 마크: 시작 6472:8995 → 냉장고 6472:8908 →
 * 영수증 6472:9043 → 레시피 6472:9148). 좌우로 밀어 넘기고(마우스로 끌어도 됨, 키보드는 ← →), 시작 화면은 4초 뒤 냉장고로
 * 저절로 넘어간다. 오른쪽 위 X·뒤로 가기·Esc로 닫는다. 화면마다 번호 순서대로 안내가 아래에서 올라온다(CoachMarkSlides).
 * 맨 위 스텝 바는 시작을 뺀 화면 3장을 3칸으로 보여 주고, 넘길 때마다 칸이 왼쪽에서 오른쪽으로 차오른다.
 */
export function CoachMark({ isOpen, onClose }: CoachMarkProps) {
  const layerRef = useRef<HTMLDivElement>(null);
  const isClient = useIsClient();
  const isShown = isOpen && isClient;
  useDialogLayer(isShown, onClose, layerRef);
  // 판 배치는 layer를 그리는 이 컴포넌트에서 한다. React는 ref를 자식 → 부모 순서로 붙여서
  // 자식(캐러셀)의 layout effect에서는 layerRef가 아직 비어 있다(개발 모드는 effect를 두 번 돌려 가려진다)
  useStageLayout(layerRef, isShown);

  // 포털은 document가 있어야 하므로 서버 렌더링에서는 그리지 않는다
  if (!isShown) return null;

  return createPortal(
    <div ref={layerRef} className={styles.layer}>
      <CoachMarkCarousel onClose={onClose} />
    </div>,
    document.body,
  );
}

type Drag = {
  pointerId: number;
  startX: number;
  startY: number;
  startTime: number;
  /** 트랙을 옮긴 거리(px). 처음·마지막 화면 바깥쪽은 덜 끌린다 */
  offset: number;
  isDragging: boolean;
};

/** 열릴 때마다 새로 그려 시작 화면부터 보인다 */
function CoachMarkCarousel({ onClose }: { onClose: () => void }) {
  const trackRef = useRef<HTMLDivElement>(null);
  // leaving: 방금 떠난 화면. 밀려 나가는 동안 안내를 보인 채 두고, 다시 오면 처음부터 올라오게 한다
  const [view, setView] = useState<{ index: number; leaving: number | null }>({
    index: 0,
    leaving: null,
  });
  const { index, leaving } = view;
  const dragRef = useRef<Drag | null>(null);
  const autoAdvanceRef = useRef(true);
  const autoTimerRef = useRef<number | undefined>(undefined);

  const goTo = useCallback((next: number) => {
    const target = Math.min(LAST_INDEX, Math.max(0, next));
    setView((current) =>
      current.index === target ? current : { index: target, leaving: current.index },
    );
  }, []);

  // 끄는 동안에는 매 프레임 위치가 바뀌어 React 상태 대신 트랙을 직접 옮긴다
  const placeTrack = useCallback((at: number, offsetPx = 0) => {
    const track = trackRef.current;
    if (track) track.style.transform = `translateX(calc(${-at * 100}% + ${offsetPx}px))`;
  }, []);

  useLayoutEffect(() => {
    placeTrack(index);
  }, [index, placeTrack]);

  useEffect(() => {
    if (leaving === null) return;
    const id = window.setTimeout(
      () => setView((current) => ({ ...current, leaving: null })),
      SLIDE_MS,
    );
    return () => window.clearTimeout(id);
  }, [leaving]);

  // 시작 화면은 4초 뒤 냉장고로 넘긴다. 사용자가 먼저 넘기거나 끌기 시작하면 하지 않는다
  useEffect(() => {
    if (index !== 0 || !autoAdvanceRef.current) return;
    const id = window.setTimeout(() => {
      autoAdvanceRef.current = false;
      goTo(1);
    }, AUTO_ADVANCE_MS);
    autoTimerRef.current = id;
    return () => window.clearTimeout(id);
  }, [index, goTo]);

  const stopAutoAdvance = () => {
    autoAdvanceRef.current = false;
    window.clearTimeout(autoTimerRef.current);
  };

  const handlePointerDown = (event: PointerEvent<HTMLDivElement>) => {
    if (!event.isPrimary || event.button !== 0) return;
    stopAutoAdvance();
    dragRef.current = {
      pointerId: event.pointerId,
      startX: event.clientX,
      startY: event.clientY,
      startTime: event.timeStamp,
      offset: 0,
      isDragging: false,
    };
  };

  const handlePointerMove = (event: PointerEvent<HTMLDivElement>) => {
    const drag = dragRef.current;
    if (!drag || drag.pointerId !== event.pointerId) return;
    const dx = event.clientX - drag.startX;
    if (!drag.isDragging) {
      if (Math.abs(dx) < DRAG_START_PX || Math.abs(dx) < Math.abs(event.clientY - drag.startY)) {
        return;
      }
      drag.isDragging = true;
      event.currentTarget.setPointerCapture(event.pointerId);
      trackRef.current?.setAttribute("data-dragging", "");
    }
    const pastEdge = (dx > 0 && index === 0) || (dx < 0 && index === LAST_INDEX);
    drag.offset = pastEdge ? dx / 3 : dx;
    placeTrack(index, drag.offset);
  };

  const handlePointerUp = (event: PointerEvent<HTMLDivElement>) => {
    const drag = dragRef.current;
    if (!drag || drag.pointerId !== event.pointerId) return;
    dragRef.current = null;
    if (!drag.isDragging) return;
    trackRef.current?.removeAttribute("data-dragging");
    const distance = Math.abs(drag.offset);
    const isFlick = event.timeStamp - drag.startTime < FLICK_MS && distance > FLICK_PX;
    const isFar = distance > event.currentTarget.clientWidth * SWIPE_RATIO;
    const next = isFar || isFlick ? index + (drag.offset < 0 ? 1 : -1) : index;
    // 넘기지 않으면(덜 끌었거나 처음·마지막 바깥쪽) 제자리로 돌아간다
    if (Math.min(LAST_INDEX, Math.max(0, next)) === index) placeTrack(index);
    else goTo(next);
  };

  const handlePointerCancel = (event: PointerEvent<HTMLDivElement>) => {
    const drag = dragRef.current;
    if (!drag || drag.pointerId !== event.pointerId) return;
    dragRef.current = null;
    trackRef.current?.removeAttribute("data-dragging");
    placeTrack(index);
  };

  const handleKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    if (event.key !== "ArrowRight" && event.key !== "ArrowLeft") return;
    event.preventDefault();
    stopAutoAdvance();
    goTo(index + (event.key === "ArrowRight" ? 1 : -1));
  };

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

/**
 * 판 배치. 낮은 화면에서만 줄이는 배율(--coach-scale, 1 이하)을 정하고(줄이면 판의 폭·높이를 그만큼 넓혀 화면을 채운다),
 * 번호 묶음마다 배경 화면의 실제 자리(data-coach-target)를 재서 피그마 좌표와 다른 만큼 위아래로 옮긴다(--coach-dy).
 * 화면 크기가 바뀌거나 글꼴을 다 받으면 다시 잰다. 열릴 때마다(isShown) layer가 새로 붙으므로 그때 다시 시작한다.
 */
function useStageLayout(layerRef: RefObject<HTMLDivElement | null>, isShown: boolean) {
  useLayoutEffect(() => {
    if (!isShown) return;
    const layer = layerRef.current;
    if (!layer) return;
    let isActive = true;
    const update = () => {
      if (!isActive) return;
      const scale = Math.min(1, layer.clientHeight / STAGE_FIT_HEIGHT);
      layer.style.setProperty("--coach-scale", String(scale));
      placeGroups(layer, scale);
    };
    update();
    const observer = new ResizeObserver(update);
    observer.observe(layer);
    void document.fonts?.ready.then(update);
    return () => {
      isActive = false;
      observer.disconnect();
    };
  }, [layerRef, isShown]);
}

/** 피그마 코치 마크 프레임 높이. 화면 아래 끝 기준 묶음(빠른 이동)은 판 높이와의 차이만큼 옮긴다 */
const FRAME_HEIGHT = 800;

function placeGroups(layer: HTMLElement, scale: number) {
  for (const group of layer.querySelectorAll<HTMLElement>("[data-coach-target]")) {
    const stage = group.closest<HTMLElement>("[data-coach-stage]");
    const target = group.dataset.coachTarget;
    if (!stage || !target) continue;
    let dy: number;
    if (target === "bottom") {
      dy = stage.offsetHeight - FRAME_HEIGHT;
    } else {
      const element = stage.querySelector(target);
      if (!element) continue;
      const top = (element.getBoundingClientRect().top - stage.getBoundingClientRect().top) / scale;
      dy = top - Number(group.dataset.coachY ?? 0);
    }
    group.style.setProperty("--coach-dy", `${dy}px`);
  }
}

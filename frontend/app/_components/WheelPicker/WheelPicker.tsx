"use client";

import { type KeyboardEvent, useEffect, useEffectEvent, useId, useRef } from "react";

import { cx } from "@/lib/cx";

import styles from "./wheelPicker.module.css";

export type WheelOption = { value: string; label: string };

export type WheelColumn = {
  /** 스크린 리더용 열 이름. 예: "연도", "월", "일" */
  label: string;
  options: readonly WheelOption[];
  value: string;
  onChange: (value: string) => void;
};

type WheelPickerProps = {
  /** 피그마 휠 3열(소비기한·시작일) / 휠 2열(캘린더 선택) */
  columns: readonly WheelColumn[];
  className?: string;
};

/**
 * 피그마 디자인 시스템 > 6. 겹쳐 뜨는 것 > 입력 시트의 휠. 세 줄이 보이고 가운데 줄이 고른 값이다.
 * 스크롤·누르기·위아래 화살표 키로 고른다. 마우스 휠·트랙패드는 한 칸에 한 줄씩 넘긴다. 날짜 범위(윤년, 월별 일수)는 쓰는 쪽에서 options로 넘긴다.
 * options가 바뀌어 지금 value가 없어지면(1월 31일 → 2월) 가장 가까운 값으로 onChange를 불러 맞춘다.
 */
export function WheelPicker({ columns, className }: WheelPickerProps) {
  return (
    <div className={cx(styles.picker, className)}>
      <div className={styles.band} aria-hidden="true" />
      {columns.map((column) => (
        <Column key={column.label} column={column} />
      ))}
    </div>
  );
}

/** 브라우저가 열을 굴리는 키(Page Up/Down·Home·End·스페이스). Tab으로 열에 들어와 쓸 수 있다 */
const SCROLL_KEYS = ["PageDown", "PageUp", "Home", "End", " "];

/** 휠 신호가 이만큼 끊기면 새로 굴리는 것으로 보고 모은 움직임을 버린다(트랙패드 신호는 16ms쯤 간격으로 온다) */
const WHEEL_IDLE_MS = 200;

/**
 * 쉬었다가 새로 굴린 첫 신호가 이만큼(px) 이상이면 한 줄 높이가 안 돼도 바로 한 줄 넘긴다.
 * 마우스를 천천히 한 칸씩 굴리면 칸마다 새로 굴리는 것이 되는데, 한 칸이 작게 오는 환경(Mac의 Chrome·Safari는
 * 4px 안팎)에서는 모으기만 하면 줄이 넘어가지 않는다. 트랙패드에 손만 스친 1~3px 움직임은 넘기지 않는다
 */
const WHEEL_START_MIN_PX = 4;

/** value가 options에 없을 때 대신 고를 값. 숫자면 가장 가까운 값(31일 → 28일), 아니면 첫 값 */
function nearestOption(options: readonly WheelOption[], value: string): WheelOption | undefined {
  const target = Number(value);
  if (!Number.isFinite(target)) return options[0];
  let nearest = options[0];
  for (const option of options) {
    const distance = Math.abs(Number(option.value) - target);
    if (Number.isFinite(distance) && distance < Math.abs(Number(nearest?.value) - target)) {
      nearest = option;
    }
  }
  return nearest;
}

function Column({ column }: { column: WheelColumn }) {
  const { label, options, value, onChange } = column;
  const listRef = useRef<HTMLDivElement>(null);
  const idPrefix = useId();
  const valueIndex = options.findIndex((o) => o.value === value);
  // 고른 값이 새 options에 없으면(1월 31일 → 2월) 가까운 값을 고른 줄로 보이고, 값도 그것으로 바꾼다
  const fallback = valueIndex === -1 ? nearestOption(options, value) : undefined;
  const selectedIndex = fallback ? options.indexOf(fallback) : Math.max(0, valueIndex);

  useEffect(() => {
    if (fallback) onChange(fallback.value);
  }, [fallback, onChange]);

  const rowHeight = () =>
    listRef.current?.querySelector<HTMLElement>("[role=option]")?.offsetHeight ?? 40;

  // 처음 자리를 다 잡았는지. 잡기 전 스크롤은 사용자가 굴린 것이 아니므로 값으로 읽지 않는다
  const settledRef = useRef(false);

  // 사용자가 직접 굴리는 중인지(터치·스크롤바 누름·스크롤 키). 마우스 휠은 코드로 한 줄씩 고른다(아래 handleWheel). 코드로 굴리는 중에는 지나가는 줄을 값으로 읽지 않는다
  const userScrollRef = useRef(false);
  // 사용자가 굴려서 고른 줄 번호. 이 줄로 바뀐 렌더에서는 코드로 다시 굴리지 않는다(스냅이 자리를 잡는다).
  // 값이 아니라 줄 번호로 본다: 다른 열을 바꿔 목록 앞쪽이 줄면(식단 시작일: 27년 → 26년이면 일이 오늘부터)
  // 값은 그대로여도 줄 번호가 바뀌므로, 그때는 새 줄 번호로 다시 굴려 보이는 값과 고른 값을 맞춘다
  const scrolledIndexRef = useRef<number | null>(null);
  // 휠로 모은 움직임(픽셀)과 휠로 넘긴 줄 번호(아래 handleWheel). 줄 번호는 값이 화면에 반영되기 전에
  // 다음 칸이 와도 이어서 세려고 둔다. 고른 줄이 바뀌면(아래 effect) 비운다
  const wheelDeltaRef = useRef(0);
  const wheelIndexRef = useRef<number | null>(null);
  const lastWheelAtRef = useRef(0);

  // 값이 바뀌면 그 줄을 가운데로 맞춘다. 처음 열 때는 바로 옮긴다:
  // 먼 줄까지 부드럽게 굴리면 중간에 멈춘 자리를 스크롤 처리기가 고른 값으로 읽어 값이 바뀔 수 있다.
  // 처음에는 다음 프레임에 한 번 더 맞춘다. 휠을 감싼 시트(InputSheet > OverlayScroll)가 같은 커밋의
  // effect에서 겹침 스크롤바를 붙이며 자식을 다시 붙이면 브라우저가 휠 scrollTop을 0으로 되돌린다.
  // 그대로 두면 첫 줄(올해 1월 1일)이 보이고, 크롬·사파리는 그 스크롤을 고른 값으로 읽어 값까지 바뀌었다.
  useEffect(() => {
    wheelIndexRef.current = null;
    const list = listRef.current;
    if (!list) return;
    const top = selectedIndex * rowHeight();
    if (settledRef.current) {
      if (selectedIndex === scrolledIndexRef.current) return;
      // 이제부터 자리는 코드가 맞춘다. 옛 줄 번호가 남으면 목록이 다시 늘어 같은 번호로 돌아올 때
      // (연도 27 → 26 → 27) 다시 굴리지 않아 보이는 값과 고른 값이 어긋난다
      scrolledIndexRef.current = null;
      if (Math.abs(list.scrollTop - top) > 1) {
        userScrollRef.current = false;
        list.scrollTo({ top, behavior: "smooth" });
      }
      return;
    }
    const place = () => {
      if (Math.abs(list.scrollTop - top) > 1) list.scrollTo({ top, behavior: "instant" });
    };
    place();
    const frame = window.requestAnimationFrame(() => {
      place();
      settledRef.current = true;
    });
    return () => window.cancelAnimationFrame(frame);
    // 고른 줄 번호가 바뀔 때만 굴린다(값이 같아도 목록이 밀려 번호가 바뀌면 다시 맞춘다)
  }, [selectedIndex]);

  // 사용자가 굴리는 동안 가운데 줄이 바뀌면 바로 고른다. 멈춘 뒤 잠시 기다렸다 고르면
  // 멈춘 것처럼 보일 때 바로 확인을 눌렀을 때 직전 값이 저장됐다(12/3 데스크톱 확인)
  const handleScroll = () => {
    const list = listRef.current;
    if (!settledRef.current || !userScrollRef.current || !list) return;
    const index = Math.min(
      options.length - 1,
      Math.max(0, Math.round(list.scrollTop / rowHeight())),
    );
    const next = options[index];
    if (next && next.value !== value) {
      scrolledIndexRef.current = index;
      onChange(next.value);
    }
  };

  const startUserScroll = () => {
    userScrollRef.current = true;
  };

  // 누르기·화살표 키로 고르면 코드로 그 줄까지 굴린다
  const choose = (next: string) => {
    scrolledIndexRef.current = null;
    onChange(next);
  };

  // 휠 한 칸에 한 줄씩 고른다. 브라우저 기본 스크롤은 한 칸에 2~4줄 가므로 막는다(#575 리뷰).
  // 트랙패드는 작은 움직임이 이어서 오므로 모았다가 한 줄 높이가 찰 때마다 한 줄 넘긴다. 마우스 한 칸(보통 100px 이상)은 한 줄이다
  const handleWheel = useEffectEvent((event: WheelEvent) => {
    // 확대(트랙패드 집기, ctrl+휠)와 가로 스크롤은 브라우저에 맡긴다
    if (event.ctrlKey || event.deltaY === 0) return;
    // 첫·끝 줄에서도 막는다: 휠 위에서는 바깥 시트가 같이 굴러가지 않는다(휠 피커의 보통 동작)
    event.preventDefault();
    // 잠시 멈췄다 다시 굴리면 새로 센다. 남은 움직임 때문에 살짝만 건드려도 한 줄 넘어가지 않고,
    // 부모가 값을 바꾸지 않아 위 effect가 돌지 않아도 휠 줄 번호가 고른 줄에서 계속 멀어지지 않는다
    const fresh = event.timeStamp - lastWheelAtRef.current > WHEEL_IDLE_MS;
    if (fresh) {
      wheelDeltaRef.current = 0;
      wheelIndexRef.current = null;
    }
    lastWheelAtRef.current = event.timeStamp;
    const row = rowHeight();
    // Firefox 등은 줄·쪽 단위로 준다. 픽셀로 바꿔 같은 기준으로 센다
    const unit =
      event.deltaMode === WheelEvent.DOM_DELTA_LINE
        ? row
        : event.deltaMode === WheelEvent.DOM_DELTA_PAGE
          ? row * 3
          : 1;
    const delta = event.deltaY * unit;
    // 방향이 바뀌면 모은 값을 버린다
    if (Math.sign(delta) !== Math.sign(wheelDeltaRef.current)) wheelDeltaRef.current = 0;
    wheelDeltaRef.current += delta;
    const startStep = fresh && Math.abs(delta) >= WHEEL_START_MIN_PX;
    if (!startStep && Math.abs(wheelDeltaRef.current) < row) return;
    wheelDeltaRef.current = 0;
    const nextIndex = (wheelIndexRef.current ?? selectedIndex) + Math.sign(delta);
    const next = options[nextIndex];
    if (!next) return;
    wheelIndexRef.current = nextIndex;
    choose(next.value);
  });

  // 기본 스크롤을 막으려면 passive가 아닌 리스너가 필요하다(React onWheel은 passive라 막을 수 없다)
  useEffect(() => {
    const list = listRef.current;
    if (!list) return;
    const listener = (event: WheelEvent) => handleWheel(event);
    list.addEventListener("wheel", listener, { passive: false });
    return () => list.removeEventListener("wheel", listener);
  }, []);

  // 화살표 키는 한 줄씩 고른다. 그 밖의 스크롤 키는 사용자가 굴린 것으로 보고 가운데 줄을 값으로 읽는다
  const handleKeyDown = (event: KeyboardEvent) => {
    const delta = { ArrowDown: 1, ArrowUp: -1 }[event.key];
    if (!delta) {
      if (SCROLL_KEYS.includes(event.key)) startUserScroll();
      return;
    }
    event.preventDefault();
    const next = options[selectedIndex + delta];
    if (next) choose(next.value);
  };

  return (
    <div
      ref={listRef}
      className={styles.column}
      role="listbox"
      aria-label={label}
      aria-activedescendant={`${idPrefix}-${selectedIndex}`}
      tabIndex={0}
      onScroll={handleScroll}
      onTouchStart={startUserScroll}
      onPointerDown={startUserScroll}
      onKeyDown={handleKeyDown}
    >
      {options.map((option, index) => (
        <div
          key={option.value}
          id={`${idPrefix}-${index}`}
          role="option"
          aria-selected={index === selectedIndex}
          className={styles.option}
          onClick={() => choose(option.value)}
        >
          {option.label}
        </div>
      ))}
    </div>
  );
}

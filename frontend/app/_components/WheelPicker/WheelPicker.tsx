"use client";

import { useId } from "react";

import { cx } from "@/lib/cx";

import { useWheelColumn } from "./hook";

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

function Column({ column }: { column: WheelColumn }) {
  const { label, options } = column;
  const idPrefix = useId();
  // ref는 따로 꺼낸다. 한 객체로 받으면 react-hooks/refs가 렌더 중 ref 접근으로 본다
  const { listRef, selectedIndex, handleScroll, startUserScroll, choose, handleKeyDown } =
    useWheelColumn(column);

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

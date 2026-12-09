"use client";

import { useId } from "react";

import { BottomSheet } from "@/components/BottomSheet/BottomSheet";
import { Button } from "@/components/Button/Button";
import { OptionItem } from "@/components/OptionItem/OptionItem";

import { type SelectSheetOptions, useSelectSheet } from "./hook";

import styles from "./selectSheet.module.css";

/** disabled: 지금 고를 수 없는 항목(예: 이번 주에 이미 공유한 레시피의 "공유하기") */
type Option<T extends string> = { value: T; label: string; disabled?: boolean };

type SelectSheetProps<T extends string> = SelectSheetOptions<T> & {
  onClose: () => void;
  title: string;
  truncateTitle?: boolean;
  options: readonly Option<T>[];
  /** 피그마 종류=위험(신고 시트). 위험이면 아무것도 안 골라도 버튼이 빨간색 그대로다(누르면 아무 일 없음) */
  tone?: "primary" | "danger";
  confirmLabel?: string;
  /** 항목 아래 안내 문구 */
  notice?: string;
};

/**
 * 피그마 디자인 시스템 > 6. 겹쳐 뜨는 것 > 바텀시트/선택.
 * 단일(재료 위치·종류·식단 목적·커스텀 옵션), 복수(넣을 끼니), 위험(신고).
 * 확인 버튼은 시트 아래에 고정하고 항목 목록만 스크롤한다(BottomSheet footer).
 */
export function SelectSheet<T extends string>({
  onClose,
  title,
  truncateTitle = false,
  options,
  tone = "primary",
  confirmLabel = "확인",
  notice,
  ...sheetOptions
}: SelectSheetProps<T>) {
  const { isOpen, multiple = false, disabled = false } = sheetOptions;
  const name = useId();
  const { selected, isEmpty, toggle, confirm } = useSelectSheet(sheetOptions);
  // 피그마 신고 시트(위험)는 아무것도 안 골라도 버튼이 빨갛다. 누를 수 없다는 건 aria-disabled로만 알린다
  const keepsColorWhenEmpty = tone === "danger";

  return (
    <BottomSheet
      isOpen={isOpen}
      onClose={onClose}
      title={title}
      truncateTitle={truncateTitle}
      footer={
        <Button
          tone={tone}
          disabled={disabled || (isEmpty && !keepsColorWhenEmpty)}
          aria-disabled={(isEmpty && keepsColorWhenEmpty) || undefined}
          onClick={confirm}
        >
          {confirmLabel}
        </Button>
      }
    >
      <fieldset className={styles.options}>
        <legend className={styles.srOnly}>{title}</legend>
        {options.map((option) => (
          <OptionItem
            key={option.value}
            type={multiple ? "checkbox" : "radio"}
            tone={tone}
            name={name}
            value={option.value}
            checked={selected.includes(option.value)}
            disabled={disabled || option.disabled}
            onChange={() => toggle(option.value)}
          >
            {option.label}
          </OptionItem>
        ))}
      </fieldset>
      {notice && <p className={styles.notice}>{notice}</p>}
    </BottomSheet>
  );
}

"use client";

import { useId } from "react";

import { Button } from "@/components/Button/Button";
import { InputSheet } from "@/components/InputSheet/InputSheet";
import { TextField } from "@/components/TextField/TextField";

import { type IngredientTextSheetOptions, type TextSheetKind, useIngredientTextForm } from "./hook";

import styles from "./ingredientTextSheet.module.css";

/**
 * 화면별 시트 문구. 냉장고(p2.1·p2.2)는 기본 문구(안내 한 줄 + ⓘ), 영수증(p3.3.1·p3.3.2)은 제목·버튼이 다르고
 * 안내가 "•" 여러 줄이다. 입력 검사(글자 수·숫자만)는 같다.
 */
export type TextSheetCopy = {
  title?: string;
  placeholder?: string;
  confirmLabel?: string;
  /** 입력칸 아래 "•" 안내 줄. 있으면 기본 안내 한 줄 대신 보인다 */
  notes?: readonly string[];
};

export type TextSheetCopyByKind = Partial<Record<TextSheetKind, TextSheetCopy>>;

type IngredientTextSheetProps = IngredientTextSheetOptions & {
  /** 화면별 문구. 없으면 냉장고 문구 */
  copy?: TextSheetCopy;
  /** 확인한 값을 서버에 묻는 중(냉장고 재료명 → 단위, API 14). 버튼을 로딩으로 두고 입력을 막는다 */
  isPending?: boolean;
  onClose: () => void;
};

/**
 * 재료 추가·수정의 글 입력 시트(피그마 입력 시트 > 텍스트). 재료명·재료 가격.
 * 열 때마다 처음 값으로 시작하도록 쓰는 쪽에서 열려 있을 때만 그린다.
 */
export function IngredientTextSheet({
  copy,
  isPending = false,
  onClose,
  ...options
}: IngredientTextSheetProps) {
  const formId = useId();
  const notesId = useId();
  const { config, name, onBlur, shownValue, error, shownError, setInput, handleChange, submit } =
    useIngredientTextForm(options);
  const title = copy?.title ?? config.title;
  const notes = copy?.notes;

  return (
    <InputSheet
      isOpen
      onClose={onClose}
      title={title}
      footer={
        <Button
          type="submit"
          form={formId}
          size="md"
          disabled={Boolean(error)}
          isLoading={isPending}
        >
          {copy?.confirmLabel ?? "확인"}
        </Button>
      }
    >
      <form id={formId} className={styles.form} onSubmit={submit} noValidate>
        <TextField
          ref={setInput}
          name={name}
          value={shownValue}
          onChange={handleChange}
          onBlur={onBlur}
          aria-label={title}
          placeholder={copy?.placeholder ?? config.placeholder}
          inputMode={config.inputMode}
          maxLength={config.maxLength}
          unit={config.unit}
          readOnly={isPending}
          helperText={notes ? undefined : config.helperText}
          // "•" 안내는 입력칸 아래 목록으로 따로 그리므로 설명으로 연결한다(오류가 있으면 오류가 설명)
          {...(notes && !shownError ? { "aria-describedby": notesId } : {})}
          errorMessage={shownError}
          autoComplete="off"
          data-autofocus
        />
        {notes && !shownError && (
          <ul id={notesId} className={styles.notes}>
            {notes.map((note) => (
              <li key={note}>{note}</li>
            ))}
          </ul>
        )}
      </form>
    </InputSheet>
  );
}

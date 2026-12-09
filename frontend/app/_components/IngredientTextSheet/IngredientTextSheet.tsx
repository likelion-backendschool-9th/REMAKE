"use client";

import { type ChangeEvent, useId, useLayoutEffect, useRef } from "react";

import { zodResolver } from "@hookform/resolvers/zod";
import { useController, useForm } from "react-hook-form";
import { z } from "zod";

import { Button } from "@/components/Button/Button";
import { InputSheet } from "@/components/InputSheet/InputSheet";
import { TextField } from "@/components/TextField/TextField";
import { INGREDIENT_NAME_MAX, PRICE_MAX_DIGITS } from "@/lib/ingredient-form";

import styles from "./ingredientTextSheet.module.css";

type TextSheetKind = "name" | "price";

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

const nameSchema = z.object({
  value: z
    .string()
    .trim()
    .min(1, "재료명을 작성해 주세요")
    .max(INGREDIENT_NAME_MAX, `재료명은 ${INGREDIENT_NAME_MAX}자까지 작성할 수 있어요`),
});
// 가격은 선택 항목: 비우면 가격 없음
const priceSchema = z.object({
  value: z
    .string()
    .regex(/^\d*$/, "숫자만 작성해 주세요")
    .max(PRICE_MAX_DIGITS, `가격은 ${PRICE_MAX_DIGITS}자리까지 작성할 수 있어요`),
});

const CONFIG = {
  name: {
    title: "재료명",
    schema: nameSchema,
    placeholder: "예: 만두",
    helperText: "제품명 대신 재료 이름으로 작성해 주세요",
    inputMode: "text",
    maxLength: INGREDIENT_NAME_MAX,
    unit: undefined,
  },
  price: {
    title: "재료 가격",
    schema: priceSchema,
    placeholder: "숫자만 작성할 수 있어요",
    helperText: "가격을 정확히 작성할수록 소비 패턴 분석률이 올라가요",
    inputMode: "numeric",
    // 입력칸에는 천 단위 쉼표가 같이 보이므로 그 자리(15자리면 4개)를 더한다.
    // 숫자 외 글자를 쳤을 때 오류를 보여 주려고 한 칸 여유를 둔다(자릿수는 스키마가 막음)
    maxLength: PRICE_MAX_DIGITS + Math.floor((PRICE_MAX_DIGITS - 1) / 3) + 1,
    unit: "원",
  },
} as const;

/** "14500" → "14,500". 숫자 말고 다른 글자가 섞이면 오류 문구를 보이도록 쓴 그대로 둔다 */
function withThousandsSeparators(value: string): string {
  return /^\d+$/.test(value) ? value.replace(/\B(?=(\d{3})+(?!\d))/g, ",") : value;
}

/** 보이는 글자에서 쉼표를 뺀 앞쪽 digits글자 뒤의 위치(커서를 쓰던 숫자 뒤에 두려고 쓴다) */
function positionAfter(shown: string, digits: number): number {
  let position = 0;
  for (let seen = 0; position < shown.length && seen < digits; position += 1) {
    if (shown[position] !== ",") seen += 1;
  }
  return position;
}

type IngredientTextSheetProps = {
  kind: TextSheetKind;
  /** 화면별 문구. 없으면 냉장고 문구 */
  copy?: TextSheetCopy;
  defaultValue: string;
  /** 확인한 값을 서버에 묻는 중(냉장고 재료명 → 단위, API 14). 버튼을 로딩으로 두고 입력을 막는다 */
  isPending?: boolean;
  onClose: () => void;
  /** 확인: 재료명은 다듬은 글, 가격은 숫자 문자열(빈 값이면 가격 없음) */
  onConfirm: (value: string) => void;
};

/**
 * 재료 추가·수정의 글 입력 시트(피그마 입력 시트 > 텍스트). 재료명·재료 가격.
 * 열 때마다 처음 값으로 시작하도록 쓰는 쪽에서 열려 있을 때만 그린다.
 */
export function IngredientTextSheet({
  kind,
  copy,
  defaultValue,
  isPending = false,
  onClose,
  onConfirm,
}: IngredientTextSheetProps) {
  const config = CONFIG[kind];
  const formId = useId();
  const notesId = useId();
  const title = copy?.title ?? config.title;
  const notes = copy?.notes;
  const { handleSubmit, control } = useForm<{ value: string }>({
    resolver: zodResolver(config.schema),
    defaultValues: { value: defaultValue },
  });
  const { field } = useController({ control, name: "value" });
  const value = field.value;
  const error = config.schema.safeParse({ value }).error?.issues[0]?.message;
  // 재료명은 빈칸이면 버튼만 끄고 문구는 내지 않는다
  const shownError = kind === "name" && !value ? undefined : error;

  // 가격은 쓰는 동안 천 단위 쉼표를 넣어 보이고(14,500, 사용자 결정 12/7) 값에는 숫자만 둔다.
  // 쉼표가 늘거나 줄면 브라우저가 커서를 끝으로 옮기므로, 커서 앞 숫자 개수를 기억해 그 뒤로 되돌린다
  const isPrice = kind === "price";
  const shownValue = isPrice ? withThousandsSeparators(value) : value;
  const inputRef = useRef<HTMLInputElement | null>(null);
  const caretDigits = useRef<number | null>(null);
  useLayoutEffect(() => {
    const digits = caretDigits.current;
    if (digits === null || !inputRef.current) return;
    caretDigits.current = null;
    const position = positionAfter(inputRef.current.value, digits);
    inputRef.current.setSelectionRange(position, position);
  });
  const handleChange = (event: ChangeEvent<HTMLInputElement>) => {
    const typed = event.target.value;
    if (!isPrice) {
      field.onChange(typed);
      return;
    }
    const caret = event.target.selectionStart ?? typed.length;
    caretDigits.current = typed.slice(0, caret).replaceAll(",", "").length;
    field.onChange(typed.replaceAll(",", ""));
  };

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
      <form
        id={formId}
        className={styles.form}
        onSubmit={handleSubmit(({ value: submitted }) => onConfirm(submitted.trim()))}
        noValidate
      >
        <TextField
          ref={(element) => {
            field.ref(element);
            inputRef.current = element;
          }}
          name={field.name}
          value={shownValue}
          onChange={handleChange}
          onBlur={field.onBlur}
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

import { type ChangeEvent, useLayoutEffect, useRef } from "react";

import { zodResolver } from "@hookform/resolvers/zod";
import { useController, useForm } from "react-hook-form";
import { z } from "zod";

import { INGREDIENT_NAME_MAX, PRICE_MAX_DIGITS } from "@/lib/ingredient-form";

export type TextSheetKind = "name" | "price";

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

export type IngredientTextSheetOptions = {
  kind: TextSheetKind;
  defaultValue: string;
  /** 확인: 재료명은 다듬은 글, 가격은 숫자 문자열(빈 값이면 가격 없음) */
  onConfirm: (value: string) => void;
};

/**
 * 재료명·가격 입력 폼. 글자 수·숫자만 검사하고, 가격은 쓰는 동안 천 단위 쉼표를 넣어 보인다(값에는 숫자만).
 * 돌려주는 config는 종류별 기본 문구·입력 방식이다.
 */
export function useIngredientTextForm({
  kind,
  defaultValue,
  onConfirm,
}: IngredientTextSheetOptions) {
  const config = CONFIG[kind];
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
  // 입력칸 요소를 폼과 커서 되돌리기에 같이 넘긴다
  const setInput = (element: HTMLInputElement | null) => {
    field.ref(element);
    inputRef.current = element;
  };

  const submit = handleSubmit(({ value: submitted }) => onConfirm(submitted.trim()));

  return {
    config,
    name: field.name,
    onBlur: field.onBlur,
    shownValue,
    error,
    shownError,
    setInput,
    handleChange,
    submit,
  };
}

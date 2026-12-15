import { type FormEvent, useState } from "react";

import { zodResolver } from "@hookform/resolvers/zod";
import { useForm, useWatch } from "react-hook-form";

import { type AmountForm, amountSchemaWithMax, toAmountInput } from "@/lib/amount-input";
import { FRIDGE_UNITS } from "@/lib/ingredients";

import type { FridgeIngredient } from "../../_lib/fridge";
import type { SheetKind, UseKind } from "./UseIngredientSheet";

/**
 * 재료 사용 시트 입력의 상태와 동작: 고른 일(재료 담기·사용·폐기), 뺄 양 입력과 검사, 제출.
 * 뺄 양은 남은 양 전부로 채워 열고, 남은 양까지만 뺄 수 있다(소수점 아래 3자리, domain-rules 2).
 */
export function useUseIngredientForm({
  ingredient,
  initialKind,
  onConfirm,
  onAddToCustom,
}: {
  ingredient: FridgeIngredient;
  initialKind: SheetKind;
  onConfirm: (kind: UseKind, amount: number) => void;
  onAddToCustom: () => void;
}) {
  const [kind, setKind] = useState<SheetKind>(initialKind);
  const unitLabel = FRIDGE_UNITS[ingredient.unit].label;
  // 남은 양까지만 뺄 수 있다(서버도 INSUFFICIENT_QUANTITY로 거절). 시트가 열린 동안 상한은 바뀌지 않는다.
  // 오류 문구의 상한은 입력칸 단위로 쓴다(1500g이 "1.5kg까지"로 보이지 않게, IngredientAmountSheet와 같음)
  const [schema] = useState(() =>
    amountSchemaWithMax(ingredient.amount, `${toAmountInput(ingredient.amount)}${unitLabel}`),
  );
  // 뺄 양은 남은 양 전부로 채워 연다. 남은 양보다 많이 쓰면 확인 버튼이 꺼진다
  const { register, handleSubmit, control } = useForm<AmountForm>({
    resolver: zodResolver(schema),
    defaultValues: { value: toAmountInput(ingredient.amount) },
  });
  const value = useWatch({ control, name: "value" }) ?? "";
  const error = schema.safeParse({ value }).error?.issues[0]?.message;
  const shownError = value.trim() ? error : undefined;
  const isAdd = kind === "ADD";

  const confirmAmount = handleSubmit(({ value: submitted }) => {
    if (kind !== "ADD") onConfirm(kind, Number(submitted));
  });

  const submit = (event: FormEvent<HTMLFormElement>) => {
    // 재료 추가는 수량을 받지 않으므로 입력 검사 없이 담는다
    if (isAdd) {
      event.preventDefault();
      onAddToCustom();
      return;
    }
    void confirmAmount(event);
  };

  return {
    kind,
    setKind,
    isAdd,
    unitLabel,
    amountField: register("value"),
    shownError,
    canConfirm: isAdd || !error,
    submit,
  };
}

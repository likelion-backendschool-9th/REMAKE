import { zodResolver } from "@hookform/resolvers/zod";
import { useForm } from "react-hook-form";
import { z } from "zod";

import { parsePurchaseInput, STORE_NAME_MAX } from "../../../_lib/scan";

export type ReceiptInfoSheetOptions =
  | {
      kind: "store";
      defaultValue: string;
      /** 다듬은 매장명 */
      onConfirm: (storeName: string) => void;
    }
  | {
      kind: "purchase";
      /** "261121-14-32" 모양. 못 읽었으면 빈 칸 */
      defaultValue: string;
      /** 오늘(KST). 오늘 이후·6개월 지난 날을 막는다 */
      today: string;
      onConfirm: (purchase: { purchasedOn: string; purchasedTime: string | null }) => void;
    };

/** 매장명·구매일 입력 검증(zod)과 제출. 맞지 않으면 입력칸 아래 빨간 글자로 알린다(domain-rules 1 입력 오류) */
export function useReceiptInfoSheet(options: ReceiptInfoSheetOptions) {
  const schema = z.object({
    value:
      options.kind === "store"
        ? z
            .string()
            .trim()
            .min(1, "매장명을 작성해 주세요")
            .max(STORE_NAME_MAX, `매장명은 ${STORE_NAME_MAX}자까지 작성할 수 있어요`)
        : z.string().superRefine((value, ctx) => {
            const parsed = parsePurchaseInput(value, options.today);
            if (parsed.error) ctx.addIssue({ code: "custom", message: parsed.error });
          }),
  });
  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<{ value: string }>({
    resolver: zodResolver(schema),
    defaultValues: { value: options.defaultValue },
  });

  const submit = handleSubmit(({ value }) => {
    if (options.kind === "store") {
      options.onConfirm(value.trim());
      return;
    }
    const parsed = parsePurchaseInput(value, options.today);
    if (parsed.purchasedOn) {
      options.onConfirm({ purchasedOn: parsed.purchasedOn, purchasedTime: parsed.purchasedTime });
    }
  });

  return { register, errorMessage: errors.value?.message, submit };
}

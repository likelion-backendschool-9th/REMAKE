"use client";

import { useId } from "react";

import { zodResolver } from "@hookform/resolvers/zod";
import { useForm } from "react-hook-form";
import { z } from "zod";

import { Button } from "@/components/Button/Button";
import { InputSheet } from "@/components/InputSheet/InputSheet";
import { TextField } from "@/components/TextField/TextField";

import { parsePurchaseInput, PURCHASE_FORMAT_MESSAGE, STORE_NAME_MAX } from "../../../_lib/scan";

type ReceiptInfoSheetProps =
  | {
      kind: "store";
      defaultValue: string;
      onClose: () => void;
      /** 다듬은 매장명 */
      onConfirm: (storeName: string) => void;
    }
  | {
      kind: "purchase";
      /** "261121-14-32" 모양. 못 읽었으면 빈 칸 */
      defaultValue: string;
      /** 오늘(KST). 오늘 이후·6개월 지난 날을 막는다 */
      today: string;
      onClose: () => void;
      onConfirm: (purchase: { purchasedOn: string; purchasedTime: string | null }) => void;
    };

const COPY = {
  store: { title: "매장명 수정", placeholder: "매장명을 작성해 주세요", inputMode: "text" },
  // 숫자 키패드에 "-"가 없는 기기도 있어 붙여 써도 받는다(parsePurchaseInput)
  purchase: { title: "구매일 수정", placeholder: PURCHASE_FORMAT_MESSAGE, inputMode: "numeric" },
} as const;

/**
 * OCR 결과(p3.3)의 매장명·구매일 수정 입력 시트(피그마 p3.3-ocr 결과-매장명 읽지 못했을 경우-수정 6318:5599,
 * -구매일 읽지 못했을 경우-수정 6318:5840). 제목 + 닫기, 입력칸 하나, "수정".
 * "수정"은 늘 눌 수 있고, 맞지 않으면 입력칸 아래 빨간 글자로 알린다(domain-rules 1 입력 오류).
 * 열 때마다 처음 값으로 시작하도록 쓰는 쪽에서 열려 있을 때만 그린다.
 */
export function ReceiptInfoSheet(props: ReceiptInfoSheetProps) {
  const { kind, defaultValue, onClose } = props;
  const formId = useId();
  const copy = COPY[kind];
  const schema = z.object({
    value:
      props.kind === "store"
        ? z
            .string()
            .trim()
            .min(1, "매장명을 작성해 주세요")
            .max(STORE_NAME_MAX, `매장명은 ${STORE_NAME_MAX}자까지 작성할 수 있어요`)
        : z.string().superRefine((value, ctx) => {
            const parsed = parsePurchaseInput(value, props.today);
            if (parsed.error) ctx.addIssue({ code: "custom", message: parsed.error });
          }),
  });
  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<{ value: string }>({
    resolver: zodResolver(schema),
    defaultValues: { value: defaultValue },
  });

  const submit = handleSubmit(({ value }) => {
    if (props.kind === "store") {
      props.onConfirm(value.trim());
      return;
    }
    const parsed = parsePurchaseInput(value, props.today);
    if (parsed.purchasedOn) {
      props.onConfirm({ purchasedOn: parsed.purchasedOn, purchasedTime: parsed.purchasedTime });
    }
  });

  return (
    <InputSheet
      isOpen
      onClose={onClose}
      title={copy.title}
      footer={
        <Button type="submit" form={formId} size="md">
          수정
        </Button>
      }
    >
      <form id={formId} onSubmit={submit} noValidate>
        <TextField
          {...register("value")}
          aria-label={copy.title}
          placeholder={copy.placeholder}
          inputMode={copy.inputMode}
          // 매장명은 글자 수 오류를 보여 주려고 한 칸 여유를 둔다. 구매일은 "261203-14-30" 12자
          maxLength={kind === "store" ? STORE_NAME_MAX + 1 : 12}
          errorMessage={errors.value?.message}
          autoComplete="off"
          data-autofocus
        />
      </form>
    </InputSheet>
  );
}

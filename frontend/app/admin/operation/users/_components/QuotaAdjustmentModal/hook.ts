import { type KeyboardEvent, useRef } from "react";

import { zodResolver } from "@hookform/resolvers/zod";
import { useForm, useWatch } from "react-hook-form";
import { z } from "zod";

import { useDialogLayer } from "@/hooks/useDialogLayer";
import { useIsClient } from "@/hooks/useIsClient";

/** 서버가 한 번에 받는 조정 범위(GenerationQuotaAdjustmentRequest의 @Min(-100) @Max(100)) */
export const MAX_ADJUST = 100;
/** 서버가 받는 사유 길이(GenerationQuotaAdjustmentService의 REASON_MAX_LENGTH) */
export const REASON_MAX_LENGTH = 255;

const schema = z.object({
  reason: z
    .string()
    .trim()
    .min(1, "사유를 입력해야 조정할 수 있어요")
    .max(REASON_MAX_LENGTH, `사유는 ${REASON_MAX_LENGTH}자까지 입력할 수 있어요`),
  delta: z.number().int(),
});
type Adjustment = z.infer<typeof schema>;

export type QuotaAdjustmentModalOptions = {
  /** 지금 남은 보상 생성 횟수. 줄일 수 있는 한도다 */
  remaining: number;
  initialReason?: string;
  initialError?: boolean;
  onClose: () => void;
  onConfirm: (adjustment: Adjustment) => void;
};

/** 조정 횟수·사유 입력 검증(zod)과 제출, 뒤 화면 잠금(useDialogLayer)과 Tab 초점 가두기 */
export function useQuotaAdjustmentModal({
  remaining,
  initialReason = "",
  initialError = false,
  onClose,
  onConfirm,
}: QuotaAdjustmentModalOptions) {
  const layerRef = useRef<HTMLDivElement>(null);
  const isClient = useIsClient();
  const {
    register,
    handleSubmit,
    control,
    setValue,
    formState: { errors },
  } = useForm<Adjustment>({
    resolver: zodResolver(schema),
    defaultValues: { reason: initialReason, delta: 2 },
  });
  const delta = useWatch({ control, name: "delta" });
  const reason = useWatch({ control, name: "reason" });
  // 줄일 수 있는 양은 남은 보상 횟수까지, 한 번에는 ±100까지다
  const minDelta = Math.max(-remaining, -MAX_ADJUST);
  useDialogLayer(isClient, onClose, layerRef);

  const trapFocus = (event: KeyboardEvent<HTMLFormElement>) => {
    if (event.key !== "Tab") return;
    const controls = Array.from(
      event.currentTarget.querySelectorAll<HTMLElement>(
        "button:not(:disabled), input:not(:disabled)",
      ),
    );
    const first = controls[0];
    const last = controls.at(-1);
    if (
      event.shiftKey &&
      (document.activeElement === first || document.activeElement === event.currentTarget)
    ) {
      event.preventDefault();
      last?.focus();
    } else if (!event.shiftKey && document.activeElement === last) {
      event.preventDefault();
      first?.focus();
    }
  };

  const submit = handleSubmit((values) => {
    if (values.delta !== 0 && values.delta >= minDelta && values.delta <= MAX_ADJUST) {
      onConfirm(values);
    }
  });

  return {
    layerRef,
    isClient,
    register,
    delta,
    setDelta: (value: number) => setValue("delta", value),
    minDelta,
    reasonError:
      errors.reason?.message ??
      (initialError && !reason.trim() ? "사유를 입력해야 조정할 수 있어요" : undefined),
    trapFocus,
    submit,
  };
}

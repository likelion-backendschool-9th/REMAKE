"use client";

import { type ReactNode, useCallback, useEffect, useReducer, useRef } from "react";
import { useRouter } from "next/navigation";

import { useQueryClient } from "@tanstack/react-query";

import { Toast } from "@/components/Toast/Toast";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { showFlashToast } from "@/lib/flash-toast";
import { ingredientKeys, useIngredientUnitResolver } from "@/lib/queries/ingredients";

import { type ReceiptCapture, useScanCapture } from "../../_lib/capture";
import { useReceiptRegistrationMutation, useReceiptScanMutation } from "../../_lib/queries";
import { receiptItemFieldError, receiptRegisteredMessage } from "../../_lib/registration";
import {
  applyScanInfoEdit,
  type ScanInfoEdit,
  type ScanItem,
  scanItemEditHref,
  scanResponseToResult,
  type ScanResult,
  toReceiptPayload,
} from "../../_lib/scan";
import { ReceiptScanContext, type ReceiptScanState } from "../../_lib/scan-state";

import styles from "./ReceiptScanProvider.module.css";

const EDIT_FIELDS = {
  name: "name",
  categoryCode: "category",
  storage: "storage",
  amount: "amount",
  expirationDate: "expiration",
  price: "price",
} as const;

type Session = {
  capture: ReceiptCapture;
  result: ScanResult;
  originalIndices: (number | null)[];
  edited: Set<number>;
  deleted: Set<number>;
  ocrCount: number;
};

/** 결과·편집 사이의 상태와 #497의 측정 시작 시각을 메모리에만 유지한다. */
export function ReceiptScanProvider({ children }: { children: ReactNode }) {
  const { capture } = useScanCapture();
  const mutation = useReceiptScanMutation();
  const { mutate, reset } = mutation;
  const startedCaptureRef = useRef<ReceiptCapture | null>(null);
  const [session, setSession] = useReducer(
    (_previous: Session | null, next: Session | null) => next,
    null,
  );
  const latestSession = useRef<Session | null>(null);
  const editableStart = useRef<{ capture: ReceiptCapture; at: number } | null>(null);
  const toast = useTimedToast<string>();
  const router = useRouter();
  const client = useQueryClient();
  const resolveUnit = useIngredientUnitResolver();
  const submitting = useRef(false);
  const handlingItemError = useRef(false);
  const [isSubmitting, setSubmitting] = useReducer(
    (_previous: boolean, next: boolean) => next,
    false,
  );
  const registrationMutation = useReceiptRegistrationMutation((registration) => {
    if (latestSession.current?.capture.image === registration.image) latestSession.current = null;
  });
  const showError = (error: unknown) => {
    trackErrorShown(error);
    toast.show(getErrorMessage(error));
  };

  const abandon = useCallback(() => {
    const current = latestSession.current;
    editableStart.current = null;
    if (!current) return;
    latestSession.current = null;
    track("receipt_result_abandoned", {
      ocr_item_count: current.ocrCount,
      edited_item_count: current.edited.size,
      deleted_item_count: current.deleted.size,
      added_item_count: current.originalIndices.filter((index) => index === null).length,
    });
  }, []);

  useEffect(() => {
    if (!capture) {
      startedCaptureRef.current = null;
      abandon();
      setSession(null);
      reset();
    }
  }, [capture, reset, abandon]);

  useEffect(() => {
    // 공통 트래커의 pagehide 전송보다 먼저 E76을 큐에 넣는다.
    window.addEventListener("pagehide", abandon, { capture: true });
    return () => {
      window.removeEventListener("pagehide", abandon, { capture: true });
      abandon();
    };
  }, [abandon]);

  const startScan = useCallback(
    (selected: ReceiptCapture) => {
      if (startedCaptureRef.current === selected) return;
      abandon();
      startedCaptureRef.current = selected;
      mutate(selected, {
        onSuccess: (response) => {
          if (startedCaptureRef.current !== selected) return;
          const result = scanResponseToResult(response);
          const next: Session = {
            capture: selected,
            result,
            originalIndices: result.items.map((_, index) => index),
            edited: new Set(),
            deleted: new Set(),
            ocrCount: result.items.length,
          };
          latestSession.current = next;
          setSession(next);
        },
      });
    },
    [mutate, abandon],
  );

  let scan: ReceiptScanState = { status: "idle" };
  if (capture && mutation.variables === capture) {
    if (mutation.isSuccess) scan = { status: "success", data: mutation.data };
    else if (mutation.isError) scan = { status: "error", error: mutation.error };
    else if (mutation.isPending) scan = { status: "pending" };
  }

  const current = session?.capture === capture ? session : null;
  const payload = current ? toReceiptPayload(current.result) : null;
  // OCR 응답 수신과 화면 표시를 구분한다. 수정 화면 왕복·실패 후 재시도에서는 유지한다.
  const markResultEditable = useCallback(() => {
    const current = latestSession.current;
    if (current && editableStart.current?.capture !== current.capture) {
      editableStart.current = { capture: current.capture, at: performance.now() };
    }
  }, []);
  const editItem = (index: number, item: ScanItem) => {
    if (submitting.current || !current || !current.result.items[index]) return;
    const previous = current.result.items[index];
    const originalIndex = current.originalIndices[index];
    const edited = new Set(current.edited);
    for (const key of Object.keys(EDIT_FIELDS) as (keyof typeof EDIT_FIELDS)[]) {
      if (previous[key] !== item[key]) {
        track("receipt_item_edited", { item_index: index, edit_field: EDIT_FIELDS[key] });
        if (originalIndex !== null) edited.add(originalIndex);
      }
    }
    // 수량 시트에서 숫자 없이 단위만 바꾼 경우. edit_field에는 unit이 없어 수량 수정으로 센다
    if (previous.unit !== item.unit && previous.amount === item.amount) {
      track("receipt_item_edited", { item_index: index, edit_field: "amount" });
      if (originalIndex !== null) edited.add(originalIndex);
    }
    const next = {
      ...current,
      edited,
      result: {
        ...current.result,
        items: current.result.items.map((old, position) =>
          position === index
            ? { ...old, ...item, confirmedUnit: item.unit, requiresQuantityConfirmation: false }
            : old,
        ),
      },
    };
    latestSession.current = next;
    setSession(next);
  };
  const deleteItem = (index: number) => {
    if (submitting.current || !current || !current.result.items[index]) return;
    const originalIndex = current.originalIndices[index];
    const deleted = new Set(current.deleted);
    const edited = new Set(current.edited);
    if (originalIndex !== null) {
      deleted.add(originalIndex);
      edited.delete(originalIndex);
    }
    const next = {
      ...current,
      deleted,
      edited,
      originalIndices: current.originalIndices.filter((_, position) => position !== index),
      result: {
        ...current.result,
        items: current.result.items.filter((_, position) => position !== index),
      },
    };
    latestSession.current = next;
    setSession(next);
  };
  const addItem = (item: ScanItem) => {
    if (submitting.current || !current) return;
    const next: Session = {
      ...current,
      originalIndices: [...current.originalIndices, null],
      result: {
        ...current.result,
        items: [
          ...current.result.items,
          { ...item, confirmedUnit: item.unit, requiresQuantityConfirmation: false },
        ],
      },
    };
    track("receipt_item_added_manually", {});
    latestSession.current = next;
    setSession(next);
  };

  const editInfo = (info: ScanInfoEdit) => {
    if (submitting.current || !current) return;
    const next: Session = { ...current, result: applyScanInfoEdit(current.result, info) };
    latestSession.current = next;
    setSession(next);
  };

  const register = () => {
    const start = editableStart.current;
    if (!current || !payload || submitting.current || start?.capture !== current.capture) return;
    submitting.current = true;
    setSubmitting(true);
    registrationMutation.mutate(
      {
        image: current.capture.image,
        payload: {
          ...payload,
          ocrStats: {
            ocrItemCount: current.ocrCount,
            editedItemCount: current.edited.size,
            deletedItemCount: current.deleted.size,
            addedItemCount: current.originalIndices.filter((index) => index === null).length,
            durationSec: Math.max(0, Math.floor((performance.now() - start.at) / 1000)),
          },
        },
      },
      {
        onSuccess: (result) => {
          if (startedCaptureRef.current !== current.capture) return;
          showFlashToast(receiptRegisteredMessage(result), "success", "/user/fridge/ingredients");
          router.replace("/user/fridge/ingredients");
        },
        onError: (error) => {
          if (startedCaptureRef.current !== current.capture) return;
          const invalid = receiptItemFieldError(error);
          if (invalid?.field === "confirmedUnit") {
            trackErrorShown(error);
            toast.show("단위가 바뀌어 수량을 다시 입력해 주세요");
          } else {
            showError(error);
          }
          const item = invalid ? current.result.items[invalid.index] : undefined;
          if (!invalid || !item || latestSession.current !== current) return;
          handlingItemError.current = true;
          void (async () => {
            try {
              let unit = item.unit;
              if (invalid.field === "confirmedUnit") {
                await client.invalidateQueries({
                  queryKey: ingredientKeys.unit(item.name, item.categoryCode),
                });
                unit = await resolveUnit(item.name, item.categoryCode);
              }
              if (latestSession.current !== current) return;
              const next: Session = {
                ...current,
                result: {
                  ...current.result,
                  items: current.result.items.map((old, index) =>
                    index === invalid.index
                      ? {
                          ...old,
                          unit,
                          confirmedUnit: undefined,
                          requiresQuantityConfirmation: true,
                        }
                      : old,
                  ),
                },
              };
              latestSession.current = next;
              setSession(next);
              router.push(scanItemEditHref(invalid.index));
            } catch (lookupError) {
              showError(lookupError);
            } finally {
              handlingItemError.current = false;
              submitting.current = false;
              setSubmitting(false);
            }
          })();
        },
        onSettled: () => {
          if (handlingItemError.current) return;
          submitting.current = false;
          setSubmitting(false);
        },
      },
    );
  };

  return (
    <ReceiptScanContext
      value={{
        scan,
        startScan,
        markResultEditable,
        result: current?.result ?? null,
        registration:
          current && payload
            ? {
                image: current.capture.image,
                payload,
                ocrItemCount: current.ocrCount,
                editedItemCount: current.edited.size,
                deletedItemCount: current.deleted.size,
                addedItemCount: current.originalIndices.filter((index) => index === null).length,
              }
            : null,
        isSubmitting,
        register,
        editItem,
        deleteItem,
        addItem,
        editInfo,
        showError,
      }}
    >
      {children}
      <div className={styles.toast} role="status" aria-live="polite">
        {toast.value && (
          <Toast variant="error" isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {toast.value}
          </Toast>
        )}
      </div>
    </ReceiptScanContext>
  );
}

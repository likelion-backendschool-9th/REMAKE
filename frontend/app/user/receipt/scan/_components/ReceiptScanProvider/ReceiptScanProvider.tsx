"use client";

import { type ReactNode, useCallback, useEffect, useReducer, useRef } from "react";

import { Toast } from "@/components/Toast/Toast";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";

import { type ReceiptCapture, useScanCapture } from "../../_lib/capture";
import { useReceiptScanMutation } from "../../_lib/queries";
import {
  type ScanItem,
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
  added: number;
  ocrCount: number;
};

/** 결과·편집 사이의 상태를 메모리에만 유지한다. 등록은 #102에서 연결한다. */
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
  const toast = useTimedToast<string>();

  const abandon = useCallback(() => {
    const current = latestSession.current;
    if (!current) return;
    latestSession.current = null;
    track("receipt_result_abandoned", {
      ocr_item_count: current.ocrCount,
      edited_item_count: current.edited.size,
      deleted_item_count: current.deleted.size,
      added_item_count: current.added,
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
            added: 0,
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
  const editItem = (index: number, item: ScanItem) => {
    if (!current || !current.result.items[index]) return;
    const previous = current.result.items[index];
    const originalIndex = current.originalIndices[index];
    const edited = new Set(current.edited);
    for (const key of Object.keys(EDIT_FIELDS) as (keyof typeof EDIT_FIELDS)[]) {
      if (previous[key] !== item[key]) {
        track("receipt_item_edited", { item_index: index, edit_field: EDIT_FIELDS[key] });
        if (originalIndex !== null) edited.add(originalIndex);
      }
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
    if (!current || !current.result.items[index]) return;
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
    if (!current) return;
    const next: Session = {
      ...current,
      added: current.added + 1,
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

  return (
    <ReceiptScanContext
      value={{
        scan,
        startScan,
        result: current?.result ?? null,
        registration:
          current && payload
            ? {
                image: current.capture.image,
                payload,
                ocrItemCount: current.ocrCount,
                editedItemCount: current.edited.size,
                deletedItemCount: current.deleted.size,
                addedItemCount: current.added,
              }
            : null,
        editItem,
        deleteItem,
        addItem,
        showError: (error) => {
          trackErrorShown(error);
          toast.show(getErrorMessage(error));
        },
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

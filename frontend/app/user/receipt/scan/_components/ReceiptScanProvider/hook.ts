import { useCallback, useEffect, useReducer, useRef, useState } from "react";
import { useRouter } from "next/navigation";

import { useMutation, useQueryClient } from "@tanstack/react-query";

import { cartKeys } from "@/api/cart";
import { expenseKeys } from "@/api/expenses";
import { fetchIngredientCategories, ingredientKeys } from "@/api/ingredients";
import { notificationKeys } from "@/api/notifications";
import { receiptKeys } from "@/api/receipts";
import { useFreshIngredientUnitResolver } from "@/hooks/ingredients";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { showFlashToast } from "@/lib/flash-toast";
import { UNIT_CHANGED_REENTER_MESSAGE } from "@/lib/ingredient-form";
import { pushForward, replaceBack } from "@/lib/nav-transition";

import { type ReceiptCapture, useScanCapture } from "../../_lib/capture";
import {
  receiptItemFieldError,
  receiptRegisteredMessage,
  type ReceiptRegistration,
} from "../../_lib/registration";
import {
  applyScanInfoEdit,
  applyScanItemEdit,
  RECEIPT_INFO_UPDATING_MESSAGE,
  ReceiptExpiryEstimationError,
  type ScanInfoEdit,
  type ScanItem,
  scanItemEditHref,
  scanResponseToResult,
  type ScanResult,
  toReceiptPayload,
} from "../../_lib/scan";
import type { ReceiptScanContextValue, ReceiptScanState } from "../../_lib/scan-state";
import { registerReceipt, scanReceipt } from "./api";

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

/** 영수증 OCR(API 20). 시작할 때 E31(receipt_scan_started)을 보낸다 */
function useReceiptScanMutation() {
  return useMutation({
    mutationKey: ["receipt-scan"],
    retry: 0,
    // 오프라인에서도 큐에 멈춰 있지 않고 공통 NETWORK_OFFLINE 오류로 안내한다.
    networkMode: "always",
    // 영수증 사진과 결과를 화면 이탈 뒤 서버 데이터 캐시에 오래 남기지 않는다.
    gcTime: 0,
    mutationFn: ({ image, scanMethod }: ReceiptCapture) => {
      track("receipt_scan_started", { scan_method: scanMethod });
      return scanReceipt(image);
    },
  });
}

/** 최종 등록(API 21)은 한 번만 전송한다. 실패 시 OCR·편집 상태와 서버 캐시는 유지한다. */
function useReceiptRegistrationMutation(onCommitted: (registration: ReceiptRegistration) => void) {
  const client = useQueryClient();
  return useMutation({
    mutationKey: ["receipt-registration"],
    retry: 0,
    networkMode: "always",
    gcTime: 0,
    mutationFn: registerReceipt,
    onSuccess: async (result, registration) => {
      // 캐시를 갱신하는 동안 화면을 닫아도 저장된 영수증을 E76으로 기록하지 않는다.
      onCommitted(registration);
      await Promise.allSettled([
        client.invalidateQueries({ queryKey: receiptKeys.lists() }),
        client.invalidateQueries({ queryKey: receiptKeys.detail(result.receiptId) }),
        client.invalidateQueries({ queryKey: ingredientKeys.lists() }),
        client.invalidateQueries({ queryKey: ingredientKeys.summary() }),
        client.invalidateQueries({ queryKey: ingredientKeys.details() }),
        client.invalidateQueries({ queryKey: expenseKeys.all }),
        client.invalidateQueries({ queryKey: cartKeys.all }),
        // 임박 재료는 등록 직후 임박 알림이 생긴다(#621)
        client.invalidateQueries({ queryKey: notificationKeys.summary() }),
      ]);
    },
  });
}

/**
 * 영수증 스캔 흐름의 상태와 동작: OCR(API 20)과 결과·편집 상태, 매장명·구매일 수정, 등록(API 21),
 * 결과를 버릴 때 E76(receipt_result_abandoned). 결과·편집 사이의 상태와 #497의 측정 시작 시각을 메모리에만 유지한다.
 * value는 ReceiptScanContext에 넣는 값이다
 */
export function useReceiptScanProvider() {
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
  const resolveFreshUnit = useFreshIngredientUnitResolver();
  const submitting = useRef(false);
  const updatingInfo = useRef(false);
  const [isUpdatingInfo, setUpdatingInfo] = useState(false);
  const queryClient = useQueryClient();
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
      // 사전에 없는 품목은 숫자를 그대로 두고 칩으로 단위만 바꿀 수 있어(1개 → 1L), 단위가 바뀌어도 수량을 고친 것으로 센다(#641 리뷰)
      const changed =
        key === "amount"
          ? previous.amount !== item.amount || previous.unit !== item.unit
          : previous[key] !== item[key];
      if (changed) {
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
            ? {
                ...applyScanItemEdit(old, item),
                confirmedUnit: item.unit,
                requiresQuantityConfirmation: false,
              }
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
          {
            ...item,
            expirationDateOverridden: true,
            confirmedUnit: item.unit,
            requiresQuantityConfirmation: false,
          },
        ],
      },
    };
    track("receipt_item_added_manually", {});
    latestSession.current = next;
    setSession(next);
  };

  const editInfo = async (info: ScanInfoEdit) => {
    if (submitting.current || !current) return;
    if (updatingInfo.current) {
      // 버튼 비활성화가 반영되기 전 중복 입력도 안내 없이 버리지 않는다.
      toast.show(RECEIPT_INFO_UPDATING_MESSAGE);
      return;
    }
    updatingInfo.current = true;
    setUpdatingInfo(true);
    try {
      const shouldRecalculate =
        "purchasedOn" in info &&
        info.purchasedOn !== current.result.purchasedOn &&
        current.result.items.some((item) => item.expirationDateOverridden === false);
      const categories = shouldRecalculate ? await fetchIngredientCategories(queryClient) : [];
      // 참조 데이터 요청 중 화면을 떠났거나 재스캔했다면 지난 결과를 되살리지 않는다.
      const active = latestSession.current;
      if (!active || active.capture !== current.capture) return;
      const next: Session = {
        ...active,
        result: applyScanInfoEdit(active.result, info, categories),
      };
      latestSession.current = next;
      setSession(next);
    } catch (error) {
      if (error instanceof ReceiptExpiryEstimationError) {
        // 불완전한 기준 데이터가 캐시돼도 다음 입력에서는 서버에 다시 확인한다.
        await queryClient.invalidateQueries({ queryKey: ingredientKeys.categories(), exact: true });
        trackErrorShown(error);
        toast.show(error.message);
      } else showError(error);
    } finally {
      updatingInfo.current = false;
      setUpdatingInfo(false);
    }
  };

  const register = () => {
    const start = editableStart.current;
    if (
      !current ||
      !payload ||
      submitting.current ||
      updatingInfo.current ||
      start?.capture !== current.capture
    )
      return;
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
          replaceBack(router, "/user/fridge/ingredients");
        },
        onError: (error) => {
          if (startedCaptureRef.current !== current.capture) return;
          const invalid = receiptItemFieldError(error);
          if (invalid?.field === "confirmedUnit") {
            trackErrorShown(error);
            toast.show(UNIT_CHANGED_REENTER_MESSAGE);
          } else {
            showError(error);
          }
          const item = invalid ? current.result.items[invalid.index] : undefined;
          if (!invalid || !item || latestSession.current !== current) return;
          handlingItemError.current = true;
          void (async () => {
            try {
              let unit = item.unit;
              let unitSource = item.unitSource;
              if (invalid.field === "confirmedUnit") {
                // 캐시 없이 다시 받는다(냉장고 재료 추가·수정과 같은 방식, #607). 출처도 바뀌었을 수 있어 함께 넣는다:
                // 사전에 새로 들어간 재료면 수정 화면에서 단위 칩이 사라진다(#642)
                ({ unit, unitSource } = await resolveFreshUnit(item.name, item.categoryCode));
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
                          unitSource,
                          confirmedUnit: undefined,
                          requiresQuantityConfirmation: true,
                        }
                      : old,
                  ),
                },
              };
              latestSession.current = next;
              setSession(next);
              pushForward(router, scanItemEditHref(invalid.index));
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

  const value: ReceiptScanContextValue = {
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
    isSubmitting: isSubmitting || isUpdatingInfo,
    register,
    editItem,
    deleteItem,
    addItem,
    editInfo,
    showError,
  };

  return { value, toast };
}

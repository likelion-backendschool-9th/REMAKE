import { useState } from "react";
import { useRouter } from "next/navigation";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { isApiError } from "@/api/client";
import { expenseKeys } from "@/api/expenses";
import {
  ingredientKeys,
  invalidateIngredientLists,
  invalidateIngredients,
  type UpdateIngredientBody,
} from "@/api/ingredients";
import { notificationKeys } from "@/api/notifications";
import { useFreshIngredientUnitResolver, useIngredientUnitResolver } from "@/hooks/ingredients";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessage, getErrorMessageByCode } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import {
  type IngredientDetail,
  type IngredientDraft,
  isDraftComplete,
  isUnitChangedError,
  toDraft,
  UNIT_CHANGED_CHECK_MESSAGE,
  UNIT_CHANGED_REENTER_MESSAGE,
} from "@/lib/ingredient-form";
import { replaceBack } from "@/lib/nav-transition";

import { useUnitRecheck } from "../../../../_hooks/useUnitRecheck";
import {
  changesUnitSource,
  type EditedBody,
  editedFields,
  REMAINING_ONLY_MESSAGE,
  toIngredientDetail,
  toUpdateBody,
  withConfirmedUnit,
} from "../../_lib/update-body";
import { deleteIngredient, fetchIngredientDetail, updateIngredient } from "./api";

const LIST_PATH = "/user/fridge/ingredients";

/**
 * 재료 하나(API 13). 재료 수정 화면이 쓴다.
 * 화면을 닫으면 캐시를 바로 버린다(gcTime 0): 입력 값은 처음 받은 값으로 만들어 두고 나중에 받은 값으로 바꾸지 않아서,
 * 예전 캐시를 먼저 보이면 사용·폐기·수정 뒤에도 옛 수량·가격이 입력 칸에 남는다
 */
function useIngredientQuery(id: number, enabled: boolean) {
  return useQuery({
    queryKey: ingredientKeys.detail(id),
    queryFn: () => fetchIngredientDetail(id),
    gcTime: 0,
    // 열려 있는 동안은 다시 받지 않는다: 위쪽 재료 줄만 새 값이 되고 입력 칸은 처음 값이라 어긋나고, 저장하면 다른 기기의 변경을 덮어쓴다
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
    enabled,
  });
}

/** 재료 수정(API 16) */
function useUpdateIngredientMutation(id: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (body: UpdateIngredientBody) => updateIngredient(id, body),
    // 수정하면 서버가 같은 재료의 직접 등록 기록(manual_ingredient_expenses)도 고치므로 나의 소비도 다시 받게 한다.
    // 임박 재료로 바꾸면 서버가 임박 알림을 바로 만든다(#621). 알림 띠가 1분 기다리지 않게 요약도 다시 받는다
    onSuccess: () =>
      Promise.all([
        invalidateIngredients(queryClient),
        queryClient.invalidateQueries({ queryKey: expenseKeys.all }),
        queryClient.invalidateQueries({ queryKey: notificationKeys.summary() }),
      ]),
  });
}

/** 재료 삭제(API 17) */
function useDeleteIngredientMutation(id: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: () => deleteIngredient(id),
    // 지운 재료의 상세는 건드리지 않는다. 수정 화면이 아직 보고 있어서 지우거나 다시 받으면 이동하기 전에 404 화면이 잠깐 보인다.
    // 목록·요약만 다시 받는다(상세는 오래 쓰지 않으면 캐시에서 저절로 사라진다)
    onSuccess: () => invalidateIngredientLists(queryClient),
  });
}

/**
 * 재료 수정 화면 바깥: 재료(API 13)를 받고, 받지 못했을 때의 안내를 정한다.
 * live가 아니면(미리보기) 넘겨받은 재료를 그대로 쓴다.
 */
export function useEditIngredientContainer({
  live,
  ingredientId,
  previewIngredient,
}: {
  live: boolean;
  ingredientId: number | null;
  previewIngredient?: IngredientDetail;
}) {
  const router = useRouter();
  const query = useIngredientQuery(ingredientId ?? 0, live && ingredientId !== null);
  const ingredient =
    live && query.data ? toIngredientDetail(query.data) : live ? undefined : previewIngredient;

  const hasLoadError = live && (ingredientId === null || (query.isError && !query.data));
  const isNotFound =
    ingredientId === null || (isApiError(query.error) && query.error.status === 404);

  return {
    ingredient,
    /** 재료를 받지 못함. 없으면 null */
    loadError: hasLoadError
      ? {
          isNotFound,
          message: isNotFound
            ? getErrorMessageByCode("INGREDIENT_NOT_FOUND")
            : getErrorMessage(query.error),
          retry: () => void query.refetch(),
        }
      : null,
    goToList: () => replaceBack(router, LIST_PATH),
    unitFollowsName: query.data?.unitFollowsName,
    amountEditable: query.data?.amountEditable,
    groupSize: query.data?.ingredientIds.length,
  };
}

/**
 * 재료 수정 본문의 상태와 동작: 입력 값, 저장(API 16)·삭제(API 17), 단위 변경 거절 처리(#607),
 * 남은 양 상한(#609), 수정·삭제 이벤트(E23·ingredient_deleted).
 */
export function useEditIngredientBody({
  live,
  ingredient,
  unitFollowsName,
  amountEditable,
  initialDraft,
  initialDeleteOpen,
}: {
  live: boolean;
  ingredient: IngredientDetail;
  unitFollowsName?: boolean;
  amountEditable?: boolean;
  initialDraft?: IngredientDraft;
  initialDeleteOpen: boolean;
}) {
  const router = useRouter();
  const [draft, setDraft] = useState(() => initialDraft ?? toDraft(ingredient));
  const [isDeleteOpen, setIsDeleteOpen] = useState(initialDeleteOpen);
  // 단위 규칙(API 13 unitFollowsName). 단위 변경으로 거절되면 다시 받은 값으로 바꾼다(#607)
  const [followsName, setFollowsName] = useState(unitFollowsName);
  // 기록이 있는 재료의 남은 양 상한(#609). 남은 양보다 크게 고쳐 거절되면 다시 받은 값으로 바꾼다.
  // 화면을 연 뒤 다른 기기에서 기록이 생기면 처음 받은 amountEditable(true)이 틀리므로 그것도 다시 받은 값으로 바꾼다
  const [remainingMax, setRemainingMax] = useState(ingredient.amount);
  const [amountLocked, setAmountLocked] = useState(amountEditable === false);
  const unitRecheck = useUnitRecheck(setDraft);
  const toast = useTimedToast<string>();
  const updateMutation = useUpdateIngredientMutation(ingredient.id);
  const deleteMutation = useDeleteIngredientMutation(ingredient.id);
  const resolveUnit = useIngredientUnitResolver();
  const resolveFreshUnit = useFreshIngredientUnitResolver();

  // 보낼 값(바뀐 필드만)이 있을 때만 저장할 수 있다. 단위만 다르거나 이름이 앞뒤 공백만 다르면 보낼 것이 없어 끈다(빈 PATCH 방지)
  const body = toUpdateBody(draft, ingredient);
  const canSubmit =
    isDraftComplete(draft) &&
    Object.keys(body).length > 0 &&
    !updateMutation.isPending &&
    !deleteMutation.isPending;

  const showError = (error: unknown, fallback?: string) => {
    trackErrorShown(error);
    toast.show(fallback ?? getErrorMessage(error));
  };

  // 화면을 연 뒤 사전 단위가 바뀌었거나 다른 기기에서 이름이 바뀌어 거절됨(#607). 서버는 아무것도 바꾸지 않았다.
  // 서버는 단위를 저장 시점의 재료로 정하므로 처음 받은 unitFollowsName을 믿지 않고, 재료(API 13)와 단위(API 14)를 함께 다시 받는다.
  // 재료는 캐시를 거치지 않고 받아, 입력과 견주는 기준(처음 받은 값)은 그대로 둔다(다른 기기의 변경을 덮어쓰지 않음).
  // 이름·카테고리를 바꾸고 unitFollowsName이 true면 서버가 새 이름으로 단위를 다시 정하므로 API 14 단위, 아니면 지금 단위를 쓴다.
  // 단위가 바뀌었고 수량을 고칠 수 있으면(사용·폐기 기록 없음) 수량을 비워 다시 입력받는다: 2단이 2g이 되는 일을 막는다.
  // 기록이 있으면 단위가 바뀌어도 숫자는 그대로 두고 확인만 부탁한다. 처음 저장된 단위로 돌아왔고 수량을 손대지 않았으면 비우지 않는다
  const recheckUnit = (sent: IngredientDraft, sentBody: EditedBody) =>
    unitRecheck.recheck(sent, async () => {
      const [detail, fresh] = await Promise.all([
        fetchIngredientDetail(ingredient.id),
        resolveFreshUnit(sent.name.trim(), sent.categoryCode).then(
          ({ unit }) => ({ unit }),
          (error: unknown) => ({ error }),
        ),
      ]);
      setFollowsName(detail.unitFollowsName);
      let unit = detail.unit;
      if (detail.unitFollowsName && changesUnitSource(sentBody)) {
        if ("error" in fresh) throw fresh.error;
        unit = fresh.unit;
      }
      // 처음 저장된 단위로 돌아왔고 수량을 손대지 않았으면 그 숫자는 원래 뜻 그대로라 남긴다(예: 2팩 → 2ml로 보였다가 다시 2팩)
      const backToSaved = unit === ingredient.unit && sent.amount === ingredient.amount;
      return { unit, clearAmount: unit !== sent.unit && detail.amountEditable && !backToSaved };
    });

  const handleSubmit = () => {
    if (!live || !canSubmit) return;
    const sent = draft;
    updateMutation.mutate(withConfirmedUnit(body, draft.unit), {
      onSuccess: () => {
        // E23: 바꾼 값마다 한 건
        for (const edit_field of editedFields(body)) track("ingredient_edited", { edit_field });
        replaceBack(router, LIST_PATH);
      },
      onError: (error) => {
        if (isUnitChangedError(error)) {
          trackErrorShown(error);
          recheckUnit(sent, body).then(
            ({ clearAmount }) =>
              toast.show(clearAmount ? UNIT_CHANGED_REENTER_MESSAGE : UNIT_CHANGED_CHECK_MESSAGE),
            (lookupError: unknown) => showError(lookupError),
          );
          return;
        }
        // 기록이 있는 재료의 남은 양을 지금보다 크게 고치면 INVALID_INPUT + fieldErrors.amount로 거절된다(#609).
        // 다른 기기에서 그 사이 사용·폐기해 남은 양이 줄어든 경우다(화면은 처음 받은 양을 넘지 못하게 막는다)
        const remainingExceeded =
          body.amount !== undefined &&
          isApiError(error) &&
          error.code === "INVALID_INPUT" &&
          error.fieldErrors.some((fieldError) => fieldError.field === "amount");
        showError(error, remainingExceeded ? REMAINING_ONLY_MESSAGE : undefined);
        if (remainingExceeded) refreshRemaining();
      },
    });
  };

  // 남은 양(API 13)만 캐시를 거치지 않고 다시 받아 상한을 낮추고, 입력이 그보다 크면 지금 남은 양으로 맞춘다.
  // 입력과 견주는 기준(처음 받은 값)은 그대로 둔다(다른 기기의 이름·소비기한 변경을 덮어쓰지 않음, #607과 같은 방식).
  // 다시 받지 못하면(삭제됐거나 네트워크 오류) 상한을 그대로 두고, 안내는 위에서 이미 했다
  const refreshRemaining = () => {
    fetchIngredientDetail(ingredient.id).then(
      (detail) => {
        setAmountLocked(!detail.amountEditable);
        setRemainingMax(detail.amount);
        setDraft((current) =>
          current.amount > detail.amount ? { ...current, amount: detail.amount } : current,
        );
      },
      () => undefined,
    );
  };

  const handleDelete = () => {
    // 다른 화면으로 가기 전에 먼저 닫는다(blueprint §7.1)
    setIsDeleteOpen(false);
    if (!live) {
      replaceBack(router, LIST_PATH);
      return;
    }
    deleteMutation.mutate(undefined, {
      onSuccess: () => {
        track("ingredient_deleted", { category_code: ingredient.categoryCode });
        replaceBack(router, LIST_PATH);
      },
      onError: (error) => showError(error),
    });
  };

  return {
    draft,
    setDraft,
    canSubmit,
    isRechecking: unitRecheck.isRechecking,
    resolveUnit,
    followsName,
    amountMax: amountLocked ? remainingMax : undefined,
    showError,
    handleSubmit,
    isDeleteOpen,
    openDelete: () => setIsDeleteOpen(true),
    closeDelete: () => setIsDeleteOpen(false),
    handleDelete,
    toast,
  };
}

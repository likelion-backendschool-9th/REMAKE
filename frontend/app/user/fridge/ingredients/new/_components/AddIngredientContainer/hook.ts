import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";

import { useMutation, useQueryClient } from "@tanstack/react-query";

import { expenseKeys } from "@/api/expenses";
import { type CreateIngredientBody, invalidateIngredients } from "@/api/ingredients";
import { notificationKeys } from "@/api/notifications";
import { useFreshIngredientUnitResolver, useIngredientUnitResolver } from "@/hooks/ingredients";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import {
  type IngredientDraft,
  isDraftComplete,
  isUnitChangedError,
  UNIT_CHANGED_CHECK_MESSAGE,
  UNIT_CHANGED_REENTER_MESSAGE,
} from "@/lib/ingredient-form";
import { replaceBack } from "@/lib/nav-transition";

import { useUnitRecheck } from "../../../_hooks/useUnitRecheck";
import { createIngredient } from "./api";

const LIST_PATH = "/user/fridge/ingredients";

/**
 * 저장할 수 있는 입력을 API 15 요청 모양으로. 단위는 서버가 재료명으로 정하고, 화면이 보여 준 단위는 confirmedUnit으로 보낸다
 * (서버 단위와 다르면 거절됨, #607). 가격은 비어 있으면 뺀다
 */
function toCreateBody(draft: IngredientDraft): CreateIngredientBody | null {
  const { categoryCode, storage, expirationDate, unit } = draft;
  if (!categoryCode || !storage || !expirationDate || !unit) return null;
  return {
    name: draft.name.trim(),
    categoryCode,
    storage,
    expirationDate,
    amount: draft.amount,
    confirmedUnit: unit,
    ...(draft.price !== null && { price: draft.price }),
  };
}

/** 재료 직접 추가(API 15) */
function useCreateIngredientMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: createIngredient,
    // 가격을 넣어 직접 등록한 재료는 그날 소비로 잡히므로(API 25·26) 나의 소비도 다시 받게 한다.
    // 임박 재료를 넣으면 서버가 임박 알림을 바로 만든다(#621). 알림 띠가 1분 기다리지 않게 요약도 다시 받는다
    onSuccess: () =>
      Promise.all([
        invalidateIngredients(queryClient),
        queryClient.invalidateQueries({ queryKey: expenseKeys.all }),
        queryClient.invalidateQueries({ queryKey: notificationKeys.summary() }),
      ]),
  });
}

/**
 * 재료 추가 화면의 상태와 동작: 입력 값, 저장(API 15), 단위 변경 거절 처리(#607), 추가 시작 이벤트(E21),
 * 저장에 성공한 뒤 화면이 숨겨질 때 입력 초기화(#589).
 */
export function useAddIngredientContainer({
  live,
  initialDraft,
}: {
  live: boolean;
  initialDraft: IngredientDraft;
}) {
  const router = useRouter();
  const [draft, setDraft] = useState(initialDraft);
  // 입력 폼을 새로 그릴 때 바꾸는 값. 폼 안의 시트·단위 조회 상태까지 처음으로 돌린다.
  // ref는 지금 폼의 번호: 초기화 뒤 늦게 온 이전 폼의 단위 응답·오류가 빈 입력에 이전 값을 되살리지 않게 거른다
  const [formKey, setFormKey] = useState(0);
  const activeFormKey = useRef(0);
  const toast = useTimedToast<string>();
  const createMutation = useCreateIngredientMutation();
  const resolveUnit = useIngredientUnitResolver();
  const resolveFreshUnit = useFreshIngredientUnitResolver();
  const unitRecheck = useUnitRecheck(setDraft);

  // E21: 재료 추가를 시작함(직접 입력). 개발 모드의 이중 실행·저장 없이 나갔다 온 경우에는 다시 보내지 않는다
  const started = useRef(false);
  useEffect(() => {
    if (!live || started.current) return;
    started.current = true;
    track("ingredient_add_started", { add_source: "manual" });
  }, [live]);

  // 저장에 성공했으면 화면이 숨겨질 때(목록으로 간 뒤) 빈 입력으로 되돌리고, 다음에 들어오면 E21을 다시 보낸다.
  // 숨겨질 때 도는 useLayoutEffect 정리 함수에서 바꾼다(저장 성공 때만. 그냥 나갔다 오면 쓰던 입력과 진행 중 단위 조회를 그대로 둔다)
  const shouldReset = useRef(false);
  useLayoutEffect(
    () => () => {
      if (!shouldReset.current) return;
      shouldReset.current = false;
      started.current = false;
      activeFormKey.current += 1;
      setDraft(initialDraft);
      setFormKey(activeFormKey.current);
    },
    [initialDraft],
  );

  const showError = (error: unknown) => {
    trackErrorShown(error);
    toast.show(getErrorMessage(error));
  };

  // 단위가 바뀌어 거절됨(#607): 캐시 없이 단위(API 14)를 다시 받는다. 단위가 바뀌었으면 수량을 비운다:
  // 팩이 g로 바뀌면 숫자(1팩 → 1g)도 뜻이 달라져 그대로 저장하면 틀린 값이 된다. 다시 입력해야 버튼이 켜진다
  const recheckUnit = (sent: IngredientDraft) =>
    unitRecheck.recheck(sent, async () => {
      const { unit, unitSource } = await resolveFreshUnit(sent.name.trim(), sent.categoryCode);
      return { unit, unitSource, clearAmount: unit !== sent.unit };
    });

  const handleSubmit = () => {
    const body = toCreateBody(draft);
    if (!live || !body || createMutation.isPending) return;
    const sent = draft;
    createMutation.mutate(body, {
      onSuccess: () => {
        shouldReset.current = true;
        replaceBack(router, LIST_PATH);
      },
      onError: (error) => {
        if (!isUnitChangedError(error)) {
          showError(error);
          return;
        }
        trackErrorShown(error);
        recheckUnit(sent).then(
          ({ clearAmount }) =>
            toast.show(clearAmount ? UNIT_CHANGED_REENTER_MESSAGE : UNIT_CHANGED_CHECK_MESSAGE),
          showError,
        );
      },
    });
  };

  // 초기화 뒤 늦게 온 이전 폼의 값·오류는 버린다
  const isActiveForm = () => formKey === activeFormKey.current;

  return {
    draft,
    formKey,
    changeDraft: (next: IngredientDraft) => {
      if (isActiveForm()) setDraft(next);
    },
    handleUnitError: (error: unknown) => {
      if (isActiveForm()) showError(error);
    },
    resolveUnit,
    isRechecking: unitRecheck.isRechecking,
    canSubmit: isDraftComplete(draft) && !createMutation.isPending,
    handleSubmit,
    toast,
  };
}

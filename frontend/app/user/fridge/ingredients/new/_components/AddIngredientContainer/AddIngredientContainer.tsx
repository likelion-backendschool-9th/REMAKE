"use client";

import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { IngredientForm, type IngredientSheet } from "@/components/IngredientForm/IngredientForm";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { Toast } from "@/components/Toast/Toast";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import {
  EMPTY_DRAFT,
  hasSameUnitSource,
  type IngredientDraft,
  isDraftComplete,
  isUnitChangedError,
  UNIT_CHANGED_REENTER_MESSAGE,
} from "@/lib/ingredient-form";
import {
  type CreateIngredientBody,
  useCreateIngredientMutation,
  useFreshIngredientUnitResolver,
  useIngredientUnitResolver,
} from "@/lib/queries/ingredients";

import styles from "./AddIngredientContainer.module.css";

const LIST_PATH = "/user/fridge/ingredients";

type AddIngredientContainerProps = {
  /** 실제 화면(/user/fridge/ingredients/new)에서 켠다. 켜면 단위 조회(API 14)·저장(API 15)을 서버로 하고, 꺼 두면 예시 단위만 쓴다(미리보기) */
  live?: boolean;
  /** 처음 값. 미리보기용, 기본 빈 값(피그마 p2.2-재료 추가) */
  initialDraft?: IngredientDraft;
  /** 처음부터 열어 둘 값 시트. 미리보기용 */
  initialSheet?: IngredientSheet | null;
};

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

/**
 * p2.2 재료 추가. 가격을 뺀 값을 모두 채우면 "재료 추가" 버튼이 켜진다.
 * 재료명이나 카테고리를 바꾸면 서버가 정한 단위를 다시 받고(API 14), 저장하면(API 15) 냉장고로 돌아간다.
 * 상태: 빈 값(버튼 꺼짐) / 모두 채움 / 값 시트(재료명·카테고리·보관 위치·소비 기한·가격) / 저장 중(버튼 꺼짐) / 저장·단위 조회 실패 토스트.
 * 화면을 연 뒤 사전 단위가 바뀌어 저장이 거절되면(#607) 단위를 다시 받아 바꾸고, 수량을 비워 다시 입력하라고 알린다. 다른 입력은 그대로다.
 * 떠난 화면은 지워지지 않고 숨겨진 채 입력이 남는다(cacheComponents의 Activity). 그래서 저장에 성공한 뒤에만
 * 화면이 숨겨질 때 입력을 처음 값으로 되돌린다(#589). 저장하지 않고 나갔다 오면 쓰던 입력은 그대로 둔다.
 */
export function AddIngredientContainer({
  live = false,
  initialDraft = EMPTY_DRAFT,
  initialSheet = null,
}: AddIngredientContainerProps) {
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

  // 단위가 바뀌어 거절됨(#607): 받는 동안 단위를 비워 버튼을 끄고, 새 단위로 바꾼다. 수량은 비워 다시 입력받는다.
  // 그 사이 재료명·카테고리를 바꿨으면 입력 폼이 따로 단위를 받으므로 여기서 받은 단위는 버린다
  const refreshChangedUnit = (sent: IngredientDraft) => {
    // 수량은 비운다: 팩이 g로 바뀌면 숫자(1팩 → 1g)도 뜻이 달라져 그대로 저장하면 틀린 값이 된다. 다시 입력해야 버튼이 켜진다
    setDraft((current) =>
      hasSameUnitSource(current, sent) ? { ...current, unit: null, amount: 0 } : current,
    );
    resolveFreshUnit(sent.name.trim(), sent.categoryCode).then(
      (unit) =>
        setDraft((current) => (hasSameUnitSource(current, sent) ? { ...current, unit } : current)),
      (error: unknown) => {
        // 단위를 받지 못하면 보낸 단위로 돌려 둔다. 수량을 다시 넣고 누르면 다시 확인받는다(같은 거절이면 다시 받음)
        setDraft((current) =>
          hasSameUnitSource(current, sent) && current.unit === null
            ? { ...current, unit: sent.unit }
            : current,
        );
        showError(error);
      },
    );
  };

  const handleSubmit = () => {
    const body = toCreateBody(draft);
    if (!live || !body || createMutation.isPending) return;
    const sent = draft;
    createMutation.mutate(body, {
      onSuccess: () => {
        shouldReset.current = true;
        router.replace(LIST_PATH);
      },
      onError: (error) => {
        if (!isUnitChangedError(error)) {
          showError(error);
          return;
        }
        trackErrorShown(error);
        toast.show(UNIT_CHANGED_REENTER_MESSAGE);
        refreshChangedUnit(sent);
      },
    });
  };

  return (
    <>
      <SubHeader title="재료 추가" />
      <main className={styles.main}>
        <IngredientForm
          key={formKey}
          draft={draft}
          onChange={(next) => {
            if (formKey === activeFormKey.current) setDraft(next);
          }}
          initialSheet={initialSheet}
          resolveUnit={live ? resolveUnit : undefined}
          onUnitError={(error) => {
            if (formKey === activeFormKey.current) showError(error);
          }}
        />
      </main>
      <BottomBar>
        <Button
          disabled={!isDraftComplete(draft) || createMutation.isPending}
          onClick={handleSubmit}
        >
          재료 추가
        </Button>
      </BottomBar>

      {/* 문구를 바꿔 끼우면 읽히도록 항상 그려 두는 영역(blueprint §6.3) */}
      <div className={styles.toastArea} role="status" aria-live="polite">
        {toast.value && (
          <Toast variant="error" isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {toast.value}
          </Toast>
        )}
      </div>
    </>
  );
}

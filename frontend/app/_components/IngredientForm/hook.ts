import { useEffect, useRef, useState } from "react";

import { type IngredientDraft, pickSampleUnit, type ResolvedUnit } from "@/lib/ingredient-form";
import type { CategoryCode } from "@/lib/ingredients";

import type { IngredientSheet } from "./IngredientForm";
import { afterUnitLookup, pickedUnitOf } from "./unit-amount";

export type IngredientFormOptions = {
  draft: IngredientDraft;
  onChange: (draft: IngredientDraft) => void;
  /** 처음부터 열어 둘 시트. 미리보기용 */
  initialSheet?: IngredientSheet | null;
  /**
   * 재료명·카테고리를 바꿀 때 서버가 정한 단위와 출처를 받는 함수(API 14). 숫자는 그대로 두고 단위만 바뀐다.
   * 없으면 마크업 확인용 예시 단위를 쓴다(미리보기)
   */
  resolveUnit?: (name: string, categoryCode: CategoryCode | null) => Promise<ResolvedUnit>;
  /** 단위를 다시 받지 않고 지금 단위를 그대로 둔다. 장바구니·옛 영수증 예외 단위처럼 사전과 다른 단위(unitFollowsName=false)일 때 */
  keepUnit?: boolean;
  /** 등록 전 OCR 결과: 단위가 바뀌면 이전 숫자를 재사용하지 않고 전체 수량을 다시 확인한다. */
  resetAmountOnUnitChange?: boolean;
  /**
   * 단위를 받았을 때 빈 수량을 단위 한 칸으로 채운다(영수증 재료 추가). 냉장고 재료 추가·수정은 false:
   * 빈 칸으로 두어 사용자가 수량 시트에서 직접 쓰고, 그 전에는 저장 버튼이 꺼져 있다
   */
  fillAmountOnUnit?: boolean;
  /** 단위를 받지 못했을 때(네트워크 오류 등). 화면이 토스트로 알린다 */
  onUnitError?: (error: unknown) => void;
  /**
   * 재료명 시트에서 확인을 누르면 서버 단위(API 14)를 받을 때까지 버튼을 로딩으로 두고, 받은 뒤 이름·단위를 함께 넣고 닫는다.
   * 실패하면 시트를 연 채 onUnitError로 알린다. 냉장고 재료 추가·수정(p2.1·p2.2)에서 켠다.
   * 끄면(영수증) 이름을 바로 넣고 시트를 닫은 뒤 단위를 받는다
   */
  waitForUnitOnName?: boolean;
};

/**
 * 열린 값 시트와 입력 값 바꾸기. 재료명·카테고리를 바꾸면 서버에 단위를 다시 묻고(API 14) 최신 입력 값에 합친다.
 * 늦게 온 옛 응답은 버린다.
 */
export function useIngredientForm({
  draft,
  onChange: onChangeDraft,
  initialSheet = null,
  resolveUnit,
  keepUnit = false,
  resetAmountOnUnitChange = false,
  fillAmountOnUnit = true,
  onUnitError,
  waitForUnitOnName = false,
}: IngredientFormOptions) {
  const [sheet, setSheet] = useState<IngredientSheet | null>(initialSheet);
  const closeSheet = () => setSheet(null);
  // 재료명 시트에서 확인한 뒤 단위(API 14)를 기다리는 중(waitForUnitOnName)
  const [isNamePending, setIsNamePending] = useState(false);
  // 단위 응답이 늦게 와도 그때의 최신 입력 값에 합치고, 더 새로 보낸 요청이 있으면 옛 응답은 버린다
  const latestDraft = useRef(draft);
  const unitRequest = useRef(0);
  // 마지막으로 보인 단위와, 그것이 칩으로 고른 단위인지. 단위를 다시 묻느라 비운 동안에도 남아 있어 응답과 비교한다.
  // 입력 값에서 바로 계산하므로 밖에서 입력이 바뀌어도(단위 재확인, 다시 연 영수증 품목) 어긋나지 않는다(#641 리뷰)
  const shownUnit = useRef({ unit: draft.unit, picked: pickedUnitOf(draft) });
  const remember = (next: IngredientDraft) => {
    latestDraft.current = next;
    if (next.unit !== null) shownUnit.current = { unit: next.unit, picked: pickedUnitOf(next) };
  };
  useEffect(() => {
    remember(draft);
  });
  // 바꾸는 즉시 최신 값을 적어 둔다(캐시된 단위 응답이 렌더 전에 와도 방금 바꾼 값에 합쳐짐)
  const onChange = (next: IngredientDraft) => {
    remember(next);
    onChangeDraft(next);
  };

  const update = (patch: Partial<IngredientDraft>) => {
    onChange({ ...draft, ...patch });
    closeSheet();
  };

  // 서버에 단위를 다시 물어야 하는지(API 14). 이름이 없거나 단위를 그대로 두는 재료(keepUnit)는 묻지 않는다
  const needsUnitLookup = (name: string) => Boolean(resolveUnit) && !keepUnit && name.trim() !== "";

  const unitAmountMode = resetAmountOnUnitChange ? "reset" : fillAmountOnUnit ? "fill" : "keep";

  // 받은 단위·출처를 최신 입력 값에 합친다(unit-amount.ts afterUnitLookup). 숫자는 그대로 두고, 빈 수량은 unitAmountMode대로.
  // 다시 받아도 사전에 없는 재료면 칩으로 고른 단위를 그대로 두고, 다른 사전 단위로 바뀌면 고른 단위로 쓴 숫자는 버린다
  const applyUnit = (resolved: ResolvedUnit, patch?: Partial<IngredientDraft>) => {
    const current = latestDraft.current;
    const { unit: shown, picked } = shownUnit.current;
    onChange({
      ...current,
      ...patch,
      ...afterUnitLookup(current.amount, shown, picked, resolved, unitAmountMode),
    });
  };

  // 단위를 서버에 다시 묻는다(API 14, 카테고리가 있으면 함께).
  // 묻는 동안(그리고 실패했을 때)은 단위를 비워 두어 저장 버튼이 꺼진다: 이전 단위로 저장하면 화면과 서버 단위가 어긋난다
  const refreshUnit = (name: string, categoryCode: CategoryCode | null) => {
    if (!resolveUnit || !needsUnitLookup(name)) return;
    const requestId = ++unitRequest.current;
    resolveUnit(name.trim(), categoryCode).then(
      (resolved) => {
        if (requestId === unitRequest.current) applyUnit(resolved);
      },
      (error: unknown) => {
        if (requestId === unitRequest.current) onUnitError?.(error);
      },
    );
  };

  // 재료명을 확인하면 단위를 받을 때까지 시트를 열어 두고 버튼을 로딩으로 둔다(waitForUnitOnName)
  const confirmNameAfterUnit = (name: string) => {
    if (!resolveUnit) return;
    // 이름이 그대로이고 단위도 있으면 다시 묻지 않는다
    if (name === draft.name.trim() && draft.unit) {
      update({ name });
      return;
    }
    const requestId = ++unitRequest.current;
    setIsNamePending(true);
    resolveUnit(name, draft.categoryCode).then(
      (resolved) => {
        if (requestId !== unitRequest.current) return;
        setIsNamePending(false);
        applyUnit(resolved, { name });
        closeSheet();
      },
      (error: unknown) => {
        if (requestId !== unitRequest.current) return;
        setIsNamePending(false);
        onUnitError?.(error);
      },
    );
  };

  // 단위를 기다리는 중에 시트를 닫으면 그 이름은 넣지 않는다. 앞서 묻던 단위(카테고리 변경)가 있었으면 다시 묻는다
  const closeNameSheet = () => {
    if (isNamePending) {
      unitRequest.current += 1;
      setIsNamePending(false);
      const current = latestDraft.current;
      if (current.unit === null) refreshUnit(current.name, current.categoryCode);
    }
    closeSheet();
  };

  const handleName = (name: string) => {
    if (waitForUnitOnName && !keepUnit && needsUnitLookup(name)) {
      confirmNameAfterUnit(name.trim());
      return;
    }
    if (resolveUnit || keepUnit) {
      update({ name, ...(needsUnitLookup(name) && { unit: null }) });
      refreshUnit(name, draft.categoryCode);
      return;
    }
    // 미리보기: 서버 없이 예시 단위(사전 예시에 없는 이름은 기본값 개, DEFAULT). 단위·수량 규칙은 실제와 같다
    applyUnit(pickSampleUnit(name), { name });
    closeSheet();
  };

  const handleCategory = (categoryCode: CategoryCode) => {
    // 같은 카테고리를 다시 확인하면 단위를 다시 묻지 않는다(#641 리뷰)
    if (categoryCode === draft.categoryCode && draft.unit) {
      closeSheet();
      return;
    }
    update({ categoryCode, ...(needsUnitLookup(draft.name) && { unit: null }) });
    refreshUnit(draft.name, categoryCode);
  };

  return {
    sheet,
    openSheet: setSheet,
    closeSheet,
    closeNameSheet,
    isNamePending,
    update,
    handleName,
    handleCategory,
  };
}

"use client";

import { type Dispatch, type SetStateAction, useState } from "react";

import { hasSameUnitSource, type IngredientDraft, type UnitSource } from "@/lib/ingredient-form";
import type { FridgeUnit } from "@/lib/ingredients";

/** 다시 받은 서버 단위(와 출처, 재료 추가만), 수량을 비워 다시 입력받을지 */
export type UnitRecheckResult = { unit: FridgeUnit; unitSource?: UnitSource; clearAmount: boolean };

/**
 * 저장이 단위 변경으로 거절됐을 때(#607) 서버 단위를 다시 받아 입력에 넣는다. 재료 추가(p2.2)·수정(p2.1)이 같이 쓴다.
 * 받는 동안(isRechecking) 단위를 비워 저장 버튼을 끄고, 화면은 입력 카드도 막는다: 그 사이 재료명·카테고리를 바꾸면
 * 받은 단위가 어느 입력의 것인지 어긋나기 때문이다(#607 리뷰).
 * 받으면 그 단위를 넣고 clearAmount면 수량을 비운다. 어떤 단위를 받을지(lookup)는 화면마다 다르다.
 * 받지 못하면 보낸 단위로 돌려 다시 누를 수 있게 하고 오류를 그대로 던진다(같은 이유로 거절되면 다시 받는다).
 */
export function useUnitRecheck(setDraft: Dispatch<SetStateAction<IngredientDraft>>) {
  const [isRechecking, setIsRechecking] = useState(false);

  const recheck = async (
    sent: IngredientDraft,
    lookup: () => Promise<UnitRecheckResult>,
  ): Promise<UnitRecheckResult> => {
    setIsRechecking(true);
    setDraft((current) =>
      hasSameUnitSource(current, sent) ? { ...current, unit: null } : current,
    );
    // 단위가 비어 있는 채로 남지 않게 한다(입력을 막아 두지만, 막기 전에 바뀐 경우를 위해)
    const restoreSentUnit = (current: IngredientDraft) =>
      current.unit === null ? { ...current, unit: sent.unit } : current;
    try {
      const result = await lookup();
      setDraft((current) =>
        hasSameUnitSource(current, sent)
          ? {
              ...current,
              unit: result.unit,
              ...(result.unitSource && { unitSource: result.unitSource }),
              ...(result.clearAmount && { amount: 0 }),
            }
          : restoreSentUnit(current),
      );
      return result;
    } catch (error) {
      setDraft(restoreSentUnit);
      throw error;
    } finally {
      setIsRechecking(false);
    }
  };

  return { isRechecking, recheck };
}

"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";

import { Button } from "@/components/Button/Button";
import { Toast } from "@/components/Toast/Toast";
import { useTimedToast } from "@/hooks/useTimedToast";
import type { AllergenCode } from "@/lib/allergens";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { SETTINGS_HREF } from "@/lib/navigation";
import {
  useExcludedIngredientsQuery,
  useReplaceExcludedIngredientsMutation,
} from "@/lib/queries/excluded-ingredients";

import {
  AllergenSelector,
  toggleAllergen,
} from "../../../../_components/AllergenSelector/AllergenSelector";
import { QuestionLayout } from "../../../../_components/QuestionLayout/QuestionLayout";

import styles from "./ExcludedIngredientsContainer.module.css";

type ExcludedIngredientsContainerProps = {
  /** 지금 저장된 제외 재료. 미리보기용. live면 서버 값을 쓴다 */
  defaultSelected?: AllergenCode[];
  /** 실제 화면. API 7·8을 붙인다. 미리보기(/dev)는 끈다 */
  live?: boolean;
};

/**
 * p1.3.2 알레르기 재료 제외. 지금 값을 고친 뒤 "N개의 재료 제외"로 통째 저장한다. 0개여도 저장할 수 있다(정책).
 * 상태: N개 선택(p1.3.2-알러지 재료 제외) / 0개.
 */
export function ExcludedIngredientsContainer({
  defaultSelected = [],
  live = false,
}: ExcludedIngredientsContainerProps) {
  const router = useRouter();
  const excludedQuery = useExcludedIngredientsQuery({ enabled: live });
  const replaceExcluded = useReplaceExcludedIngredientsMutation();
  const toast = useTimedToast<string>();
  // null이면 서버(또는 미리보기 기본값)를 쓰고, 칩을 누르면 초안을 둔다
  const [draft, setDraft] = useState<ReadonlySet<AllergenCode> | null>(
    defaultSelected.length > 0 ? new Set(defaultSelected) : null,
  );
  const baseSelected =
    draft ??
    (live && excludedQuery.isSuccess ? new Set(excludedQuery.data) : new Set(defaultSelected));
  const ready = !live || defaultSelected.length > 0 || excludedQuery.isSuccess;

  const handleSave = () => {
    if (!live) return;
    const allergenCodes = [...baseSelected];
    replaceExcluded.mutate(allergenCodes, {
      onSuccess: () => {
        track("excluded_ingredients_updated", { excluded_count: allergenCodes.length });
        router.push(SETTINGS_HREF);
      },
      onError: (error) => {
        trackErrorShown(error);
        toast.show(getErrorMessage(error));
      },
    });
  };

  return (
    <QuestionLayout
      title="레시피에서 제외할 재료를 선택해 주세요!"
      footer={
        <Button onClick={handleSave} disabled={!ready} isLoading={replaceExcluded.isPending}>
          {baseSelected.size}개의 재료 제외
        </Button>
      }
    >
      <AllergenSelector
        selected={baseSelected}
        onToggle={(code) => setDraft((prev) => toggleAllergen(prev ?? baseSelected, code))}
      />
      <div className={styles.toastArea} role="status" aria-live="polite">
        {toast.value && (
          <Toast variant="error" isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {toast.value}
          </Toast>
        )}
      </div>
    </QuestionLayout>
  );
}

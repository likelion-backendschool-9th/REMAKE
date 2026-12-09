"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";

import { useReplaceExcludedIngredientsMutation } from "@/api/profile";
import { Button } from "@/components/Button/Button";
import { ResultState } from "@/components/ResultState/ResultState";
import { useExcludedIngredientsQuery } from "@/hooks/profile";
import { useResetOnHide } from "@/hooks/useResetOnHide";
import type { AllergenCode } from "@/lib/allergens";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { showFlashToast } from "@/lib/flash-toast";
import { replaceBack } from "@/lib/nav-transition";
import { SETTINGS_HREF } from "@/lib/navigation";

import {
  AllergenSelector,
  toggleAllergen,
} from "../../../../_components/AllergenSelector/AllergenSelector";
import { QuestionLayout } from "../../../../_components/QuestionLayout/QuestionLayout";

const TITLE = "레시피에서 제외할 재료를 선택해 주세요!";
const EXCLUDED_PATH = "/user/setting/excluded-ingredients";
const NO_SELECTION: ReadonlySet<AllergenCode> = new Set();

type ExcludedIngredientsContainerProps = {
  /** 지금 저장된 제외 재료. 미리보기용, 기본 빈 값. 마크업 확인용 값(피그마 p1.3.2: 쇠고기)은 미리보기에서만 넘긴다 */
  defaultSelected?: AllergenCode[];
  /** 실제 화면. API 7로 지금 값을 받고 API 8로 저장한다. 미리보기(/dev)는 끈다 */
  live?: boolean;
};

/**
 * p1.3.2 알레르기 재료 제외. 지금 값을 고친 뒤 "N개의 재료 제외"로 통째 저장한다. 0개여도 저장할 수 있다(정책).
 * 상태: 불러오는 중 / N개 선택(p1.3.2-알러지 재료 제외) / 0개 / 불러오기 실패.
 * 지금 값은 API 7(GET /user/excluded-ingredients), 저장은 API 8(PUT)이고, 성공하면 E15를 보내고 설정으로 돌아간다(#97).
 * 떠난 화면은 숨겨진 채 남으므로(cacheComponents의 Activity), 저장에 성공했으면 숨겨질 때 저장 상태를 지우고 선택을 저장된 값으로
 * 맞춘다. 그러지 않으면 다시 들어왔을 때 성공 상태가 남아 버튼이 로딩으로 굳는다(#710).
 */
export function ExcludedIngredientsContainer({
  defaultSelected = [],
  live = false,
}: ExcludedIngredientsContainerProps) {
  const query = useExcludedIngredientsQuery({ enabled: live });

  if (!live) return <ExcludedIngredientsForm initialSelected={defaultSelected} live={false} />;

  if (query.isError && !query.data) {
    return (
      <QuestionLayout
        title={TITLE}
        footer={<Button onClick={() => void query.refetch()}>다시 시도</Button>}
      >
        <ResultState
          variant="error"
          title="제외 재료를 불러오지 못했어요"
          description={getErrorMessage(query.error)}
        />
      </QuestionLayout>
    );
  }

  if (!query.data) {
    // 지금 값을 받기 전에는 칩을 고르지 못하게 비워 두고 버튼은 불러오는 중으로 둔다
    return (
      <QuestionLayout title={TITLE} footer={<Button isLoading>0개의 재료 제외</Button>}>
        <AllergenSelector selected={NO_SELECTION} onToggle={() => undefined} />
      </QuestionLayout>
    );
  }

  return <ExcludedIngredientsForm initialSelected={query.data.allergenCodes} live />;
}

function ExcludedIngredientsForm({
  initialSelected,
  live,
}: {
  initialSelected: AllergenCode[];
  live: boolean;
}) {
  const router = useRouter();
  const replaceExcluded = useReplaceExcludedIngredientsMutation();
  const [selected, setSelected] = useState<ReadonlySet<AllergenCode>>(
    () => new Set(initialSelected),
  );
  // initialSelected는 저장 응답으로 바뀐 API 7 캐시 값이다
  const resetAfterLeave = useResetOnHide(() => {
    replaceExcluded.reset();
    setSelected(new Set(initialSelected));
  });

  const handleSave = () => {
    if (!live) return;
    const allergenCodes = [...selected];
    replaceExcluded.mutate(
      { allergenCodes },
      {
        onSuccess: () => {
          track("excluded_ingredients_updated", { excluded_count: allergenCodes.length });
          resetAfterLeave();
          replaceBack(router, SETTINGS_HREF);
        },
        onError: (error) => {
          trackErrorShown(error);
          showFlashToast(getErrorMessage(error), "error", EXCLUDED_PATH);
        },
      },
    );
  };

  return (
    <QuestionLayout
      title={TITLE}
      footer={
        <Button
          onClick={handleSave}
          // 성공 뒤 설정으로 옮겨 갈 때까지 다시 누르지 못하게 한다
          isLoading={replaceExcluded.isPending || replaceExcluded.isSuccess}
        >
          {selected.size}개의 재료 제외
        </Button>
      }
    >
      <AllergenSelector
        selected={selected}
        onToggle={(code) => setSelected((prev) => toggleAllergen(prev, code))}
      />
    </QuestionLayout>
  );
}

"use client";

import { Button } from "@/components/Button/Button";
import { ResultState } from "@/components/ResultState/ResultState";
import type { AllergenCode } from "@/lib/allergens";

import { AllergenSelector } from "../../../../_components/AllergenSelector/AllergenSelector";
import { QuestionLayout } from "../../../../_components/QuestionLayout/QuestionLayout";
import { useExcludedIngredientsContainer, useExcludedIngredientsForm } from "./hook";

const TITLE = "레시피에서 제외할 재료를 선택해 주세요!";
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
 */
export function ExcludedIngredientsContainer({
  defaultSelected = [],
  live = false,
}: ExcludedIngredientsContainerProps) {
  const { savedCodes, loadError } = useExcludedIngredientsContainer({ live });

  if (!live) return <ExcludedIngredientsForm initialSelected={defaultSelected} live={false} />;

  if (loadError) {
    return (
      <QuestionLayout title={TITLE} footer={<Button onClick={loadError.retry}>다시 시도</Button>}>
        <ResultState
          variant="error"
          title="제외 재료를 불러오지 못했어요"
          description={loadError.message}
        />
      </QuestionLayout>
    );
  }

  if (!savedCodes) {
    // 지금 값을 받기 전에는 칩을 고르지 못하게 비워 두고 버튼은 불러오는 중으로 둔다
    return (
      <QuestionLayout title={TITLE} footer={<Button isLoading>0개의 재료 제외</Button>}>
        <AllergenSelector selected={NO_SELECTION} onToggle={() => undefined} />
      </QuestionLayout>
    );
  }

  return <ExcludedIngredientsForm initialSelected={savedCodes} live />;
}

function ExcludedIngredientsForm({
  initialSelected,
  live,
}: {
  initialSelected: AllergenCode[];
  live: boolean;
}) {
  const { selected, toggle, save, isSaving } = useExcludedIngredientsForm({
    initialSelected,
    live,
  });

  return (
    <QuestionLayout
      title={TITLE}
      footer={
        <Button onClick={save} isLoading={isSaving}>
          {selected.size}개의 재료 제외
        </Button>
      }
    >
      <AllergenSelector selected={selected} onToggle={toggle} />
    </QuestionLayout>
  );
}

"use client";

import { Button } from "@/components/Button/Button";

import { AllergenSelector } from "../../../../_components/AllergenSelector/AllergenSelector";
import { QuestionLayout } from "../../../../_components/QuestionLayout/QuestionLayout";
import { type AllergiesContainerOptions, useAllergiesContainer } from "./hook";

/**
 * p1.2 알레르기 선택(온보딩 2단계). 칩 19개 중 여러 개를 고른다. 0개여도 "완료"할 수 있다(정책).
 * 상태: 0개(p1.2-알러지 선택) / N개 선택(p1.2-알러지 선택 포커스).
 * "완료"는 1단계 가구원 수와 고른 코드를 API 4(PUT /user/onboarding)로 한 번에 저장하고 냉장고로 간다(#96).
 * 냉장고에 도착하면 사용 가이드(코치 마크)가 한 번 뜬다(lib/coach-mark, /user 공통 CoachMarkHost).
 * 1단계 값이 없으면(주소로 바로 들어옴) 1단계로 돌려보낸다. 이미 온보딩을 마친 회원이면 그리지 않고 냉장고로 보낸다(#443).
 */
export function AllergiesContainer(options: AllergiesContainerOptions) {
  const { ready, selected, toggle, complete, isCompleting } = useAllergiesContainer(options);

  if (!ready) return null;

  return (
    <QuestionLayout
      title="레시피에서 제외할 재료를 선택해 주세요!"
      footer={
        <Button onClick={complete} isLoading={isCompleting}>
          완료
        </Button>
      }
    >
      <AllergenSelector selected={selected} onToggle={toggle} />
    </QuestionLayout>
  );
}

"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";

import { Button } from "@/components/Button/Button";
import type { AllergenCode } from "@/lib/allergens";
import { HOME_PATH, ONBOARDING_PATH } from "@/lib/auth/login-redirect";
import { setOnboardedLogin } from "@/lib/auth/onboarded-login";
import { requestCoachMark } from "@/lib/coach-mark";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { showFlashToast } from "@/lib/flash-toast";
import { replaceTab } from "@/lib/nav-transition";
import { useCompleteOnboardingMutation } from "@/lib/queries/profile";

import {
  AllergenSelector,
  toggleAllergen,
} from "../../../../_components/AllergenSelector/AllergenSelector";
import { QuestionLayout } from "../../../../_components/QuestionLayout/QuestionLayout";
import { useOnboardedRedirect } from "../../../_hooks/useOnboardedRedirect";
import { clearOnboardingDraft, readHouseholdDraft } from "../../../_lib/onboarding-draft";

const ALLERGIES_PATH = "/user/onboarding/allergies";

type AllergiesContainerProps = {
  /** 처음 선택된 재료. 미리보기용, 기본 없음 */
  defaultSelected?: AllergenCode[];
  /** 실제 화면. 1단계 값과 함께 API 4로 저장한다. 미리보기(/dev)는 끈다 */
  live?: boolean;
};

/**
 * p1.2 알레르기 선택(온보딩 2단계). 칩 19개 중 여러 개를 고른다. 0개여도 "완료"할 수 있다(정책).
 * 상태: 0개(p1.2-알러지 선택) / N개 선택(p1.2-알러지 선택 포커스).
 * "완료"는 1단계 가구원 수와 고른 코드를 API 4(PUT /user/onboarding)로 한 번에 저장하고 냉장고로 간다(#96).
 * 냉장고에 도착하면 사용 가이드(코치 마크)가 한 번 뜬다(lib/coach-mark, /user 공통 CoachMarkHost).
 * 1단계 값이 없으면(주소로 바로 들어옴) 1단계로 돌려보낸다. 이미 온보딩을 마친 회원이면 그리지 않고 냉장고로 보낸다(#443).
 */
export function AllergiesContainer({
  defaultSelected = [],
  live = false,
}: AllergiesContainerProps) {
  const router = useRouter();
  const [selected, setSelected] = useState<ReadonlySet<AllergenCode>>(
    () => new Set(defaultSelected),
  );
  const completeOnboarding = useCompleteOnboardingMutation();
  const { ready, recheck } = useOnboardedRedirect(live);

  useEffect(() => {
    // 마친 회원은 냉장고로 가므로, 완료 여부를 확인한 뒤에만 1단계로 돌려보낸다
    if (live && ready && readHouseholdDraft() === null) replaceTab(router, ONBOARDING_PATH);
  }, [live, ready, router]);

  const handleComplete = () => {
    if (!live) return;
    const householdSize = readHouseholdDraft();
    if (householdSize === null) {
      replaceTab(router, ONBOARDING_PATH);
      return;
    }
    completeOnboarding.mutate(
      { householdSize, allergenCodes: [...selected] },
      {
        onSuccess: () => {
          track("onboarding_step_completed", { onboarding_step: "allergy" });
          clearOnboardingDraft();
          setOnboardedLogin(true);
          // 냉장고에 도착하면 사용 가이드(코치 마크)를 한 번 띄운다
          requestCoachMark();
          // 뒤로 가기로 다시 완료 화면에 오지 않게 바꿔 끼운다
          replaceTab(router, HOME_PATH);
        },
        onError: (error) => {
          trackErrorShown(error);
          showFlashToast(getErrorMessage(error), "error", ALLERGIES_PATH);
          // 다른 탭·기기에서 먼저 마쳐 400이 났다면 냉장고로 보낸다
          recheck();
        },
      },
    );
  };

  if (!ready) return null;

  return (
    <QuestionLayout
      title="레시피에서 제외할 재료를 선택해 주세요!"
      footer={
        <Button
          onClick={handleComplete}
          // 성공 뒤 냉장고로 옮겨 갈 때까지 다시 누르지 못하게 한다
          isLoading={completeOnboarding.isPending || completeOnboarding.isSuccess}
        >
          완료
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

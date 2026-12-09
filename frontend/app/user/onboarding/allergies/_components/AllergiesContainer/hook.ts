import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";

import { useMutation, useQueryClient } from "@tanstack/react-query";

import { profileKeys } from "@/api/profile";
import type { AllergenCode } from "@/lib/allergens";
import { HOME_PATH, ONBOARDING_PATH } from "@/lib/auth/login-redirect";
import { setOnboardedLogin } from "@/lib/auth/onboarded-login";
import { requestCoachMark } from "@/lib/coach-mark";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { showFlashToast } from "@/lib/flash-toast";
import { replaceTab } from "@/lib/nav-transition";

import { toggleAllergen } from "../../../../_components/AllergenSelector/AllergenSelector";
import { useOnboardedRedirect } from "../../../_hooks/useOnboardedRedirect";
import { clearOnboardingDraft, readHouseholdDraft } from "../../../_lib/onboarding-draft";
import { completeOnboarding } from "./api";

const ALLERGIES_PATH = "/user/onboarding/allergies";

/**
 * 온보딩 저장(API 4). 성공하면 프로필을 다시 받아 둔다.
 * 다음 화면이 바뀐 가구원 수·onboardingCompleted를 바로 보게 한다
 */
function useCompleteOnboardingMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: completeOnboarding,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: profileKeys.all }),
  });
}

export type AllergiesContainerOptions = {
  /** 처음 선택된 재료. 미리보기용, 기본 없음 */
  defaultSelected?: AllergenCode[];
  /** 실제 화면. 1단계 값과 함께 API 4로 저장한다. 미리보기(/dev)는 끈다 */
  live?: boolean;
};

/**
 * 알레르기 선택의 상태와 동작: 고른 재료, 1단계 값이 없을 때 되돌려 보내기, "완료" 저장(API 4)과 E11.
 * 이미 온보딩을 마친 회원이면 ready가 false다(useOnboardedRedirect가 냉장고로 보낸다)
 */
export function useAllergiesContainer({
  defaultSelected = [],
  live = false,
}: AllergiesContainerOptions) {
  const router = useRouter();
  const [selected, setSelected] = useState<ReadonlySet<AllergenCode>>(
    () => new Set(defaultSelected),
  );
  const completeOnboardingMutation = useCompleteOnboardingMutation();
  const { ready, recheck } = useOnboardedRedirect(live);

  useEffect(() => {
    // 마친 회원은 냉장고로 가므로, 완료 여부를 확인한 뒤에만 1단계로 돌려보낸다
    if (live && ready && readHouseholdDraft() === null) replaceTab(router, ONBOARDING_PATH);
  }, [live, ready, router]);

  const complete = () => {
    if (!live) return;
    const householdSize = readHouseholdDraft();
    if (householdSize === null) {
      replaceTab(router, ONBOARDING_PATH);
      return;
    }
    completeOnboardingMutation.mutate(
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

  return {
    ready,
    selected,
    toggle: (code: AllergenCode) => setSelected((prev) => toggleAllergen(prev, code)),
    complete,
    /** 성공 뒤 냉장고로 옮겨 갈 때까지 다시 누르지 못하게 한다 */
    isCompleting: completeOnboardingMutation.isPending || completeOnboardingMutation.isSuccess,
  };
}

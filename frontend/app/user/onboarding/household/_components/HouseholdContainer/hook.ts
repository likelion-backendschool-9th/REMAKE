import { useRouter } from "next/navigation";

import { zodResolver } from "@hookform/resolvers/zod";
import { useForm, useWatch } from "react-hook-form";

import { track } from "@/lib/events";
import { pushForward } from "@/lib/nav-transition";

import { getHouseholdError, type HouseholdForm, householdSchema } from "../../../../_lib/household";
import { useOnboardedRedirect } from "../../../_hooks/useOnboardedRedirect";
import { saveHouseholdDraft } from "../../../_lib/onboarding-draft";

export type HouseholdContainerOptions = {
  /** 처음 입력값. 미리보기용, 기본 빈칸 */
  defaultHouseholdSize?: string;
  /** 실제 화면. 입력값을 2단계까지 보관하고 E12를 보낸다. 미리보기(/dev)는 끈다 */
  live?: boolean;
};

/**
 * 가구원 수 입력 폼(1~50). 저장은 2단계 완료 때 한 번에 하므로(API 4) 여기서는 값을 보관만 하고 2단계로 간다.
 * 이미 온보딩을 마친 회원이면 ready가 false다(useOnboardedRedirect가 냉장고로 보낸다)
 */
export function useHouseholdContainer({
  defaultHouseholdSize = "",
  live = false,
}: HouseholdContainerOptions) {
  const router = useRouter();
  const { ready } = useOnboardedRedirect(live);
  const { register, handleSubmit, control } = useForm<HouseholdForm>({
    resolver: zodResolver(householdSchema),
    defaultValues: { householdSize: defaultHouseholdSize },
  });
  const value = useWatch({ control, name: "householdSize" });
  const isValid = Boolean(value) && !getHouseholdError(value);

  const onSubmit = ({ householdSize }: HouseholdForm) => {
    if (live) {
      saveHouseholdDraft(Number(householdSize));
      track("onboarding_step_completed", { onboarding_step: "household" });
    }
    pushForward(router, "/user/onboarding/allergies");
  };

  return {
    ready,
    field: register("householdSize"),
    value,
    isValid,
    submit: handleSubmit(onSubmit),
  };
}

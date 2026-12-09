"use client";

import { useRouter } from "next/navigation";

import { zodResolver } from "@hookform/resolvers/zod";
import { useForm, useWatch } from "react-hook-form";

import { Button } from "@/components/Button/Button";
import { track } from "@/lib/events";
import { pushForward } from "@/lib/nav-transition";

import { HouseholdSizeField } from "../../../../_components/HouseholdSizeField/HouseholdSizeField";
import { QuestionLayout } from "../../../../_components/QuestionLayout/QuestionLayout";
import { getHouseholdError, type HouseholdForm, householdSchema } from "../../../../_lib/household";
import { useOnboardedRedirect } from "../../../_hooks/useOnboardedRedirect";
import { saveHouseholdDraft } from "../../../_lib/onboarding-draft";

import styles from "./householdContainer.module.css";

const FORM_ID = "onboarding-household-form";

type HouseholdContainerProps = {
  /** 처음 입력값. 미리보기용, 기본 빈칸 */
  defaultHouseholdSize?: string;
  /** 실제 화면. 입력값을 2단계까지 보관하고 E12를 보낸다. 미리보기(/dev)는 끈다 */
  live?: boolean;
};

/**
 * p1.1 가구원 수(온보딩 1단계). 숫자 1~50만 받고, 입력 전에는 "다음"이 비활성이다.
 * 상태: 입력 전(p1.1-가구원 수) / 입력됨·포커스(p1.1-가구원 수 포커스) / 범위 밖 오류.
 * 저장은 p1.2 완료 때 한 번에 하므로(API 4) 여기서는 값을 보관만 한다(#96).
 * 이미 온보딩을 마친 회원이면 그리지 않고 냉장고로 보낸다(#443).
 */
export function HouseholdContainer({
  defaultHouseholdSize = "",
  live = false,
}: HouseholdContainerProps) {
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

  if (!ready) return null;

  return (
    <QuestionLayout
      title="가구원 수를 알려 주세요!"
      footer={
        <Button type="submit" form={FORM_ID} disabled={!isValid}>
          다음
        </Button>
      }
    >
      <form id={FORM_ID} className={styles.form} onSubmit={handleSubmit(onSubmit)} noValidate>
        <HouseholdSizeField
          field={register("householdSize")}
          value={value}
          placeholder="가구원 수를 작성해 주세요"
          helperText="정확한 인원수에 따라 레시피의 정확도가 올라가요"
        />
      </form>
    </QuestionLayout>
  );
}

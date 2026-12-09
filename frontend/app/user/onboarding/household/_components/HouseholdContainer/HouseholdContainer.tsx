"use client";

import { Button } from "@/components/Button/Button";

import { HouseholdSizeField } from "../../../../_components/HouseholdSizeField/HouseholdSizeField";
import { QuestionLayout } from "../../../../_components/QuestionLayout/QuestionLayout";
import { type HouseholdContainerOptions, useHouseholdContainer } from "./hook";

import styles from "./householdContainer.module.css";

const FORM_ID = "onboarding-household-form";

/**
 * p1.1 가구원 수(온보딩 1단계). 숫자 1~50만 받고, 입력 전에는 "다음"이 비활성이다.
 * 상태: 입력 전(p1.1-가구원 수) / 입력됨·포커스(p1.1-가구원 수 포커스) / 범위 밖 오류.
 * 저장은 p1.2 완료 때 한 번에 하므로(API 4) 여기서는 값을 보관만 한다(#96).
 * 이미 온보딩을 마친 회원이면 그리지 않고 냉장고로 보낸다(#443).
 */
export function HouseholdContainer(options: HouseholdContainerOptions) {
  const { ready, field, value, isValid, submit } = useHouseholdContainer(options);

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
      <form id={FORM_ID} className={styles.form} onSubmit={submit} noValidate>
        <HouseholdSizeField
          field={field}
          value={value}
          placeholder="가구원 수를 작성해 주세요"
          helperText="정확한 인원수에 따라 레시피의 정확도가 올라가요"
        />
      </form>
    </QuestionLayout>
  );
}

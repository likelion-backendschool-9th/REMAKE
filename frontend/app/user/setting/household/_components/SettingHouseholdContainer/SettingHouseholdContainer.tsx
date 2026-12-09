"use client";

import { Button } from "@/components/Button/Button";

import { HouseholdSizeField } from "../../../../_components/HouseholdSizeField/HouseholdSizeField";
import { QuestionLayout } from "../../../../_components/QuestionLayout/QuestionLayout";
import { type SettingHouseholdContainerOptions, useSettingHouseholdContainer } from "./hook";

import styles from "./settingHouseholdContainer.module.css";

const FORM_ID = "setting-household-form";

/**
 * p1.3.1 가구원 설정. 숫자 1~50을 넣으면 버튼이 "가구원 N명 저장"으로 바뀌고 활성이 된다(입력 전은 비활성 "저장").
 * 상태: 입력 전(p1.3.1-가구원 설정) / 입력됨 / 범위 밖 오류.
 * 저장은 API 6(PATCH /user/profile { householdSize })이고, 성공하면 E14 setting_changed를 보내고 설정으로 돌아간다(#97).
 */
export function SettingHouseholdContainer(options: SettingHouseholdContainerOptions) {
  const { field, value, isValid, submit, isSaving } = useSettingHouseholdContainer(options);

  return (
    <QuestionLayout
      title="가구원 설정을 해 주세요!"
      footer={
        <Button type="submit" form={FORM_ID} disabled={!isValid} isLoading={isSaving}>
          {/* 값이 맞을 때만 "가구원 N명 저장", 입력 전·범위 밖은 "저장"(피그마는 입력 전에도 "가구원 N명 저장") */}
          {isValid ? `가구원 ${Number(value)}명 저장` : "저장"}
        </Button>
      }
    >
      <form id={FORM_ID} className={styles.form} onSubmit={submit} noValidate>
        <HouseholdSizeField field={field} value={value} placeholder="숫자만 작성할 수 있어요" />
      </form>
    </QuestionLayout>
  );
}

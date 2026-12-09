"use client";

import { useRouter } from "next/navigation";

import { zodResolver } from "@hookform/resolvers/zod";
import { useForm, useWatch } from "react-hook-form";

import { Button } from "@/components/Button/Button";
import { useResetOnHide } from "@/hooks/useResetOnHide";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { showFlashToast } from "@/lib/flash-toast";
import { replaceBack } from "@/lib/nav-transition";
import { SETTINGS_HREF } from "@/lib/navigation";
import { useUpdateProfileMutation } from "@/lib/queries/profile";

import { HouseholdSizeField } from "../../../../_components/HouseholdSizeField/HouseholdSizeField";
import { QuestionLayout } from "../../../../_components/QuestionLayout/QuestionLayout";
import { getHouseholdError, type HouseholdForm, householdSchema } from "../../../../_lib/household";

import styles from "./SettingHouseholdContainer.module.css";

const FORM_ID = "setting-household-form";
const HOUSEHOLD_PATH = "/user/setting/household";

type SettingHouseholdContainerProps = {
  /** 처음 입력값. 미리보기용, 기본 빈칸(피그마 p1.3.1) */
  defaultHouseholdSize?: string;
  /** 실제 화면. API 6으로 저장한다. 미리보기(/dev)는 끈다 */
  live?: boolean;
};

/**
 * p1.3.1 가구원 설정. 숫자 1~50을 넣으면 버튼이 "가구원 N명 저장"으로 바뀌고 활성이 된다(입력 전은 비활성 "저장").
 * 상태: 입력 전(p1.3.1-가구원 설정) / 입력됨 / 범위 밖 오류.
 * 저장은 API 6(PATCH /user/profile { householdSize })이고, 성공하면 E14 setting_changed를 보내고 설정으로 돌아간다(#97).
 * 떠난 화면은 숨겨진 채 남으므로(cacheComponents의 Activity), 저장에 성공했으면 숨겨질 때 저장 상태와 입력을 처음으로 되돌린다.
 * 그러지 않으면 다시 들어왔을 때 성공 상태가 남아 버튼이 로딩으로 굳는다(#710).
 */
export function SettingHouseholdContainer({
  defaultHouseholdSize = "",
  live = false,
}: SettingHouseholdContainerProps) {
  const router = useRouter();
  const updateProfile = useUpdateProfileMutation();
  const {
    register,
    handleSubmit,
    control,
    reset: resetForm,
  } = useForm<HouseholdForm>({
    resolver: zodResolver(householdSchema),
    defaultValues: { householdSize: defaultHouseholdSize },
  });
  const resetAfterLeave = useResetOnHide(() => {
    updateProfile.reset();
    resetForm({ householdSize: defaultHouseholdSize });
  });
  const value = useWatch({ control, name: "householdSize" });
  const isValid = Boolean(value) && !getHouseholdError(value);

  const onSubmit = ({ householdSize }: HouseholdForm) => {
    if (!live) return;
    updateProfile.mutate(
      { householdSize: Number(householdSize) },
      {
        onSuccess: () => {
          track("setting_changed", { setting_key: "household_size" });
          resetAfterLeave();
          replaceBack(router, SETTINGS_HREF);
        },
        onError: (error) => {
          trackErrorShown(error);
          showFlashToast(getErrorMessage(error), "error", HOUSEHOLD_PATH);
        },
      },
    );
  };

  return (
    <QuestionLayout
      title="가구원 설정을 해 주세요!"
      footer={
        <Button
          type="submit"
          form={FORM_ID}
          disabled={!isValid}
          // 성공 뒤 설정으로 옮겨 갈 때까지 다시 누르지 못하게 한다
          isLoading={updateProfile.isPending || updateProfile.isSuccess}
        >
          {/* 값이 맞을 때만 "가구원 N명 저장", 입력 전·범위 밖은 "저장"(피그마는 입력 전에도 "가구원 N명 저장") */}
          {isValid ? `가구원 ${Number(value)}명 저장` : "저장"}
        </Button>
      }
    >
      <form id={FORM_ID} className={styles.form} onSubmit={handleSubmit(onSubmit)} noValidate>
        <HouseholdSizeField
          field={register("householdSize")}
          value={value}
          placeholder="숫자만 작성할 수 있어요"
        />
      </form>
    </QuestionLayout>
  );
}
